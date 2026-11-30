<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  공통 오류 화면(AppErrorController). 상태 코드, 고정 안내 문구, trace ID만 표시한다.
  예외 내용, 요청 경로, 입력값은 표시하지 않는다. 화면 디자인은 DEV-02 공통 레이아웃에서 적용한다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex">
<title>오류 - Project202701</title>
</head>
<body>
	<main>
		<h1>요청을 처리하지 못했습니다</h1>
		<p><c:out value="${errorMessage}"/></p>
		<dl>
			<dt>상태 코드</dt>
			<dd><c:out value="${statusCode}"/></dd>
			<c:if test="${not empty traceId}">
				<dt>trace ID</dt>
				<dd><c:out value="${traceId}"/></dd>
			</c:if>
		</dl>
		<p><a href="<c:url value='/'/>">첫 화면으로 이동</a></p>
	</main>
</body>
</html>
