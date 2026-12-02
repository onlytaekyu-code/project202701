package com.security.web.advisory;

import org.apache.poi.openxml4j.util.ZipSecureFile;

/**
 * POI 압축 폭탄 방어 한도(JVM 전역, D-040-4). XLSX를 여는 모든 코드가 열기 전에 {@link #apply()}를 부른다.
 */
final class PoiLimits {

	/** 항목(시트 XML 등) 하나의 압축 해제 크기 상한. 공지 파일 규모(수백 행)보다 충분히 크고 메모리를 지킬 수 있는 값. */
	static final long MAX_ENTRY_SIZE = 64L * 1024 * 1024;
	static final long MAX_ENTRY_COUNT = 500;
	static final double MIN_INFLATE_RATIO = 0.01d;

	static {
		ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
		ZipSecureFile.setMaxEntrySize(MAX_ENTRY_SIZE);
		ZipSecureFile.setMaxFileCount(MAX_ENTRY_COUNT);
	}

	private PoiLimits() {
	}

	/** 클래스 초기화로 한도가 설정되었음을 보장한다(여러 번 불러도 같다). */
	static void apply() {
		// 정적 초기화 블록이 한 번 실행된다.
	}

}
