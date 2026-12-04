package com.security.web.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.reflection.MetaObject;
import org.apache.ibatis.reflection.ParamNameResolver;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.security.persistence.inventory.CodeMapper;
import com.security.persistence.inventory.InventoryMapper;
import com.security.persistence.inventory.OrganizationMapper;
import com.security.persistence.type.JsonbValue;
import com.security.persistence.typehandler.JsonbTypeHandler;
import com.security.persistence.typehandler.UuidTypeHandler;

/**
 * DEV-03 Mapper XML 정적 확인(DB 없음). 앱 기동 때에야 드러나는 오류를 단위 테스트로 미리 잡는다.
 * <ul>
 * <li>XML을 MyBatis 설정(PersistenceConfiguration과 같은 TypeHandler·camelCase)으로 파싱한다: 문법, resultType 클래스.</li>
 * <li>Mapper 인터페이스의 모든 메서드에 같은 ID의 SQL이 있다.</li>
 * <li>여러 입력 조합으로 동적 SQL(if·choose·foreach)을 만들고, 모든 #{...}가 파라미터에서 값을 찾는지 확인한다.</li>
 * <li>${...} 치환을 쓰지 않는다(§8.1).</li>
 * </ul>
 * 실제 SQL 실행·컬럼 이름·권한은 개발자 DB 시험으로 확인한다.
 */
class InventoryMapperXmlTest {

	private static final List<Class<?>> MAPPERS = List.of(OrganizationMapper.class, InventoryMapper.class,
			CodeMapper.class);

	/** 문자열 파라미터에 넣어 볼 값: 빈 값과 각 choose 분기(정렬 키, 코드 그룹, 주의 필터). */
	@ParameterizedTest
	@ValueSource(strings = { "", "x", "ASSET_TYPE", "PRODUCT_CATEGORY", "systemCode", "name", "environment",
			"status", "assetCode", "hostname", "assetType", "softwareCount", "lastVerifiedOn", "UNMAPPED",
			"VERSION_UNKNOWN", "VERIFIED_UNKNOWN" })
	void everyStatementBuildsAndBindsAllParameters(String text) throws Exception {
		Configuration configuration = configuration();
		for (Class<?> mapper : MAPPERS) {
			for (Method method : mapper.getDeclaredMethods()) {
				if (method.isDefault() || method.isSynthetic()) {
					continue;
				}
				String id = mapper.getName() + "." + method.getName();
				assertThat(configuration.hasStatement(id)).as(id).isTrue();
				MappedStatement statement = configuration.getMappedStatement(id);
				for (boolean nulls : new boolean[] { false, true }) {
					Object[] args = Arrays.stream(method.getParameterTypes())
							.map(type -> sample(type, text.isEmpty() ? "x" : text, nulls))
							.toArray();
					Object parameter = new ParamNameResolver(configuration, method).getNamedParams(args);
					BoundSql sql = statement.getBoundSql(parameter);
					assertThat(sql.getSql()).as(id).doesNotContain("${");
					for (ParameterMapping mapping : sql.getParameterMappings()) {
						String property = mapping.getProperty();
						if (sql.hasAdditionalParameter(property) || parameter == null
								|| configuration.getTypeHandlerRegistry().hasTypeHandler(parameter.getClass())) {
							continue;
						}
						MetaObject meta = configuration.newMetaObject(parameter);
						// 없는 속성이면 예외가 난다(오타·record 필드 불일치).
						meta.getValue(property);
					}
				}
			}
		}
	}

	/** 시스템 목록: 운영 상태를 고르지 않고 폐기 제외를 고르면 폐기를 뺀다. 상태를 고르면 그 상태만 본다(D-066). */
	@org.junit.jupiter.api.Test
	void systemListExcludesRetiredOnlyWhenAskedAndNoStatusChosen() throws Exception {
		Configuration configuration = configuration();
		for (String id : List.of("countSystems", "selectSystems")) {
			MappedStatement statement = configuration.getMappedStatement(OrganizationMapper.class.getName() + "." + id);
			assertThat(sqlOf(statement, null, false)).as(id).contains("<> 'RETIRED'");
			assertThat(sqlOf(statement, null, true)).as(id).doesNotContain("RETIRED");
			assertThat(sqlOf(statement, "RETIRED", false)).as(id).doesNotContain("<> 'RETIRED'");
		}
	}

	private static String sqlOf(MappedStatement statement, String status, boolean includeRetired) {
		java.util.Map<String, Object> p = new java.util.HashMap<>();
		for (String key : List.of("companyId", "teamId", "namePattern", "environment")) {
			p.put(key, null);
		}
		p.put("status", status);
		p.put("includeRetired", includeRetired);
		p.put("sortKey", "updatedAt");
		p.put("desc", true);
		p.put("limit", 20);
		p.put("offset", 0L);
		return statement.getBoundSql(p).getSql();
	}

	private static Configuration configuration() throws Exception {
		Configuration configuration = new Configuration();
		configuration.getTypeHandlerRegistry().register(UuidTypeHandler.class);
		configuration.getTypeHandlerRegistry().register(JsonbTypeHandler.class);
		configuration.setMapUnderscoreToCamelCase(true);
		for (Class<?> mapper : MAPPERS) {
			String resource = mapper.getName().replace('.', '/') + ".xml";
			try (InputStream in = mapper.getClassLoader().getResourceAsStream(resource)) {
				assertThat(in).as(resource).isNotNull();
				new XMLMapperBuilder(in, configuration, resource, configuration.getSqlFragments()).parse();
			}
		}
		return configuration;
	}

	/** 형식별 표본 값. nulls면 참조형은 null(선택 조건이 빠진 경우). */
	private static Object sample(Class<?> type, String text, boolean nulls) {
		if (type == int.class) {
			return 1;
		}
		if (type == long.class) {
			return 1L;
		}
		if (type == boolean.class) {
			return true;
		}
		if (nulls && !type.isRecord()) {
			return null;
		}
		if (type == String.class) {
			return text;
		}
		if (type == UUID.class) {
			return UUID.randomUUID();
		}
		if (type == Integer.class) {
			return 1;
		}
		if (type == Long.class) {
			return 1L;
		}
		if (type == Boolean.class) {
			return Boolean.TRUE;
		}
		if (type == LocalDate.class) {
			return LocalDate.of(2026, 1, 1);
		}
		if (type == JsonbValue.class) {
			return new JsonbValue("{}");
		}
		if (List.class.isAssignableFrom(type)) {
			return List.of();
		}
		if (type.isRecord()) {
			RecordComponent[] components = type.getRecordComponents();
			Class<?>[] types = Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new);
			List<Object> values = new ArrayList<>();
			for (Class<?> component : types) {
				values.add(sample(component, text, false));
			}
			try {
				Constructor<?> constructor = type.getDeclaredConstructor(types);
				return constructor.newInstance(values.toArray());
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(type.getName(), e);
			}
		}
		throw new IllegalStateException("no sample for " + type.getName());
	}

}
