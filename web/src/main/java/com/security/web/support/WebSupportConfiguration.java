package com.security.web.support;

import java.util.EnumSet;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import jakarta.servlet.DispatcherType;

/**
 * 웹 공통 필터 등록.
 */
@Configuration(proxyBeanMethods = false)
public class WebSupportConfiguration {

	/**
	 * traceId 필터는 가장 먼저 실행한다. 이후 필터(인증 등)의 로그와 오류 응답에도 traceId가 남게 한다.
	 * 기본 FilterRegistrationBean은 ERROR 디스패치를 포함하지 않으므로 명시한다.
	 */
	@Bean
	FilterRegistrationBean<TraceIdFilter> traceIdFilterRegistration() {
		FilterRegistrationBean<TraceIdFilter> registration = new FilterRegistrationBean<>(new TraceIdFilter());
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		registration.setDispatcherTypes(EnumSet.of(DispatcherType.REQUEST, DispatcherType.ERROR, DispatcherType.ASYNC));
		registration.addUrlPatterns("/*");
		return registration;
	}

}
