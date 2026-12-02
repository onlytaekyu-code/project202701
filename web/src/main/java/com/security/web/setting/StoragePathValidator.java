package com.security.web.setting;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;

/**
 * 파일 저장 위치(시스템 설정 storage.root-path) 검증(D-039-2).
 * <p>
 * 웹 화면에서 서버 경로를 바꾸는 기능이므로 경로를 엄격하게 제한한다. 절대 경로이고 실제로 있는 폴더여야 하며,
 * 시험 파일을 쓰고 지울 수 있어야 한다. 드라이브·파일시스템 루트와 웹 애플리케이션 배포 폴더 안은 거부한다
 * (배포 폴더 안에 두면 정적 자원으로 노출되거나 재배포 때 지워질 수 있다). 통과하면 실제 경로(링크 해석)를 돌려준다.
 */
final class StoragePathValidator {

	static final int MAX_LENGTH = 500;

	/** 검증 실패 사유. 이름이 API fieldErrors의 code로 나간다. */
	enum Problem {
		REQUIRED("저장 위치를 입력해 주세요."),
		TOO_LONG("경로가 너무 깁니다(500자 이내)."),
		INVALID("경로 형식이 올바르지 않습니다."),
		NOT_ABSOLUTE("전체 경로(절대 경로)로 입력해 주세요."),
		NOT_FOUND("폴더가 없습니다. 서버에 폴더를 먼저 만들어 주세요."),
		NOT_DIRECTORY("폴더가 아닙니다."),
		ROOT_NOT_ALLOWED("드라이브나 최상위 폴더는 쓸 수 없습니다. 하위 폴더를 지정해 주세요."),
		INSIDE_APPLICATION("웹 애플리케이션 폴더 안은 쓸 수 없습니다."),
		NOT_WRITABLE("이 폴더에 파일을 쓸 수 없습니다. 서버 계정의 쓰기 권한을 확인해 주세요.");

		private final String message;

		Problem(String message) {
			this.message = message;
		}

		String message() {
			return message;
		}
	}

	/** 검증 결과. path(실제 경로)와 problem 중 하나만 있다. */
	record Result(Path path, Problem problem) {

		static Result ok(Path path) {
			return new Result(path, null);
		}

		static Result fail(Problem problem) {
			return new Result(null, problem);
		}

		boolean isValid() {
			return problem == null;
		}
	}

	private StoragePathValidator() {
	}

	/**
	 * @param raw            입력 경로
	 * @param forbiddenBases 저장 위치로 쓸 수 없는 폴더(웹 애플리케이션 배포 폴더 등). 없는 경로는 무시한다.
	 */
	static Result validate(String raw, List<Path> forbiddenBases) {
		if (raw == null || raw.isBlank()) {
			return Result.fail(Problem.REQUIRED);
		}
		String text = raw.strip();
		if (text.length() > MAX_LENGTH) {
			return Result.fail(Problem.TOO_LONG);
		}
		if (text.chars().anyMatch(Character::isISOControl)) {
			return Result.fail(Problem.INVALID);
		}
		Path path;
		try {
			path = Path.of(text);
		} catch (InvalidPathException e) {
			return Result.fail(Problem.INVALID);
		}
		if (!path.isAbsolute()) {
			return Result.fail(Problem.NOT_ABSOLUTE);
		}
		path = path.normalize();
		if (!Files.exists(path)) {
			return Result.fail(Problem.NOT_FOUND);
		}
		if (!Files.isDirectory(path)) {
			return Result.fail(Problem.NOT_DIRECTORY);
		}
		Path real;
		try {
			real = path.toRealPath();
		} catch (IOException e) {
			return Result.fail(Problem.NOT_FOUND);
		}
		if (real.getParent() == null || real.getNameCount() == 0) {
			return Result.fail(Problem.ROOT_NOT_ALLOWED);
		}
		for (Path base : forbiddenBases) {
			Path realBase = realOrNull(base);
			if (realBase != null && real.startsWith(realBase)) {
				return Result.fail(Problem.INSIDE_APPLICATION);
			}
		}
		if (!canWrite(real)) {
			return Result.fail(Problem.NOT_WRITABLE);
		}
		return Result.ok(real);
	}

	private static Path realOrNull(Path base) {
		if (base == null) {
			return null;
		}
		try {
			return base.toRealPath();
		} catch (IOException | SecurityException e) {
			return null;
		}
	}

	/** 시험 파일을 만들고 바로 지운다. 권한 속성만 보면 Windows ACL 등에서 실제 결과와 다를 수 있다. */
	private static boolean canWrite(Path directory) {
		Path probe = null;
		try {
			probe = Files.createTempFile(directory, ".write-check-", ".tmp");
			return true;
		} catch (IOException | SecurityException e) {
			return false;
		} finally {
			if (probe != null) {
				try {
					Files.deleteIfExists(probe);
				} catch (IOException ignored) {
					// 시험 파일 삭제 실패는 검증 결과에 영향을 주지 않는다.
				}
			}
		}
	}

}
