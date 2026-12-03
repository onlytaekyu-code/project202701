package com.security.persistence.advisory;

import com.security.persistence.type.JsonbValue;

/**
 * 승인 규칙의 영향 버전 조건 한 줄(affected_version_rule INSERT 값).
 */
public record VersionRuleWrite(int seq, String versionScheme, String kind, String lowerBound, boolean lowerInclusive,
		String upperBound, boolean upperInclusive, String exactVersion, String branch, String rawText,
		JsonbValue flags) {
}
