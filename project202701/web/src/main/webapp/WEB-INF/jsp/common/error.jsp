<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  공통 오류 화면(AppErrorController). 상태 코드, 고정 안내 문구, trace ID만 표시한다.
  예외 내용, 요청 경로, 입력값은 표시하지 않는다.
  오류 화면 자체가 실패하지 않도록 메뉴가 있는 공통 레이아웃 대신 단독 화면으로 표시한다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title>오류 - Project202701</title>
</head>
<body class="auth">
<main class="auth-main">
	<section class="auth-card" aria-labelledby="error-title">
		<p class="auth-card__brand">Project202701</p>
		<h1 id="error-title" class="auth-card__title">요청을 처리하지 못했습니다</h1>
		<div class="alert alert--danger" role="alert"><c:out value="${errorMessage}"/></div>
		<dl class="info-list">
			<dt>상태 코드</dt>
			<dd><c:out value="${statusCode}"/></dd>
			<c:if test="${not empty traceId}">
				<dt>trace ID</dt>
				<dd><code class="mono"><c:out value="${traceId}"/></code></dd>
			</c:if>
		</dl>
		<div class="form-actions">
			<c:choose>
				<c:when test="${layout.authenticated}">
					<a class="button button--primary" href="<c:url value='/'/>">첫 화면으로 이동</a>
					<%-- 역할이 없는 계정은 첫 화면도 403이므로 여기서 로그아웃할 수 있게 한다. --%>
					<form method="post" action="<c:url value='/logout'/>">
						<input type="hidden" name="<c:out value='${_csrf.parameterName}'/>" value="<c:out value='${_csrf.token}'/>">
						<button type="submit" class="button button--secondary">로그아웃</button>
					</form>
				</c:when>
				<c:otherwise>
					<a class="button button--primary" href="<c:url value='/login'/>">로그인 화면으로 이동</a>
				</c:otherwise>
			</c:choose>
		</div>
	</section>
</main>
</body>
</html>
