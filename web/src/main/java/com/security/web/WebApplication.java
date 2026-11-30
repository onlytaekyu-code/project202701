package com.security.web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

import com.security.persistence.PersistenceConfiguration;

/**
 * 웹 WAR 진입점. 관리·조회·작업 등록만 담당하며 원격 대상 및 수집기와 직접 통신하지 않는다.
 * DB 스키마 변경은 db-migration 모듈이 전담하므로 이 모듈에는 Flyway 의존성을 두지 않는다.
 * persistence 모듈의 Mapper·서비스·TypeHandler는 {@link PersistenceConfiguration}으로 가져온다.
 */
@SpringBootApplication
@Import(PersistenceConfiguration.class)
public class WebApplication {

	public static void main(String[] args) {
		SpringApplication.run(WebApplication.class, args);
	}

}
