<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  로그인 후 첫 화면(HomeController). 대시보드(UI-01, WP-02-05) 구현 전까지 사용한다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<section class="card" aria-labelledby="home-account-title">
			<h2 id="home-account-title" class="card__title">로그인 정보</h2>
			<dl class="info-list">
				<dt>사용자</dt>
				<dd><c:out value="${layout.userDisplayName}"/></dd>
				<dt>계정 ID</dt>
				<dd><c:out value="${layout.userLoginId}"/></dd>
				<dt>역할</dt>
				<dd><c:out value="${layout.userRoleLabels}"/></dd>
				<dt>화면 기준 시각</dt>
				<dd><c:out value="${renderedAt}"/> (Asia/Seoul)</dd>
			</dl>
		</section>
		<section class="card" aria-labelledby="home-status-title">
			<h2 id="home-status-title" class="card__title">화면 준비 상태</h2>
			<p>업무 화면은 개발 단계별로 추가됩니다. 왼쪽 메뉴에서 "준비 중"으로 표시된 화면은 아직 사용할 수 없습니다.</p>
		</section>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
