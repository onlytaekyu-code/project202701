package com.security.web.advisory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.security.web.advisory.AdvisoryFileStore.StoredFile;
import com.security.web.advisory.AdvisoryFileStore.TempFile;

/**
 * 원본 파일 저장(D-039-2): 크기·해시 계산, 상한, 서버가 만든 저장 키, 저장 위치 밖 접근 차단.
 */
class AdvisoryFileStoreTest {

	private final AdvisoryFileStore store = new AdvisoryFileStore();

	@TempDir
	Path root;

	@Test
	void receiveCountsBytesAndHashes() throws Exception {
		byte[] content = "가상 공지 파일 내용".getBytes(StandardCharsets.UTF_8);

		TempFile temp = store.receive(root, new ByteArrayInputStream(content));

		assertThat(temp.size()).isEqualTo(content.length);
		assertThat(temp.sha256()).isEqualTo(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)));
		assertThat(temp.path()).startsWith(root.resolve(AdvisoryFileStore.TEMP_DIR));
		assertThat(Files.readAllBytes(temp.path())).isEqualTo(content);
	}

	@Test
	void receiveStopsAtLimitAndRemovesTempFile() throws Exception {
		InputStream oversized = new InputStream() {
			private long remaining = AdvisoryFileStore.MAX_BYTES + 1;

			@Override
			public int read() {
				return remaining-- > 0 ? 'x' : -1;
			}

			@Override
			public int read(byte[] b, int off, int len) {
				if (remaining <= 0) {
					return -1;
				}
				int n = (int) Math.min(len, remaining);
				remaining -= n;
				return n;
			}
		};

		assertThatThrownBy(() -> store.receive(root, oversized)).isInstanceOf(AdvisoryFileStore.TooLargeException.class);
		try (var files = Files.list(root.resolve(AdvisoryFileStore.TEMP_DIR))) {
			assertThat(files).as("임시 파일이 남지 않는다").isEmpty();
		}
	}

	@Test
	void promoteMovesToServerGeneratedKey() throws Exception {
		TempFile temp = store.receive(root, new ByteArrayInputStream(new byte[] { 1, 2, 3 }));

		StoredFile stored = store.promote(temp, root, "2026-05");

		assertThat(stored.key()).matches(AdvisoryFileStore.STORAGE_KEY.pattern());
		assertThat(stored.key()).startsWith("advisory/2026/05/");
		assertThat(stored.path()).exists();
		assertThat(temp.path()).doesNotExist();
		assertThat(store.resolve(root, stored.key())).isEqualTo(stored.path());
	}

	@Test
	void resolveRejectsKeysOutsideFormat() {
		assertThatThrownBy(() -> store.resolve(root, "../secret.xlsx")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.resolve(root, "advisory/2026/05/../../x.xlsx"))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.resolve(root, "/etc/passwd")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> store.resolve(root, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void deleteQuietlyIgnoresMissingFile() throws IOException {
		store.deleteQuietly(root.resolve("missing.xlsx"));
		store.deleteQuietly(null);
		try (var files = Files.list(root)) {
			assertThat(files).isEmpty();
		}
	}

}
