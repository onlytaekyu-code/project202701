<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-06 공지 수신·업로드 이력 목록(AdvisoryHistoryPageController, DEV-01-03). 조회자 이상.
  - advisory-history.js가 GET /api/v1/advisory-imports(조건·페이지)로 읽는다. 조회 조건은 URL에 유지한다.
  - 조건 오류는 입력 영역과 분리한 history-query-error 상자에 모아 보이고, 틀린 칸은 테두리로만 표시한다.
  - 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-history-page">
			<p class="page-desc">업로드한 공지 파일과 처리 상태, 적재 건수를 확인합니다. 파일을 누르면 상세(수신 행·제외 사유·중복 시도)를 봅니다.</p>
			<div id="history-alert" class="alert" role="alert" hidden></div>

			<form id="history-filter" class="filter-bar" role="search" aria-label="업로드 이력 검색" novalidate>
				<div class="form-field">
					<label class="form-label" for="filter-from">등록일 시작</label>
					<input id="filter-from" name="from" type="date" class="input">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-to">등록일 끝</label>
					<input id="filter-to" name="to" type="date" class="input">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-reportMonth">기준월</label>
					<input id="filter-reportMonth" name="reportMonth" type="month" class="input">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-status">상태</label>
					<select id="filter-status" name="status" class="select">
						<option value="">전체</option>
						<option value="RECEIVED">분석 완료</option>
						<option value="PREVIEWED">미리보기 완료</option>
						<option value="COMMITTED">적재 완료</option>
						<option value="DUPLICATE">중복</option>
						<option value="FAILED">실패</option>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-q">파일명</label>
					<input id="filter-q" name="q" type="search" class="input" maxlength="100" autocomplete="off">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-source">출처</label>
					<input id="filter-source" name="source" type="search" class="input" maxlength="100" autocomplete="off">
				</div>
				<div class="form-actions">
					<button type="submit" class="button button--primary">조회</button>
					<button type="button" id="history-filter-reset" class="button button--secondary">초기화</button>
				</div>
			</form>

			<div id="history-query-error" class="error-summary" role="alert" tabindex="-1" hidden></div>

			<div class="result-meta">
				<span><span id="history-result-count" role="status"></span> <span id="history-result-asof"></span></span>
				<span>
					<label for="history-sort">정렬</label>
					<select id="history-sort" class="select select--inline">
						<option value="createdAt,desc">등록일 최신순</option>
						<option value="createdAt,asc">등록일 오래된순</option>
						<option value="reportMonth,desc">기준월 최신순</option>
						<option value="reportMonth,asc">기준월 오래된순</option>
						<option value="filename,asc">파일명 오름차순</option>
						<option value="filename,desc">파일명 내림차순</option>
						<option value="committedAt,desc">적재일 최신순</option>
						<option value="committedAt,asc">적재일 오래된순</option>
					</select>
					<label for="history-page-size">페이지당</label>
					<select id="history-page-size" class="select select--inline">
						<option value="20">20행</option>
						<option value="50">50행</option>
						<option value="100">100행</option>
					</select>
				</span>
			</div>

			<div class="table-wrap">
				<table class="table" id="history-table" aria-describedby="history-result-count">
					<thead>
						<tr>
							<th scope="col">등록 시각</th>
							<th scope="col">파일</th>
							<th scope="col">기준월</th>
							<th scope="col">상태</th>
							<th scope="col" class="num">값 있는 행</th>
							<th scope="col" class="num">정상</th>
							<th scope="col" class="num">후보</th>
							<th scope="col" class="num">제외</th>
							<th scope="col">등록자</th>
							<th scope="col">적재 시각</th>
						</tr>
					</thead>
					<tbody id="history-tbody"></tbody>
				</table>
				<div id="history-state" class="state" hidden></div>
			</div>

			<nav class="pagination" aria-label="업로드 이력 페이지">
				<button type="button" id="history-prev" class="button button--secondary button--small">이전</button>
				<span id="history-page-info"></span>
				<button type="button" id="history-next" class="button button--secondary button--small">다음</button>
			</nav>
		</div>
<c:set var="pageScript" value="/js/pages/vuln/advisory-history.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
