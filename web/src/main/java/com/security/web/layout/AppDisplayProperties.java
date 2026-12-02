package com.security.web.layout;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.security.common.code.CollectionMode;

/**
 * 화면 헤더에 표시할 실행 환경과 데이터 모드(설계서 v1.4 §1 "개발환경 및 MOCK/REAL 명시", UX-06).
 * <p>
 * 데이터 모드는 이 웹이 연결된 DB의 데이터가 모의(MOCK)인지 실제(REAL)인지를 뜻한다. 모의 데이터와 실제 데이터는
 * 별도 DB로 운영하므로(CLAUDE.md §4-1) 배포 설정으로 지정한다. 지정하지 않으면 "모드 미설정"으로 표시하며
 * 임의로 MOCK이나 REAL로 표시하지 않는다.
 * <p>
 * 데이터 모드는 보류된 이전 계획(v1.4)의 개념이라 현재 헤더에 표시하지 않는다(D-033). 설정은 보류 계획 재개 시를 위해 남긴다.
 *
 * @param environment 실행 환경. 지정하지 않으면 DEV
 * @param dataMode    데이터 모드. 지정하지 않으면 null(미설정)
 */
@ConfigurationProperties("app.display")
public record AppDisplayProperties(DisplayEnvironment environment, CollectionMode dataMode) {

	public AppDisplayProperties {
		if (environment == null) {
			environment = DisplayEnvironment.DEV;
		}
	}

	/** 실행 환경 표시. */
	public enum DisplayEnvironment {

		DEV("개발환경"),
		TEST("시험환경"),
		PROD("운영환경");

		private final String label;

		DisplayEnvironment(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}

	}

}
