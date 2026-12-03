<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  관리자 요청 목록(AdminRequestPageController, DEV-02, D-056). 관리자만. 관리자 승인은 이 화면에서 한다.
  - 검토 요청 탭: 검토 요청 상태 공지 판 목록과 편집본(읽기 전용), [승인]·[반려]
    (/api/v1/admin/review-requests, /api/v1/advisory-revisions/{id}/draft·approve·reject)
  - 등록 요청 탭: 작업자의 표준 제품 등록 요청 승인(요청 정보로 표준 제품 등록 또는 기존 제품 연결)·반려
    (/api/v1/admin/product-requests, D-057)
  - vuln-requests.js가 서버 값을 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="vuln-requests-page">
			<p class="page-desc">작업자가 올린 공지 검토 요청과 표준 제품 등록 요청을 한곳에서 처리합니다. 승인한 공지는 점검 규칙이 되고, 반려하면 사유와 함께 초안으로 돌아갑니다. 처리 내용은 감사 기록에 남습니다.</p>
			<div id="requests-alert" class="alert" role="alert" hidden></div>

			<div class="tabs" role="tablist" aria-label="요청 목록">
				<button type="button" class="tabs__tab" role="tab" id="rtab-review" aria-controls="rpanel-review" aria-selected="true">검토 요청 <span id="review-pending"></span></button>
				<button type="button" class="tabs__tab" role="tab" id="rtab-product" aria-controls="rpanel-product" aria-selected="false" tabindex="-1">등록 요청 <span id="request-pending"></span></button>
			</div>

			<section id="rpanel-review" class="tabs__panel" role="tabpanel" aria-labelledby="rtab-review">
				<div class="review-layout">
					<section class="review-layout__list" aria-label="검토 요청 목록">
						<p class="form-hint">승인을 기다리는 공지입니다. 먼저 요청한 순서로 보입니다. 행을 고르면 오른쪽에 편집본이 보입니다.</p>
						<div class="table-wrap">
							<table class="table" id="review-request-table">
								<thead>
									<tr>
										<th scope="col">요청</th>
										<th scope="col">기준월</th>
										<th scope="col">제목</th>
										<th scope="col">판</th>
										<th scope="col" class="num">CVE</th>
										<th scope="col" class="num">제품 행</th>
										<th scope="col">등록 요청</th>
									</tr>
								</thead>
								<tbody></tbody>
							</table>
							<div class="state" data-state-for="review-request" hidden></div>
						</div>
						<nav class="pagination" aria-label="검토 요청 페이지" data-pager-for="review-request"></nav>
					</section>

					<section class="review-layout__detail card" aria-labelledby="rr-title">
						<div id="rr-empty" class="state">
							<p class="state__title">왼쪽 목록에서 검토 요청을 고르세요.</p>
						</div>
						<div id="rr-body" hidden>
							<h2 id="rr-title" class="card__title cell-wrap"></h2>
							<dl id="rr-info" class="info-list"></dl>
							<div id="rr-notices"></div>
							<p><a id="rr-open" href="#">추출 검토 화면에서 원문·편집본 보기</a></p>
							<h3 class="card__subtitle">CVE</h3>
							<p id="rr-cves" class="cve-list"></p>
							<h3 class="card__subtitle">영향 제품</h3>
							<div class="table-wrap table-wrap--auto">
								<table class="table" id="rr-products">
									<thead>
										<tr>
											<th scope="col" class="num">행</th>
											<th scope="col">표준 제품</th>
											<th scope="col">원문 제조사·제품</th>
											<th scope="col">적용 CVE</th>
											<th scope="col">영향 조건</th>
											<th scope="col">해결 버전</th>
											<th scope="col">부가 조건·근거</th>
										</tr>
									</thead>
									<tbody></tbody>
								</table>
							</div>
							<p id="rr-products-empty" class="form-hint" hidden>제품 행이 없습니다. 승인하면 규칙 없이 취약점만 등록됩니다(점검에서는 규칙 없음, 확인 필요).</p>
							<div id="rr-conflicts"></div>
							<div id="rr-actions" class="form-actions sticky-actions"></div>
						</div>
					</section>
				</div>
			</section>

			<section id="rpanel-product" class="tabs__panel" role="tabpanel" aria-labelledby="rtab-product" hidden>
				<form id="request-filter" class="filter-bar" role="search" aria-label="등록 요청 검색" novalidate>
					<div class="form-field">
						<label class="form-label" for="request-status">상태</label>
						<select id="request-status" name="status" class="select">
							<option value="PENDING">처리 대기</option>
							<option value="REGISTERED">등록 완료</option>
							<option value="REJECTED">반려</option>
							<option value="">전체</option>
						</select>
					</div>
					<div class="form-actions">
						<button type="submit" class="button button--primary">조회</button>
					</div>
				</form>
				<div class="table-wrap">
					<table class="table" id="request-table">
						<thead>
							<tr>
								<th scope="col">요청</th>
								<th scope="col">원문 제조사·제품</th>
								<th scope="col">등록할 표준 제품</th>
								<th scope="col">공지</th>
								<th scope="col">메모</th>
								<th scope="col">상태</th>
								<th scope="col"><span class="visually-hidden">작업</span></th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div class="state" data-state-for="request" hidden></div>
				</div>
				<nav class="pagination" aria-label="등록 요청 페이지" data-pager-for="request"></nav>
			</section>
		</div>

		<dialog id="approve-dialog" class="dialog" aria-labelledby="approve-title">
			<form method="dialog" id="approve-form" novalidate>
				<div class="dialog__header">
					<h2 id="approve-title" class="dialog__title">승인</h2>
				</div>
				<div class="dialog__body">
					<p id="approve-target"></p>
					<p>편집본을 점검 규칙으로 확정합니다. 승인한 규칙은 바꿀 수 없고, 고칠 때는 취약점 목록에서 정정판을 만듭니다.</p>
					<div id="approve-conflict" hidden>
						<p class="alert alert--warning" id="approve-conflict-text"></p>
						<div class="checkbox-field">
							<input id="approve-confirm" name="confirmConflict" type="checkbox">
							<label for="approve-confirm">상충을 확인했습니다. 두 규칙 모두 유지하고 점검에서는 확인 필요로 처리합니다.</label>
						</div>
					</div>
					<div class="form-field">
						<label class="form-label" for="approve-note">메모 <span id="approve-note-required" class="required-mark" aria-hidden="true" hidden>*</span></label>
						<textarea id="approve-note" name="note" class="textarea" rows="3" maxlength="1000" aria-describedby="approve-note-error"></textarea>
						<p id="approve-note-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-approve="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-approve="ok">승인</button>
				</div>
			</form>
		</dialog>

		<dialog id="resolve-dialog" class="dialog dialog--wide" aria-labelledby="resolve-title">
			<form id="resolve-form" method="dialog" novalidate>
				<div class="dialog__header">
					<h2 id="resolve-title" class="dialog__title">등록 요청 승인</h2>
				</div>
				<div class="dialog__body">
					<p id="resolve-target" class="cell-wrap"></p>
					<p id="resolve-memo" class="cell-wrap form-hint" hidden></p>
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<fieldset class="form-field">
						<legend class="form-label">처리 방법</legend>
						<div class="checkbox-field">
							<input id="resolve-mode-create" name="mode" type="radio" value="CREATE" checked>
							<label for="resolve-mode-create">요청 내용으로 표준 제품 등록</label>
						</div>
						<div class="checkbox-field">
							<input id="resolve-mode-link" name="mode" type="radio" value="LINK">
							<label for="resolve-mode-link">이미 있는 표준 제품에 연결</label>
						</div>
					</fieldset>
					<div id="resolve-create" class="form-grid">
						<div class="form-field">
							<label class="form-label" for="rs-vendorName">제조사 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="rs-vendorName" name="vendorName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="rs-vendorName-error">
							<p id="rs-vendorName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-productName">제품 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="rs-productName" name="productName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="rs-productName-error">
							<p id="rs-productName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-categoryCode">분류 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rs-categoryCode" name="categoryCode" class="select" aria-describedby="rs-categoryCode-error"></select>
							<p id="rs-categoryCode-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-versionScheme">버전 비교 방식 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rs-versionScheme" name="versionScheme" class="select" aria-describedby="rs-versionScheme-error">
								<option value="NUMERIC_DOTTED">숫자 점(예: 2.4.62)</option>
								<option value="VENDOR_DEFINED">제조사 고유 표기(정확히 같을 때만)</option>
								<option value="UNSUPPORTED">비교 불가(확인 필요)</option>
							</select>
							<p id="rs-versionScheme-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-omittedComponent">생략한 자리 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rs-omittedComponent" name="omittedComponent" class="select" aria-describedby="rs-omittedComponent-error">
								<option value="ZERO_FILL">0으로 채움(2.4 = 2.4.0)</option>
								<option value="AS_WRITTEN">쓴 그대로(2.4는 2.4 계열)</option>
							</select>
							<p id="rs-omittedComponent-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-cpe">CPE</label>
							<input id="rs-cpe" name="cpe" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="cpe:2.3:a:..." aria-describedby="rs-cpe-error">
							<p id="rs-cpe-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rs-purl">PURL</label>
							<input id="rs-purl" name="purl" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="pkg:type/namespace/name" aria-describedby="rs-purl-error">
							<p id="rs-purl-error" class="form-error" hidden></p>
						</div>
					</div>
					<div id="resolve-link" class="picker" hidden>
						<p class="picker__current" id="resolve-product-current">연결할 표준 제품을 고르세요.</p>
						<div class="picker__search">
							<label class="visually-hidden" for="resolve-product-search">표준 제품 검색</label>
							<input id="resolve-product-search" type="search" class="input" maxlength="100" autocomplete="off" placeholder="표준 제품 이름 검색">
							<button type="button" id="resolve-product-find" class="button button--secondary button--small">검색</button>
						</div>
						<ul class="picker__results" id="resolve-product-results" hidden></ul>
						<input type="hidden" name="productId" id="resolve-productId">
					</div>
					<div class="checkbox-field">
						<input id="resolve-addAlias" name="addAlias" type="checkbox" checked>
						<label for="resolve-addAlias">원문 이름이 표준 제품명과 다르면 별칭으로 함께 등록</label>
					</div>
					<div class="form-field">
						<label class="form-label" for="resolve-note">메모</label>
						<textarea id="resolve-note" name="note" class="textarea" rows="2" maxlength="1000" aria-describedby="resolve-note-error"></textarea>
						<p id="resolve-note-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-resolve="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-resolve="ok">승인</button>
				</div>
			</form>
		</dialog>

		<dialog id="text-dialog" class="dialog" aria-labelledby="text-dialog-title">
			<form id="text-form" method="dialog" novalidate>
				<div class="dialog__header">
					<h2 id="text-dialog-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<p id="text-dialog-desc"></p>
					<div class="form-field">
						<label class="form-label" for="text-dialog-input" id="text-dialog-label"></label>
						<textarea id="text-dialog-input" class="textarea" rows="2" maxlength="1000" aria-describedby="text-dialog-error"></textarea>
						<p id="text-dialog-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-text="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-text="ok" id="text-dialog-ok"></button>
				</div>
			</form>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/vuln-requests.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
