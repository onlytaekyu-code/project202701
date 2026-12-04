package com.security.web.security;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import javax.sql.DataSource;

/**
 * 개발 전용 자동 로그인(D-058)에서 지정 계정을 찾지 못했을 때 원인 확인용 정보를 만든다.
 * <p>
 * 웹이 실제로 연결한 DB(접속 URL의 호스트·포트·DB 이름, DB 계정)와 계정 테이블 건수만 보여 준다.
 * 비밀번호와 URL 쿼리 문자열(접속 옵션)은 내보내지 않는다. dev 프로필에서만 만들어진다.
 */
final class DevAutoLoginDiagnostics {

	/** 로그인 ID는 바인딩한다. 대소문자·앞뒤 공백만 다른 계정도 함께 센다. */
	private static final String SQL = "SELECT current_database(), current_user, "
			+ "(SELECT count(*) FROM app.users), "
			+ "(SELECT count(*) FROM app.users WHERE lower(btrim(login_id)) = ?)";

	private final DataSource dataSource;

	DevAutoLoginDiagnostics(DataSource dataSource) {
		this.dataSource = dataSource;
	}

	String describe(String loginId) {
		try (Connection connection = dataSource.getConnection();
				PreparedStatement statement = connection.prepareStatement(SQL)) {
			statement.setQueryTimeout(5);
			statement.setString(1, loginId);
			try (ResultSet rs = statement.executeQuery()) {
				if (!rs.next()) {
					return "no result";
				}
				return "url=" + withoutQuery(connection.getMetaData().getURL())
						+ ", database=" + rs.getString(1)
						+ ", dbUser=" + rs.getString(2)
						+ ", app.users rows=" + rs.getLong(3)
						+ ", rows matching '" + loginId + "' (case/space-insensitive)=" + rs.getLong(4);
			}
		} catch (SQLException | RuntimeException e) {
			return "diagnostics failed: " + e.getClass().getSimpleName();
		}
	}

	static String withoutQuery(String url) {
		if (url == null) {
			return "unknown";
		}
		int query = url.indexOf('?');
		return query < 0 ? url : url.substring(0, query);
	}

}
