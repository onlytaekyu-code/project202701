<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  UI-00 로그인. LoginController(GET /login)와 LoginRateLimitFilter(429)가 이 JSP를 쓴다.
  - F01 계정 ID: 실패 후에는 형식 검사를 통과한 ID만 다시 채운다(lastLoginId).
  - F02 비밀번호: 다시 채우지 않는다. 표시·로그 금지.
  - A01 로그인: POST /login(Spring Security). A02 입력 초기화: 서버 요청 없이 입력값만 지운다(login.js).
  - 실패 문구는 원인과 관계없이 같다(계정 존재 노출 방지). loginMessage는 서버가 정한 고정 코드다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title>로그인 - Project202701</title>
</head>
<body class="auth">
<main class="auth-main">
	<section class="auth-card" aria-labelledby="login-title">
		<p class="auth-card__brand">Project202701</p>
		<h1 id="login-title" class="auth-card__title">로그인</h1>
		<p class="auth-card__desc">개별 계정으로 로그인하세요.</p>

		<c:choose>
			<c:when test="${loginMessage eq 'FAILED'}">
				<div class="alert alert--danger" role="alert">계정 또는 비밀번호를 확인해 주세요. 연속으로 실패하면 잠시 로그인이 제한됩니다.</div>
			</c:when>
			<c:when test="${loginMessage eq 'RATE_LIMITED'}">
				<div class="alert alert--warning" role="alert">로그인 요청이 너무 많습니다. 1분 뒤 다시 시도해 주세요.</div>
			</c:when>
			<c:when test="${loginMessage eq 'UNAVAILABLE'}">
				<div class="alert alert--danger" role="alert">로그인을 처리하지 못했습니다. 잠시 후 다시 시도하고, 문제가 계속되면 관리자에게 문의해 주세요.</div>
			</c:when>
			<c:when test="${loginMessage eq 'EXPIRED'}">
				<div class="alert alert--info" role="status">세션이 만료되었습니다. 다시 로그인해 주세요.</div>
			</c:when>
			<c:when test="${loginMessage eq 'LOGGED_OUT'}">
				<div class="alert alert--info" role="status">로그아웃했습니다.</div>
			</c:when>
		</c:choose>

		<form id="login-form" class="form" method="post" action="<c:url value='/login'/>" novalidate>
			<input type="hidden" name="<c:out value='${_csrf.parameterName}'/>" value="<c:out value='${_csrf.token}'/>">
			<div class="form-field">
				<label class="form-label" for="loginId">계정 ID<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
				<input id="loginId" name="loginId" type="text" class="input" autocomplete="username" autocapitalize="none"
					spellcheck="false" maxlength="64" required aria-describedby="loginId-error"
					value="<c:out value='${lastLoginId}'/>">
				<p id="loginId-error" class="form-error" hidden></p>
			</div>
			<div class="form-field">
				<label class="form-label" for="password">비밀번호<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
				<input id="password" name="password" type="password" class="input" autocomplete="current-password"
					required aria-describedby="password-error">
				<p id="password-error" class="form-error" hidden></p>
			</div>
			<div class="form-actions">
				<button type="submit" id="login-submit" class="button button--primary">로그인</button>
				<button type="button" id="login-reset" class="button button--secondary">입력 초기화</button>
			</div>
			<p class="form-hint">* 표시는 필수 입력 항목입니다.</p>
		</form>
	</section>
</main>
<script type="module" src="<c:url value='/js/pages/login.js'/>"></script>
</body>
</html>
