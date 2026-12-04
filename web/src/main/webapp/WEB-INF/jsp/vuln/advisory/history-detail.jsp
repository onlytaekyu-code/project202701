<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-06 공지 업로드 상세(AdvisoryHistoryPageController, DEV-01-03). 조회자 이상.
  - advisory-history-detail.js가 GET .../{id}/summary(건수·중복 시도), .../{id}/receipts(수신 행)를 읽는다.
  - 원본 내려받기(.../{id}/file)와 매핑 화면 이동은 작업자 이상에게만 보인다(서버가 다시 검사).
  - 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-history-detail-page" data-batch-id="<c:out value='${batchId}'/>"
			data-can-operate="<c:out value='${canOperate}'/>">
			<p class="page-desc"><a href="<c:url value='/vuln/advisories/history'/>">업로드 이력으로</a></p>
			<div id="detail-alert" class="alert" role="alert" hidden></div>
			<div id="detail-load-state" class="state">불러오는 중입니다.</div>

			<section id="detail-card" class="card" aria-labelledby="detail-title" hidden>
				<h2 id="detail-title" class="card__title">업로드</h2>
				<dl class="info-list">
					<dt>업로드 ID</dt>
					<dd id="detail-id" class="mono"></dd>
					<dt>파일</dt>
					<dd id="detail-file"></dd>
					<dt>기준월</dt>
					<dd id="detail-month"></dd>
					<dt>상태</dt>
					<dd id="detail-status"></dd>
					<dt>등록</dt>
					<dd id="detail-created"></dd>
					<dt>SHA-256</dt>
					<dd id="detail-sha256" class="mono cell-wrap"></dd>
					<dt>적재 시트·헤더 행</dt>
					<dd id="detail-sheet"></dd>
					<dt>양식 버전</dt>
					<dd id="detail-template"></dd>
					<dt>적재 시각</dt>
					<dd id="detail-committed"></dd>
					<dt>비고</dt>
					<dd id="detail-note" class="cell-wrap"></dd>
				</dl>
				<dl class="info-list" id="detail-counts"></dl>
				<div id="detail-actions" class="form-actions"></div>
			</section>

			<section id="duplicate-card" class="card" aria-labelledby="duplicate-title" hidden>
				<h2 id="duplicate-title" class="card__title">중복 시도</h2>
				<p id="duplicate-original" class="form-hint" hidden></p>
				<div class="table-wrap table-wrap--auto">
					<table class="table" id="duplicate-table">
						<thead>
							<tr>
								<th scope="col">시도 시각</th>
								<th scope="col">파일명</th>
								<th scope="col">기준월</th>
								<th scope="col">등록자</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
				</div>
			</section>

			<section id="receipt-card" class="card" aria-labelledby="receipt-title" hidden>
				<h2 id="receipt-title" class="card__title">수신 행</h2>
				<p class="form-hint">적재한 행의 처리 결과입니다. 내용은 앞부분만 보이며 '보기'로 표준 필드 전체와 원본 셀(매핑하지 않은 열 포함)을 볼 수 있습니다. 빈 행은 수신 행을 만들지 않고 건수만 셉니다.</p>
				<div class="filter-bar">
					<div class="form-field">
						<label class="form-label" for="receipt-filter">표시</label>
						<select id="receipt-filter" class="select">
							<option value="">전체</option>
							<option value="RECEIVED">정상</option>
							<option value="CANDIDATE">후보(제목·내용 중 하나 없음)</option>
							<option value="EXCLUDED">제외</option>
							<option value="WARNING">경고 있음</option>
						</select>
					</div>
				</div>
				<div class="result-meta">
					<span id="receipt-result-count" role="status"></span>
				</div>
				<div class="table-wrap">
					<table class="table" id="receipt-table" aria-describedby="receipt-result-count">
						<thead>
							<tr>
								<th scope="col" class="num">행</th>
								<th scope="col">상태</th>
								<th scope="col">출처</th>
								<th scope="col">제목</th>
								<th scope="col">내용(앞부분)</th>
								<th scope="col">등록일</th>
								<th scope="col">경고·사유</th>
								<th scope="col"><span class="visually-hidden">원본 행 보기</span></th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div id="receipt-state" class="state" hidden></div>
				</div>
				<nav class="pagination" aria-label="수신 행 페이지">
					<button type="button" id="receipt-prev" class="button button--secondary button--small">이전</button>
					<span id="receipt-page-info"></span>
					<button type="button" id="receipt-next" class="button button--secondary button--small">다음</button>
				</nav>
			</section>
		</div>

		<dialog id="receipt-dialog" class="dialog dialog--wide" aria-labelledby="receipt-dialog-title">
			<div class="dialog__header">
				<h2 id="receipt-dialog-title" class="dialog__title">수신 행</h2>
			</div>
			<div class="dialog__body">
				<div id="receipt-dialog-state" class="state" hidden></div>
				<div id="receipt-dialog-content" hidden>
					<p id="receipt-dialog-summary"></p>
					<h3 class="card__subtitle">표준 필드</h3>
					<dl id="receipt-dialog-fields" class="info-list"></dl>
					<h3 class="card__subtitle">원본 셀(매핑하지 않은 열 포함)</h3>
					<div class="table-wrap table-wrap--auto">
						<table class="table" id="receipt-dialog-cells">
							<caption class="visually-hidden">원본 셀</caption>
							<thead>
								<tr>
									<th scope="col">열</th>
									<th scope="col">매핑 필드</th>
									<th scope="col">표시값</th>
									<th scope="col">유형</th>
									<th scope="col">원래 값·수식</th>
								</tr>
							</thead>
							<tbody></tbody>
						</table>
					</div>
				</div>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-dialog-close data-autofocus>닫기</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/advisory-history-detail.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
