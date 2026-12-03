<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-17 취약점 설정(일부, VulnSettingsPageController, DEV-02-04, D-052-7·8·9). 관리자만.
  - 탭: 표준 제품 / 제품 별칭 / 등록 요청 / 헤더 매핑 / 추출 규칙 버전(읽기 전용). 공통코드는 DEV-03.
  - vuln-settings.js가 /api/v1/admin/products·product-aliases·product-requests·import-mappings, /api/v1/admin/extraction-rules-versions를 쓴다.
  - 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="vuln-settings-page">
			<p class="page-desc">점검 규칙이 쓰는 표준 제품과 별칭, 작업자의 제품 등록 요청, 공지 업로드 양식(헤더 매핑)을 관리합니다. 바꾼 내용은 이력과 감사 기록에 남고, 과거 점검 결과는 바뀌지 않습니다.</p>
			<div id="settings-alert" class="alert" role="alert" hidden></div>

			<div class="tabs" role="tablist" aria-label="취약점 설정">
				<button type="button" class="tabs__tab" role="tab" id="stab-products" aria-controls="spanel-products" aria-selected="true">표준 제품</button>
				<button type="button" class="tabs__tab" role="tab" id="stab-aliases" aria-controls="spanel-aliases" aria-selected="false" tabindex="-1">제품 별칭</button>
				<button type="button" class="tabs__tab" role="tab" id="stab-requests" aria-controls="spanel-requests" aria-selected="false" tabindex="-1">등록 요청 <span id="request-pending"></span></button>
				<button type="button" class="tabs__tab" role="tab" id="stab-mappings" aria-controls="spanel-mappings" aria-selected="false" tabindex="-1">헤더 매핑</button>
				<button type="button" class="tabs__tab" role="tab" id="stab-rules" aria-controls="spanel-rules" aria-selected="false" tabindex="-1">추출 규칙 버전</button>
			</div>

			<section id="spanel-products" class="tabs__panel" role="tabpanel" aria-labelledby="stab-products">
				<form id="product-filter" class="filter-bar" role="search" aria-label="표준 제품 검색" novalidate>
					<div class="form-field">
						<label class="form-label" for="product-q">이름·별칭</label>
						<input id="product-q" name="q" type="search" class="input" maxlength="100" autocomplete="off">
					</div>
					<div class="form-field">
						<label class="form-label" for="product-category">분류</label>
						<select id="product-category" name="categoryCode" class="select"><option value="">전체</option></select>
					</div>
					<div class="form-field">
						<label class="form-label" for="product-status">상태</label>
						<select id="product-status" name="status" class="select">
							<option value="">전체</option>
							<option value="ACTIVE">사용</option>
							<option value="INACTIVE">사용 중지</option>
						</select>
					</div>
					<div class="form-actions">
						<button type="submit" class="button button--primary">조회</button>
						<button type="button" id="product-new" class="button button--secondary">새 표준 제품</button>
					</div>
				</form>
				<div class="table-wrap">
					<table class="table" id="product-table">
						<thead>
							<tr>
								<th scope="col">제조사</th>
								<th scope="col">제품</th>
								<th scope="col">분류</th>
								<th scope="col">버전 규칙</th>
								<th scope="col">상태</th>
								<th scope="col" class="num">별칭</th>
								<th scope="col" class="num">승인 규칙</th>
								<th scope="col">변경</th>
								<th scope="col"><span class="visually-hidden">작업</span></th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div class="state" data-state-for="product" hidden></div>
				</div>
				<nav class="pagination" aria-label="표준 제품 페이지" data-pager-for="product"></nav>
			</section>

			<section id="spanel-aliases" class="tabs__panel" role="tabpanel" aria-labelledby="stab-aliases" hidden>
				<form id="alias-form" class="card form" novalidate>
					<h2 class="card__title">별칭 등록</h2>
					<p class="form-hint">원문에 쓰인 다른 이름을 표준 제품에 연결합니다. 같은 이름이 다른 표준 제품에도 있으면 확인을 받고, 편집 화면에서는 자동으로 고르지 않습니다.</p>
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<div class="form-grid">
						<div class="form-field form-field--wide">
							<span class="form-label" id="alias-product-label">표준 제품 <span class="required-mark" aria-hidden="true">*</span></span>
							<div class="picker" aria-labelledby="alias-product-label">
								<p class="picker__current" id="alias-product-current">고르지 않음</p>
								<div class="picker__search">
									<label class="visually-hidden" for="alias-product-search">표준 제품 검색</label>
									<input id="alias-product-search" type="search" class="input" maxlength="100" autocomplete="off" placeholder="표준 제품 이름 검색">
									<button type="button" id="alias-product-find" class="button button--secondary button--small">검색</button>
								</div>
								<ul class="picker__results" id="alias-product-results" hidden></ul>
							</div>
							<input type="hidden" name="productId" id="alias-productId">
						</div>
						<div class="form-field">
							<label class="form-label" for="alias-vendor">제조사 별칭</label>
							<input id="alias-vendor" name="vendorAlias" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="alias-vendor-error">
							<p id="alias-vendor-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="alias-product">제품 별칭 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="alias-product" name="productAlias" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="alias-product-error">
							<p id="alias-product-error" class="form-error" hidden></p>
						</div>
					</div>
					<div class="form-actions">
						<button type="submit" class="button button--primary">별칭 등록</button>
					</div>
				</form>
				<form id="alias-filter" class="filter-bar" role="search" aria-label="별칭 검색" novalidate>
					<div class="form-field">
						<label class="form-label" for="alias-q">별칭</label>
						<input id="alias-q" name="q" type="search" class="input" maxlength="100" autocomplete="off">
					</div>
					<div class="form-field">
						<label class="form-label" for="alias-status">상태</label>
						<select id="alias-status" name="status" class="select">
							<option value="">전체</option>
							<option value="ACTIVE">사용</option>
							<option value="INACTIVE">사용 중지</option>
						</select>
					</div>
					<div class="form-actions">
						<button type="submit" class="button button--primary">조회</button>
					</div>
				</form>
				<div class="table-wrap">
					<table class="table" id="alias-table">
						<thead>
							<tr>
								<th scope="col">표준 제품</th>
								<th scope="col">제조사 별칭</th>
								<th scope="col">제품 별칭</th>
								<th scope="col">상태</th>
								<th scope="col">겹침</th>
								<th scope="col">변경</th>
								<th scope="col"><span class="visually-hidden">작업</span></th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div class="state" data-state-for="alias" hidden></div>
				</div>
				<nav class="pagination" aria-label="별칭 페이지" data-pager-for="alias"></nav>
			</section>

			<section id="spanel-requests" class="tabs__panel" role="tabpanel" aria-labelledby="stab-requests" hidden>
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

			<section id="spanel-mappings" class="tabs__panel" role="tabpanel" aria-labelledby="stab-mappings" hidden>
				<p class="form-hint">공지 업로드에서 저장한 양식입니다. 매핑 내용은 업로드 매핑 화면에서 바꾸고, 저장하면 새 버전이 생깁니다. 여기서는 이름 붙이기, 사용 중지, 이전 버전 다시 사용만 합니다.</p>
				<div class="table-wrap">
					<table class="table" id="mapping-table">
						<thead>
							<tr>
								<th scope="col">양식 이름</th>
								<th scope="col">헤더(앞부분)</th>
								<th scope="col">사용 중 버전</th>
								<th scope="col" class="num">업로드</th>
								<th scope="col">변경</th>
								<th scope="col"><span class="visually-hidden">작업</span></th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div class="state" data-state-for="mapping" hidden></div>
				</div>
				<nav class="pagination" aria-label="헤더 매핑 페이지" data-pager-for="mapping"></nav>
				<div id="mapping-versions" class="card" hidden>
					<h2 class="card__title" id="mapping-versions-title">버전</h2>
					<p class="form-hint mono" id="mapping-versions-fingerprint"></p>
					<div class="table-wrap table-wrap--auto">
						<table class="table" id="mapping-version-table">
							<thead>
								<tr>
									<th scope="col" class="num">버전</th>
									<th scope="col">이름</th>
									<th scope="col">상태</th>
									<th scope="col">매핑</th>
									<th scope="col" class="num">업로드</th>
									<th scope="col">만든·바꾼 사람</th>
									<th scope="col"><span class="visually-hidden">작업</span></th>
								</tr>
							</thead>
							<tbody></tbody>
						</table>
					</div>
				</div>
			</section>

			<section id="spanel-rules" class="tabs__panel" role="tabpanel" aria-labelledby="stab-rules" hidden>
				<p class="form-hint">자동 추출 규칙은 코드에 들어 있으며 이 화면에서 바꾸지 않습니다. 버전별로 추출한 공지 판 수를 보여 줍니다. 규칙이 바뀌면 초안 공지는 추출 검토 화면에서 다시 추출할 수 있습니다.</p>
				<div class="table-wrap table-wrap--auto">
					<table class="table" id="rules-table">
						<thead>
							<tr>
								<th scope="col">규칙 버전</th>
								<th scope="col" class="num">추출한 판</th>
								<th scope="col">처음 추출</th>
								<th scope="col">마지막 추출</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
				</div>
			</section>
		</div>

		<dialog id="product-dialog" class="dialog dialog--wide" aria-labelledby="product-dialog-title">
			<form id="product-form" method="dialog" novalidate>
				<div class="dialog__header">
					<h2 id="product-dialog-title" class="dialog__title">표준 제품</h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<div class="form-grid">
						<div class="form-field">
							<label class="form-label" for="pf-vendorName">제조사 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="pf-vendorName" name="vendorName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="pf-vendorName-error">
							<p id="pf-vendorName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-productName">제품 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="pf-productName" name="productName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="pf-productName-error">
							<p id="pf-productName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-categoryCode">분류 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="pf-categoryCode" name="categoryCode" class="select" aria-describedby="pf-categoryCode-error"></select>
							<p id="pf-categoryCode-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-versionScheme">버전 비교 방식 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="pf-versionScheme" name="versionScheme" class="select" aria-describedby="pf-versionScheme-error">
								<option value="NUMERIC_DOTTED">숫자 점(예: 2.4.62)</option>
								<option value="VENDOR_DEFINED">제조사 고유 표기(정확히 같을 때만)</option>
								<option value="UNSUPPORTED">비교 불가(확인 필요)</option>
							</select>
							<p id="pf-versionScheme-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-omittedComponent">생략한 자리</label>
							<select id="pf-omittedComponent" name="omittedComponent" class="select" aria-describedby="pf-omittedComponent-error">
								<option value="ZERO_FILL">0으로 채움(2.4 = 2.4.0)</option>
								<option value="AS_WRITTEN">쓴 그대로(2.4는 2.4 계열)</option>
							</select>
							<p id="pf-omittedComponent-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-cpe">CPE</label>
							<input id="pf-cpe" name="cpe" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="cpe:2.3:a:..." aria-describedby="pf-cpe-error">
							<p id="pf-cpe-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="pf-purl">PURL</label>
							<input id="pf-purl" name="purl" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="pkg:type/namespace/name" aria-describedby="pf-purl-error">
							<p id="pf-purl-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide" id="pf-reason-field" hidden>
							<p class="alert alert--warning" id="pf-impact"></p>
							<label class="form-label" for="pf-reason">버전 규칙 변경 사유 <span class="required-mark" aria-hidden="true">*</span></label>
							<textarea id="pf-reason" name="reason" class="textarea" rows="2" maxlength="1000" aria-describedby="pf-reason-error"></textarea>
							<p id="pf-reason-error" class="form-error" hidden></p>
						</div>
					</div>
					<div id="pf-history" hidden>
						<h3 class="card__subtitle">변경 이력(최근 50건)</h3>
						<div class="table-wrap table-wrap--auto">
							<table class="table">
								<thead>
									<tr>
										<th scope="col">시각</th>
										<th scope="col">변경</th>
										<th scope="col">사유</th>
										<th scope="col">영향 규칙</th>
									</tr>
								</thead>
								<tbody id="pf-history-body"></tbody>
							</table>
						</div>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-product-form="cancel">닫기</button>
					<button type="button" class="button button--primary" data-product-form="save">저장</button>
				</div>
			</form>
		</dialog>

		<dialog id="resolve-dialog" class="dialog" aria-labelledby="resolve-title">
			<form id="resolve-form" method="dialog" novalidate>
				<div class="dialog__header">
					<h2 id="resolve-title" class="dialog__title">등록 완료 처리</h2>
				</div>
				<div class="dialog__body">
					<p id="resolve-target"></p>
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<div class="picker">
						<p class="picker__current" id="resolve-product-current">표준 제품을 고르세요. 없으면 표준 제품 탭에서 먼저 등록합니다.</p>
						<div class="picker__search">
							<label class="visually-hidden" for="resolve-product-search">표준 제품 검색</label>
							<input id="resolve-product-search" type="search" class="input" maxlength="100" autocomplete="off" placeholder="표준 제품 이름 검색">
							<button type="button" id="resolve-product-find" class="button button--secondary button--small">검색</button>
						</div>
						<ul class="picker__results" id="resolve-product-results" hidden></ul>
					</div>
					<input type="hidden" name="productId" id="resolve-productId">
					<div class="checkbox-field">
						<input id="resolve-addAlias" name="addAlias" type="checkbox" checked>
						<label for="resolve-addAlias">요청한 원문 이름을 별칭으로 함께 등록</label>
					</div>
					<div class="form-field">
						<label class="form-label" for="resolve-note">메모</label>
						<textarea id="resolve-note" name="note" class="textarea" rows="2" maxlength="1000"></textarea>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-resolve="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-resolve="ok">등록 완료</button>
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

		<dialog id="alias-conflict-dialog" class="dialog" aria-labelledby="alias-conflict-title">
			<div class="dialog__header">
				<h2 id="alias-conflict-title" class="dialog__title">다른 표준 제품과 겹치는 이름</h2>
			</div>
			<div class="dialog__body">
				<p>같은 이름이 다른 표준 제품에도 있습니다. 등록하면 편집 화면에서 이 이름은 자동으로 고르지 않고 확인 필요로 표시합니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">그래도 등록</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/vuln-settings.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
