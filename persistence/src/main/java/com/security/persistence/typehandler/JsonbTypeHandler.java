package com.security.persistence.typehandler;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;

import com.security.persistence.type.JsonbValue;

/**
 * {@link JsonbValue} 바인딩.
 * <p>
 * 문자열을 {@link Types#OTHER}로 보내면 PostgreSQL이 대상 컬럼 타입(jsonb)으로 해석한다.
 * 드라이버 전용 클래스(PGobject)를 쓰지 않으므로 persistence 모듈은 드라이버에 컴파일 의존하지 않는다(runtime scope 유지).
 */
@MappedTypes(JsonbValue.class)
public class JsonbTypeHandler extends BaseTypeHandler<JsonbValue> {

	@Override
	public void setNonNullParameter(PreparedStatement ps, int i, JsonbValue parameter, JdbcType jdbcType)
			throws SQLException {
		ps.setObject(i, parameter.json(), Types.OTHER);
	}

	@Override
	public JsonbValue getNullableResult(ResultSet rs, String columnName) throws SQLException {
		return toValue(rs.getString(columnName));
	}

	@Override
	public JsonbValue getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
		return toValue(rs.getString(columnIndex));
	}

	@Override
	public JsonbValue getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
		return toValue(cs.getString(columnIndex));
	}

	private static JsonbValue toValue(String json) {
		return (json == null) ? null : new JsonbValue(json);
	}

}
