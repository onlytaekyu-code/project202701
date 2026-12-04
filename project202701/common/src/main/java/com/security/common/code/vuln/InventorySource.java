package com.security.common.code.vuln;

/**
 * 설치 제품 값의 출처(sub01 SCR-08 "수동/파일/수집 구분", D-063 AI 진행 5).
 * <p>
 * 상수 이름이 DB 저장 값이다. 대상 컬럼: asset_software.effective_source, asset_software_history.source
 */
public enum InventorySource {
	/** 화면 수동 입력(DEV-03) */
	MANUAL,
	/** 표준 XLSX(DEV-04) */
	XLSX,
	/** 오프라인 수집 JSON(DEV-07) */
	COLLECTOR;
}
