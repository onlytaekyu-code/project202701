<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-04 공지 추출 검토(AdvisoryReviewPageController, DEV-02-01). 작업자 이상.
  - 왼쪽: 적재한 공지(수신 행) 목록. 오른쪽: 원문 / 추출 결과 / 같은 공지 후보 탭.
  - advisory-review.js가 /api/v1/advisory-reviews로 읽고, 후보 추출·다시 추출·일괄 추출을 호출한다.
  - 추출 결과는 자동 후보이며 판정에 쓰지 않는다. 편집·승인은 DEV-02-02.
  - 조건 오류는 입력 영역과 분리한 오류 상자에 모은다. 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-review-page">
			<p class="page-desc">적재한 공지에서 CVE와 영향 제품·버전 후보를 추출하고 원문과 대조합니다. 후보는 담당자 확인과 관리자 승인 전에는 점검에 쓰이지 않습니다.</p>
			<div id="review-alert" class="alert" role="alert" hidden></div>

			<form id="review-filter" class="filter-bar" role="search" aria-label="추출 검토 검색" novalidate>
				<div class="form-field">
					<label class="form-label" for="filter-reportMonth">기준월</label>
					<input id="filter-reportMonth" name="reportMonth" type="month" class="input">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-source">출처</label>
					<input id="filter-source" name="source" type="search" class="input" maxlength="100" autocomplete="off">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-status">추출 상태</label>
					<select id="filter-status" name="status" class="select">
						<option value="">전체</option>
						<option value="NOT_EXTRACTED">미추출</option>
						<option value="DRAFT">초안</option>
						<option value="REVIEW_REQUIRED">검토 요청</option>
						<option value="APPROVED">승인</option>
						<option value="DEFERRED">추가자료 필요</option>
						<option value="SUPERSEDED">효력 종료</option>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-q">제목·CVE</label>
					<input id="filter-q" name="q" type="search" class="input" maxlength="100" autocomplete="off"
						placeholder="제목 일부 또는 CVE-YYYY-NNNN">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-row">행</label>
					<input id="filter-row" name="row" type="text" class="input" inputmode="numeric" maxlength="7" autocomplete="off"
						placeholder="엑셀 행 번호">
				</div>
				<div class="form-actions">
					<button type="submit" class="button button--primary">조회</button>
					<button type="button" id="review-filter-reset" class="button button--secondary">초기화</button>
				</div>
			</form>

			<div id="review-query-error" class="error-summary" role="alert" tabindex="-1" hidden></div>

			<div id="review-batch-bar" class="toolbar" hidden>
				<div class="toolbar__group">
					<span>업로드 <span id="review-batch-label" class="mono"></span>만 보는 중</span>
					<button type="button" id="review-batch-clear" class="button button--secondary button--small">전체 보기</button>
				</div>
				<div class="toolbar__group">
					<button type="button" id="review-batch-extract" class="button button--primary">이 업로드 일괄 추출</button>
				</div>
			</div>

			<div class="review-layout">
				<section class="review-layout__list" aria-label="공지 목록">
					<div class="result-meta">
						<span><span id="review-result-count" role="status"></span> <span id="review-result-asof"></span></span>
						<span>
							<label for="review-page-size">페이지당</label>
							<select id="review-page-size" class="select select--inline">
								<option value="20">20행</option>
								<option value="50">50행</option>
								<option value="100">100행</option>
							</select>
						</span>
					</div>
					<div class="table-wrap">
						<table class="table" id="review-table" aria-describedby="review-result-count">
							<thead>
								<tr>
									<th scope="col">기준월·행</th>
									<th scope="col">제목</th>
									<th scope="col">출처</th>
									<th scope="col">추출 상태</th>
									<th scope="col" class="num">CVE</th>
									<th scope="col" class="num">제품 후보</th>
								</tr>
							</thead>
							<tbody id="review-tbody"></tbody>
						</table>
						<div id="review-state" class="state" hidden></div>
					</div>
					<nav class="pagination" aria-label="공지 목록 페이지">
						<button type="button" id="review-prev" class="button button--secondary button--small">이전</button>
						<span id="review-page-info"></span>
						<button type="button" id="review-next" class="button button--secondary button--small">다음</button>
					</nav>
				</section>

				<section class="review-layout__detail card" aria-labelledby="detail-title">
					<div id="detail-empty" class="state">
						<p class="state__title">왼쪽 목록에서 공지를 고르세요.</p>
					</div>
					<div id="detail-body" hidden>
						<h2 id="detail-title" class="card__title cell-wrap"></h2>
						<p id="detail-meta" class="form-hint review-meta"></p>
						<div id="detail-notices"></div>
						<div id="detail-actions" class="form-actions"></div>

						<div class="tabs" role="tablist" aria-label="공지 상세">
							<button type="button" class="tabs__tab" role="tab" id="tab-source" aria-controls="panel-source" aria-selected="true">원문</button>
							<button type="button" class="tabs__tab" role="tab" id="tab-extract" aria-controls="panel-extract" aria-selected="false" tabindex="-1">추출 결과</button>
							<button type="button" class="tabs__tab" role="tab" id="tab-same" aria-controls="panel-same" aria-selected="false" tabindex="-1">같은 공지 후보 <span id="same-count"></span></button>
						</div>

						<div id="panel-source" class="tabs__panel" role="tabpanel" aria-labelledby="tab-source">
							<dl id="source-fields" class="info-list"></dl>
							<h3 class="card__subtitle">내용</h3>
							<p class="form-hint">줄 번호는 추출 결과의 근거 줄 번호와 같습니다. 근거 줄은 표시됩니다.</p>
							<ol id="source-lines" class="source-lines"></ol>
						</div>

						<div id="panel-extract" class="tabs__panel" role="tabpanel" aria-labelledby="tab-extract" hidden>
							<div id="extract-empty" class="state" hidden></div>
							<div id="extract-body" hidden>
								<dl id="extract-summary" class="info-list"></dl>
								<h3 class="card__subtitle">CVE 후보</h3>
								<p id="cve-list" class="cve-list"></p>
								<h3 class="card__subtitle">영향 제품·버전 후보</h3>
								<div class="table-wrap table-wrap--auto">
									<table class="table" id="candidate-table">
										<thead>
											<tr>
												<th scope="col" class="num">줄</th>
												<th scope="col">CVE</th>
												<th scope="col">제조사·제품(원문)</th>
												<th scope="col">영향 버전(원문)</th>
												<th scope="col">해석 후보</th>
												<th scope="col">해결 버전</th>
											</tr>
										</thead>
										<tbody></tbody>
									</table>
								</div>
								<p id="candidate-empty" class="form-hint" hidden>표·"항목 : 값" 형식의 영향 제품 줄을 찾지 못했습니다. 원문을 보고 직접 입력합니다(DEV-02-02). 후보가 없다는 것은 영향이 없다는 뜻이 아닙니다.</p>
							</div>
						</div>

						<div id="panel-same" class="tabs__panel" role="tabpanel" aria-labelledby="tab-same" hidden>
							<p class="form-hint">출처·제목이 같은 다른 수신 행입니다. 자동으로 묶지 않으며, 같은 공지의 정정·재수신 연결은 이후 단계(DEV-02-03)에서 담당자가 고릅니다.</p>
							<div class="table-wrap table-wrap--auto">
								<table class="table" id="same-table">
									<thead>
										<tr>
											<th scope="col">기준월</th>
											<th scope="col">파일</th>
											<th scope="col" class="num">행</th>
											<th scope="col">추출 상태</th>
										</tr>
									</thead>
									<tbody></tbody>
								</table>
							</div>
							<p id="same-empty" class="form-hint" hidden>같은 출처·제목의 다른 수신 행이 없습니다.</p>
						</div>
					</div>
				</section>
			</div>
		</div>

		<dialog id="rerun-dialog" class="dialog" aria-labelledby="rerun-title">
			<div class="dialog__header">
				<h2 id="rerun-title" class="dialog__title">다시 추출</h2>
			</div>
			<div class="dialog__body">
				<p>이 공지의 자동 추출 후보(CVE·영향 제품)를 현재 추출 규칙으로 다시 만듭니다.</p>
				<p class="form-hint">초안 상태에서만 다시 추출할 수 있습니다. 원문은 바뀌지 않습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">다시 추출</button>
			</div>
		</dialog>

		<dialog id="batch-dialog" class="dialog" aria-labelledby="batch-title">
			<div class="dialog__header">
				<h2 id="batch-title" class="dialog__title">일괄 추출</h2>
			</div>
			<div class="dialog__body">
				<p>이 업로드에서 아직 추출하지 않은 공지(정상·후보 행)를 모두 공지로 등록하고 후보를 추출합니다.</p>
				<p class="form-hint">이미 추출한 공지는 건너뜁니다. 제외 행은 등록하지 않습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">일괄 추출</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/advisory-review.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
