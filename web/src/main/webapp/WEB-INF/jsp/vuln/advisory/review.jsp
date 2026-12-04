<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-04 공지 추출 검토(AdvisoryReviewPageController, DEV-02-01·02·03). 작업자 이상.
  - 왼쪽: 적재한 공지(수신 행) 목록. 오른쪽: 원문 / 추출 결과 / 편집 / 비교 / 같은 공지 후보 탭.
  - advisory-review.js가 /api/v1/advisory-reviews로 읽고, 후보 추출·다시 추출·일괄 추출을 호출한다.
  - advisory-draft.js가 편집 탭(편집본·검토 요청·추가자료 필요. 승인·반려는 요청 목록, D-061)과 비교 탭, 재수신 연결을 맡는다(D-052).
  - 추출 결과는 자동 후보이며 판정에 쓰지 않는다. 승인한 편집본만 점검 규칙이 된다.
  - data-can-approve는 관리자에게 요청 목록 링크를 보일지 정하는 표시용이며 실제 권한은 API가 검사한다.
  - 조건 오류는 입력 영역과 분리한 오류 상자에 모은다. 서버 값은 스크립트가 textContent로만 넣는다.
  - 판정(D-067, D-068): 목록의 판정 칩(입력 필요·확인·저장 가능)과 편집 탭의 "확인할 것" 목록은 서버가 계산한다.
    입력 필요·확인하지 않은 확인 필요가 남으면 검토 완료 저장이 막힌다(서버도 다시 검사). 일괄 처리는 건별 결과를 보인다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-review-page" data-can-approve="${canApprove ? 'true' : 'false'}">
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
						<option value="LINKED">재수신</option>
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

			<div id="review-bulk-bar" class="toolbar bulk-bar" aria-label="선택한 공지 일괄 처리">
				<div class="toolbar__group">
					<span id="review-bulk-count" role="status">선택 0건</span>
					<button type="button" id="review-select-ready" class="button button--secondary button--small">저장 가능 건 모두 선택</button>
					<label class="checkbox-field"><input type="checkbox" id="review-only-issues"> 문제 있는 건만 보기(이 페이지)</label>
				</div>
				<div class="toolbar__group bulk-bar__actions">
					<label class="visually-hidden" for="review-bulk-note">공통 검토 의견 또는 보류 사유</label>
					<input id="review-bulk-note" type="text" class="input" maxlength="1000" autocomplete="off"
						placeholder="공통 검토 의견·보류 사유 (필수)">
					<button type="button" id="review-bulk-submit" class="button button--primary" disabled>선택 건 검토 완료 저장</button>
					<button type="button" id="review-bulk-defer" class="button button--secondary" disabled>선택 건 보류</button>
				</div>
			</div>
			<p id="review-page-verdicts" class="bulk-bar__summary"></p>
			<div id="review-bulk-result" class="alert" role="status" tabindex="-1" hidden></div>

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
									<th scope="col" class="col-check"><span class="visually-hidden">선택</span></th>
									<th scope="col">판정</th>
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

						<div class="tabs tabs--sticky" role="tablist" aria-label="공지 상세">
							<button type="button" class="tabs__tab" role="tab" id="tab-source" aria-controls="panel-source" aria-selected="true">원문</button>
							<button type="button" class="tabs__tab" role="tab" id="tab-extract" aria-controls="panel-extract" aria-selected="false" tabindex="-1">추출 결과</button>
							<button type="button" class="tabs__tab" role="tab" id="tab-edit" aria-controls="panel-edit" aria-selected="false" tabindex="-1">편집</button>
							<button type="button" class="tabs__tab" role="tab" id="tab-compare" aria-controls="panel-compare" aria-selected="false" tabindex="-1">비교</button>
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
								<p id="candidate-empty" class="form-hint" hidden>표·"항목 : 값" 형식의 영향 제품 줄을 찾지 못했습니다. 원문을 보고 편집 탭에서 직접 입력합니다. 후보가 없다는 것은 영향이 없다는 뜻이 아닙니다.</p>
							</div>
						</div>

						<div id="panel-edit" class="tabs__panel" role="tabpanel" aria-labelledby="tab-edit" hidden>
							<div id="draft-state" class="state" hidden></div>
							<div id="draft-body" hidden>
								<dl id="draft-status" class="info-list"></dl>
								<div id="draft-notices"></div>
								<section id="draft-flags" class="flag-panel" aria-labelledby="draft-flags-title" hidden>
									<h3 id="draft-flags-title" class="flag-panel__title"></h3>
									<ul class="flag-list"></ul>
									<p id="draft-flags-stale" class="form-hint" hidden>고친 내용은 [작업 내용 보관] 또는 [검토 완료 저장]을 누르면 다시 판정합니다.</p>
								</section>
								<div id="draft-errors" class="error-summary" role="alert" tabindex="-1" hidden></div>
								<form id="draft-form" class="form" novalidate>
									<div class="form-grid">
										<div class="form-field">
											<label class="form-label" for="draft-sourceInput">출처 입력</label>
											<input id="draft-sourceInput" name="sourceInput" type="text" class="input" maxlength="200" autocomplete="off" data-path="sourceInput">
											<p class="form-hint" id="draft-source-hint">원문에 출처가 없을 때 승인 전에 입력합니다.</p>
										</div>
										<div class="form-field form-field--wide">
											<label class="form-label" for="draft-reviewNote">근거·검토 의견 <span class="required-mark" aria-hidden="true">*</span></label>
											<textarea id="draft-reviewNote" name="reviewNote" class="textarea" rows="3" maxlength="2000" data-path="reviewNote"></textarea>
											<p class="form-hint">검토 완료 저장·승인 때 필수입니다. 원문 근거와 판단 이유를 적습니다.</p>
										</div>
									</div>
									<h3 class="card__subtitle">CVE</h3>
									<p class="form-hint">자동 추출한 CVE는 사유를 적고 제외할 수 있습니다. 직접 추가하는 CVE도 사유가 필요합니다. CVE가 하나도 없으면 승인 때 내부 ID(P27-연도-순번)를 부여합니다.</p>
									<div class="table-wrap table-wrap--auto">
										<table class="table draft-table" id="draft-cve-table">
											<thead>
												<tr>
													<th scope="col">CVE</th>
													<th scope="col">출처</th>
													<th scope="col">제외</th>
													<th scope="col">사유</th>
													<th scope="col"><span class="visually-hidden">삭제</span></th>
												</tr>
											</thead>
											<tbody></tbody>
										</table>
									</div>
									<div class="form-actions draft-edit-only">
										<button type="button" class="button button--secondary button--small" data-draft="add-cve">CVE 추가</button>
									</div>
									<h3 class="card__subtitle">영향 제품</h3>
									<p class="form-hint">행마다 표준 제품을 연결하고, 영향 버전 조건(여럿이면 OR) 또는 설정 확인 필요(원문에 버전이 없을 때도)를 지정합니다. CVE가 있는 공지는 제품 행 없이 저장할 수 없습니다. 계열 추정·확인 필요 표시는 확인해야 승인할 수 있습니다. 해결 버전은 원문 근거가 있을 때만 적습니다.</p>
									<div id="draft-products"></div>
									<div class="form-actions draft-edit-only">
										<button type="button" class="button button--secondary button--small" data-draft="add-product">제품 행 추가</button>
									</div>
								</form>
								<div id="draft-conflicts"></div>
								<div id="draft-linked"></div>
							</div>
							<p id="draft-save-hint" class="save-hint" role="status" hidden></p>
							<div id="draft-actions" class="form-actions sticky-actions"></div>
						</div>

						<div id="panel-compare" class="tabs__panel" role="tabpanel" aria-labelledby="tab-compare" hidden>
							<div id="compare-state" class="state" hidden></div>
							<div id="compare-body" hidden>
								<h3 class="card__subtitle">자동 후보와 편집본</h3>
								<p class="form-hint">편집본의 제품 행을 복사해 온 자동 후보 줄과 나란히 봅니다. 바뀐 칸은 표시됩니다.</p>
								<div class="table-wrap table-wrap--auto">
									<table class="table" id="compare-candidate-table">
										<thead>
											<tr>
												<th scope="col" class="num">행</th>
												<th scope="col">제조사·제품</th>
												<th scope="col">자동 후보 조건</th>
												<th scope="col">편집본 조건</th>
												<th scope="col">해결 버전(후보 / 편집본)</th>
											</tr>
										</thead>
										<tbody></tbody>
									</table>
								</div>
								<div id="compare-previous" hidden>
									<h3 class="card__subtitle">이전 승인판과 이 정정판</h3>
									<div class="table-wrap table-wrap--auto">
										<table class="table" id="compare-previous-table">
											<thead>
												<tr>
													<th scope="col">구분</th>
													<th scope="col">제조사·제품</th>
													<th scope="col">이전 승인판</th>
													<th scope="col">이 판</th>
												</tr>
											</thead>
											<tbody></tbody>
										</table>
									</div>
								</div>
							</div>
						</div>

						<div id="panel-same" class="tabs__panel" role="tabpanel" aria-labelledby="tab-same" hidden>
							<p class="form-hint">출처·제목이 같은 다른 수신 행입니다. 자동으로 묶지 않습니다. 이 행이 같은 공지를 다시 받은 것이면 [재수신으로 연결]을 누릅니다. 연결한 행은 따로 편집·승인하지 않습니다. 내용이 바뀐 정정 공지는 취약점 목록에서 [수정 후보 생성]으로 처리합니다.</p>
							<div class="table-wrap table-wrap--auto">
								<table class="table" id="same-table">
									<thead>
										<tr>
											<th scope="col">기준월</th>
											<th scope="col">파일</th>
											<th scope="col" class="num">행</th>
											<th scope="col">추출 상태</th>
											<th scope="col"><span class="visually-hidden">연결</span></th>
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
				<p class="form-hint">초안 상태에서만 다시 추출할 수 있습니다. 원문은 바뀌지 않습니다. 편집본을 고치지 않았으면 새 후보로 편집본을 다시 만들고, 고쳤으면 편집본은 그대로 두고 "자동 후보가 바뀜"을 표시합니다.</p>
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
				<p>이 업로드에서 아직 추출하지 않은 공지(정상·후보 행)를 모두 공지로 등록하고 후보를 추출합니다. 편집본도 함께 만들고, 이름이 하나로만 맞는 표준 제품은 미리 연결합니다.</p>
				<p class="form-hint">이미 추출한 공지는 건너뛰고, 편집본이 없는 초안은 편집본만 만듭니다. 이전 추출 규칙으로 만든 초안 중 편집하지 않은 것은 새 규칙으로 다시 추출해 편집본을 새로 만듭니다. 편집한 편집본은 바꾸지 않습니다. 제외 행은 등록하지 않습니다. 행이 많으면 끝날 때까지 나눠서 처리합니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">일괄 추출</button>
			</div>
		</dialog>
		<dialog id="reason-dialog" class="dialog" aria-labelledby="reason-title">
			<form method="dialog" id="reason-form" novalidate>
				<div class="dialog__header">
					<h2 id="reason-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<p id="reason-desc"></p>
					<div class="form-field">
						<label class="form-label" for="reason-input">사유 <span class="required-mark" aria-hidden="true">*</span></label>
						<textarea id="reason-input" name="reason" class="textarea" rows="3" maxlength="1000" aria-describedby="reason-input-error"></textarea>
						<p id="reason-input-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-reason="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-reason="ok" id="reason-ok"></button>
				</div>
			</form>
		</dialog>

		<dialog id="request-dialog" class="dialog dialog--wide" aria-labelledby="request-title">
			<form method="dialog" id="request-form" novalidate>
				<div class="dialog__header">
					<h2 id="request-title" class="dialog__title">표준 제품 등록 요청</h2>
				</div>
				<div class="dialog__body">
					<p class="form-hint">찾는 표준 제품이 없을 때 등록할 표준 제품 정보를 적어 관리자에게 요청합니다. 관리자가 승인하면 표준 제품이 바로 등록되고, 그 뒤 표준 제품 검색으로 이 행에 연결합니다.</p>
					<p id="request-raw" class="cell-wrap"></p>
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<div class="form-grid">
						<div class="form-field">
							<label class="form-label" for="rq-vendorName">제조사 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="rq-vendorName" name="vendorName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="rq-vendorName-error">
							<p id="rq-vendorName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-productName">제품 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="rq-productName" name="productName" type="text" class="input" maxlength="200" autocomplete="off" aria-describedby="rq-productName-error">
							<p id="rq-productName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-categoryCode">분류 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rq-categoryCode" name="categoryCode" class="select" aria-describedby="rq-categoryCode-error"></select>
							<p id="rq-categoryCode-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-versionScheme">버전 비교 방식 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rq-versionScheme" name="versionScheme" class="select" aria-describedby="rq-versionScheme-error">
								<option value="NUMERIC_DOTTED">숫자 점(예: 2.4.62)</option>
								<option value="VENDOR_DEFINED">제조사 고유 표기(정확히 같을 때만)</option>
								<option value="UNSUPPORTED">비교 불가(확인 필요)</option>
							</select>
							<p id="rq-versionScheme-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-omittedComponent">생략한 자리 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="rq-omittedComponent" name="omittedComponent" class="select" aria-describedby="rq-omittedComponent-error">
								<option value="ZERO_FILL">0으로 채움(2.4 = 2.4.0)</option>
								<option value="AS_WRITTEN">쓴 그대로(2.4는 2.4 계열)</option>
							</select>
							<p id="rq-omittedComponent-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-cpe">CPE</label>
							<input id="rq-cpe" name="cpe" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="cpe:2.3:a:..." aria-describedby="rq-cpe-error">
							<p id="rq-cpe-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="rq-purl">PURL</label>
							<input id="rq-purl" name="purl" type="text" class="input mono" maxlength="500" autocomplete="off" placeholder="pkg:type/namespace/name" aria-describedby="rq-purl-error">
							<p id="rq-purl-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide">
							<label class="form-label" for="rq-note">메모(관리자에게)</label>
							<textarea id="rq-note" name="note" class="textarea" rows="2" maxlength="1000" aria-describedby="rq-note-error"></textarea>
							<p id="rq-note-error" class="form-error" hidden></p>
						</div>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-request="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-request="ok">요청</button>
				</div>
			</form>
		</dialog>

		<dialog id="link-dialog" class="dialog" aria-labelledby="link-title">
			<div class="dialog__header">
				<h2 id="link-title" class="dialog__title">재수신으로 연결</h2>
			</div>
			<div class="dialog__body">
				<p>지금 보는 수신 행을 고른 공지의 재수신으로 연결합니다. 새 판을 만들지 않고, 이 행은 따로 편집·승인하지 않습니다.</p>
				<p class="form-hint">초안·추가자료 필요 상태에서만 연결할 수 있고, 편집 탭에서 연결을 해제할 수 있습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">연결</button>
			</div>
		</dialog>
		<dialog id="unsaved-dialog" class="dialog" aria-labelledby="unsaved-title">
			<div class="dialog__header">
				<h2 id="unsaved-title" class="dialog__title">저장하지 않은 편집</h2>
			</div>
			<div class="dialog__body">
				<p>편집 탭에 저장하지 않은 변경이 있습니다. 다른 공지로 옮기면 변경이 사라집니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>머무르기</button>
				<button type="button" class="button button--danger" data-confirm="ok">변경 버리고 옮기기</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/advisory-review.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
