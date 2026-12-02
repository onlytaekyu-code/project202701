package com.security.web.setting;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.security.web.setting.StoragePathValidator.Problem;
import com.security.web.setting.StoragePathValidator.Result;

/**
 * 파일 저장 위치 검증(D-039-2). 실제 파일시스템의 임시 폴더만 쓴다.
 */
class StoragePathValidatorTest {

	@TempDir
	Path tempDir;

	@Test
	void acceptsExistingWritableDirectoryAndReturnsRealPath() throws IOException {
		Path storage = Files.createDirectory(tempDir.resolve("storage"));

		Result result = StoragePathValidator.validate("  " + storage + "  ", List.of());

		assertThat(result.isValid()).isTrue();
		assertThat(result.path()).isEqualTo(storage.toRealPath());
		try (var files = Files.list(storage)) {
			assertThat(files).as("쓰기 확인 파일은 남지 않는다").isEmpty();
		}
	}

	@Test
	void rejectsBlank() {
		assertThat(StoragePathValidator.validate(null, List.of()).problem()).isEqualTo(Problem.REQUIRED);
		assertThat(StoragePathValidator.validate("   ", List.of()).problem()).isEqualTo(Problem.REQUIRED);
	}

	@Test
	void rejectsTooLong() {
		String longPath = tempDir.toString() + "/" + "a".repeat(StoragePathValidator.MAX_LENGTH);
		assertThat(StoragePathValidator.validate(longPath, List.of()).problem()).isEqualTo(Problem.TOO_LONG);
	}

	@Test
	void rejectsControlCharacters() {
		assertThat(StoragePathValidator.validate(tempDir + "\u0001x", List.of()).problem()).isEqualTo(Problem.INVALID);
	}

	@Test
	void rejectsRelativePath() {
		assertThat(StoragePathValidator.validate("storage/files", List.of()).problem()).isEqualTo(Problem.NOT_ABSOLUTE);
	}

	@Test
	void rejectsMissingDirectory() {
		Path missing = tempDir.resolve("missing");
		assertThat(StoragePathValidator.validate(missing.toString(), List.of()).problem()).isEqualTo(Problem.NOT_FOUND);
	}

	@Test
	void rejectsFile() throws IOException {
		Path file = Files.createFile(tempDir.resolve("file.txt"));
		assertThat(StoragePathValidator.validate(file.toString(), List.of()).problem()).isEqualTo(Problem.NOT_DIRECTORY);
	}

	@Test
	void rejectsFileSystemRoot() {
		Path root = tempDir.toAbsolutePath().getRoot();
		assertThat(StoragePathValidator.validate(root.toString(), List.of()).problem()).isEqualTo(Problem.ROOT_NOT_ALLOWED);
	}

	@Test
	void rejectsDirectoryInsideApplication() throws IOException {
		Path app = Files.createDirectory(tempDir.resolve("webapp"));
		Path inside = Files.createDirectory(app.resolve("uploads"));

		assertThat(StoragePathValidator.validate(inside.toString(), List.of(app)).problem())
				.isEqualTo(Problem.INSIDE_APPLICATION);
		assertThat(StoragePathValidator.validate(app.toString(), List.of(app)).problem())
				.isEqualTo(Problem.INSIDE_APPLICATION);
	}

	@Test
	void normalizesParentReferences() throws IOException {
		Path storage = Files.createDirectory(tempDir.resolve("storage"));
		String withDots = tempDir.resolve("other").resolve("..").resolve("storage").toString();

		Result result = StoragePathValidator.validate(withDots, List.of());

		assertThat(result.isValid()).isTrue();
		assertThat(result.path()).isEqualTo(storage.toRealPath());
	}

}
