package com.security.persistence;

import org.apache.ibatis.annotations.Mapper;
import org.mybatis.spring.annotation.MapperScan;
import org.mybatis.spring.boot.autoconfigure.ConfigurationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

import com.security.persistence.typehandler.JsonbTypeHandler;
import com.security.persistence.typehandler.UuidTypeHandler;

/**
 * persistence 모듈 설정. 웹·수집기 애플리케이션이 {@code @Import(PersistenceConfiguration.class)}로 가져온다.
 * <ul>
 * <li>이 패키지 아래의 서비스({@code @Service})와 {@code @Mapper} 인터페이스만 등록한다.</li>
 * <li>Mapper XML은 인터페이스와 같은 패키지 경로(src/main/resources/com/security/...)에 두어 자동으로 읽힌다.</li>
 * <li>UUID, jsonb TypeHandler를 등록하고 컬럼명 snake_case를 camelCase 속성에 매핑한다.</li>
 * </ul>
 * 쿼리 timeout 등 실행 단위별 값은 각 애플리케이션의 {@code mybatis.configuration.*} 설정에 둔다.
 */
@Configuration(proxyBeanMethods = false)
// 이 설정 클래스는 @Import로만 등록한다(스캔으로 한 번 더 등록되지 않게 제외).
@ComponentScan(basePackageClasses = PersistenceConfiguration.class,
		excludeFilters = @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = PersistenceConfiguration.class))
@MapperScan(basePackageClasses = PersistenceConfiguration.class, annotationClass = Mapper.class)
public class PersistenceConfiguration {

	@Bean
	ConfigurationCustomizer persistenceMybatisCustomizer() {
		return configuration -> {
			configuration.getTypeHandlerRegistry().register(UuidTypeHandler.class);
			configuration.getTypeHandlerRegistry().register(JsonbTypeHandler.class);
			configuration.setMapUnderscoreToCamelCase(true);
		};
	}

}
