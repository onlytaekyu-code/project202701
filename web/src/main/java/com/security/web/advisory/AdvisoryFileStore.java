package com.security.web.advisory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 공지 원본 파일 저장(SCR-02 "원본은 먼저 제한 저장소에 보존", sub01 §6.2, D-039-2).
 * <ul>
 * <li>받는 동안 크기를 세고 SHA-256을 계산한다. 상한을 넘으면 즉시 멈추고 임시 파일을 지운다.</li>
 * <li>임시 파일은 저장 위치 아래 {@code tmp/}에 둔다(같은 파일시스템이라 최종 위치로 원자적으로 옮길 수 있다).</li>
 * <li>최종 파일 이름은 서버가 만든다: {@code advisory/YYYY/MM/<UUID>.xlsx}(기준월 기준). 사용자 파일명을 경로에 쓰지 않는다.</li>
 * <li>저장 키로 파일을 찾을 때는 키 형식을 다시 확인하고 저장 위치 밖으로 나가지 않는지 검사한다.</li>
 * </ul>
 */
@Component
public class AdvisoryFileStore {

	/** 업로드 상한 20MB(D-035-5). DB 제약 ck_upload_batch_file_size와 같다. */
	public static final long MAX_BYTES = 20L * 1024 * 1024;

	static final String TEMP_DIR = "tmp";
	/** DB 제약 ck_upload_batch_storage_key와 같은 형식. */
	static final Pattern STORAGE_KEY = Pattern.compile("^advisory/[0-9]{4}/[0-9]{2}/[0-9a-f-]{36}\\.xlsx$");

	private static final Logger log = LoggerFactory.getLogger(AdvisoryFileStore.class);
	private static final int BUFFER_SIZE = 64 * 1024;

	/** 임시로 받은 파일. */
	public record TempFile(Path path, long size, String sha256) {
	}

	/** 최종 위치에 저장한 파일. */
	public record StoredFile(Path root, String key, Path path) {
	}

	/** 상한을 넘는 파일. */
	public static class TooLargeException extends IOException {

		private static final long serialVersionUID = 1L;

		TooLargeException() {
			super("upload exceeds " + MAX_BYTES + " bytes");
		}
	}

	/**
	 * 업로드 내용을 임시 파일로 받는다. 실패하면 임시 파일을 지우고 예외를 던진다.
	 *
	 * @throws TooLargeException 상한 초과
	 * @throws IOException       저장 위치에 쓸 수 없음
	 */
	public TempFile receive(Path root, InputStream in) throws IOException {
		Path dir = root.resolve(TEMP_DIR);
		Files.createDirectories(dir);
		Path temp = Files.createTempFile(dir, "upload-", ".part");
		MessageDigest digest = sha256();
		long size = 0;
		boolean ok = false;
		try (OutputStream out = Files.newOutputStream(temp)) {
			byte[] buffer = new byte[BUFFER_SIZE];
			int read;
			while ((read = in.read(buffer)) != -1) {
				size += read;
				if (size > MAX_BYTES) {
					throw new TooLargeException();
				}
				digest.update(buffer, 0, read);
				out.write(buffer, 0, read);
			}
			ok = true;
		} finally {
			if (!ok) {
				deleteQuietly(temp);
			}
		}
		return new TempFile(temp, size, HexFormat.of().formatHex(digest.digest()));
	}

	/**
	 * 임시 파일을 최종 위치로 옮긴다.
	 *
	 * @param reportMonth 기준월 YYYY-MM(검증된 값)
	 */
	public StoredFile promote(TempFile temp, Path root, String reportMonth) throws IOException {
		String key = "advisory/" + reportMonth.substring(0, 4) + "/" + reportMonth.substring(5, 7) + "/"
				+ UUID.randomUUID() + ".xlsx";
		Path target = resolve(root, key);
		Files.createDirectories(target.getParent());
		try {
			Files.move(temp.path(), target, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException e) {
			Files.move(temp.path(), target);
		}
		return new StoredFile(root, key, target);
	}

	/**
	 * 저장 키를 저장 위치 아래 실제 경로로 바꾼다.
	 *
	 * @throws IllegalArgumentException 키 형식이 다르거나 저장 위치 밖을 가리킬 때(DB 값 변조 등)
	 */
	public Path resolve(Path root, String key) {
		if (key == null || !STORAGE_KEY.matcher(key).matches()) {
			throw new IllegalArgumentException("invalid storage key");
		}
		Path normalizedRoot = root.toAbsolutePath().normalize();
		Path path = normalizedRoot.resolve(key).normalize();
		if (!path.startsWith(normalizedRoot)) {
			throw new IllegalArgumentException("storage key escapes root");
		}
		return path;
	}

	/** 저장된 파일의 SHA-256(업로드 기록의 해시와 비교해 파일이 바뀌지 않았는지 확인). */
	public String sha256(Path path) throws IOException {
		MessageDigest digest = sha256();
		try (InputStream in = Files.newInputStream(path)) {
			byte[] buffer = new byte[BUFFER_SIZE];
			int read;
			while ((read = in.read(buffer)) != -1) {
				digest.update(buffer, 0, read);
			}
		}
		return HexFormat.of().formatHex(digest.digest());
	}

	public void deleteQuietly(Path path) {
		if (path == null) {
			return;
		}
		try {
			Files.deleteIfExists(path);
		} catch (IOException e) {
			log.warn("File could not be deleted: {}", path.getFileName());
		}
	}

	private static MessageDigest sha256() {
		try {
			return MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 not available", e);
		}
	}

}
