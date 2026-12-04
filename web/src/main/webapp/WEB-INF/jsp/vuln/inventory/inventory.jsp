<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-08 자산·운영 제품 관리 및 수동 입력(InventoryPageController, DEV-03-02, D-063). 조회자·감사자.
  - 검색: 회사 / 팀 / 시스템 / 자산 / 제품 / 유형 / 상태 / 확인 필요. 목록은 GET /api/v1/inventory/assets(허용 필드 정렬).
  - 자산을 고르면 설치 제품 목록과 자산 이력을 보인다(GET /api/v1/inventory/assets/{id}).
  - 설치 제품 등록·수정은 공통 입력 POST /api/v1/inventory/manual. 상태 변경 PATCH /software/{id}/status, 논리 자산 제품 이동 POST /software/{id}/move.
  - [엑셀 등록]·[JSON 등록]은 DEV-04·DEV-07에서 추가한다(D-063 AI 진행 7). 버튼 표시는 편의이며 권한은 API가 검사한다.
  - 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="inventory-page" data-can-operate="${canOperate ? 'true' : 'false'}" data-can-admin="${canAdmin ? 'true' : 'false'}">
			<p class="page-desc">시스템별 자산(서버·장비)과 설치 제품을 관리합니다. 모르는 버전은 0이나 최신으로 적지 말고 미확인으로 둡니다. 표준 제품에 연결되지 않은 제품은 미매핑으로 표시하며 점검에서는 확인 필요로 판별합니다.</p>

			<form id="asset-filter" class="filter-bar" role="search" aria-label="자산 검색" novalidate>
				<div class="form-field">
					<label class="form-label" for="filter-companyId">회사</label>
					<select id="filter-companyId" name="companyId" class="select"><option value="">전체</option></select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-teamId">팀</label>
					<select id="filter-teamId" name="teamId" class="select"><option value="">전체</option></select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-systemId">시스템</label>
					<select id="filter-systemId" name="systemId" class="select"><option value="">전체</option></select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-q">자산</label>
					<input id="filter-q" name="q" type="search" class="input" maxlength="100" autocomplete="off" placeholder="자산 코드·호스트명·IP">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-product">제품</label>
					<input id="filter-product" name="product" type="search" class="input" maxlength="100" autocomplete="off" placeholder="제조사·제품명">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-assetType">유형</label>
					<select id="filter-assetType" name="assetType" class="select"><option value="">전체</option></select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-status">상태</label>
					<select id="filter-status" name="status" class="select">
						<option value="">전체</option>
						<option value="ACTIVE">사용</option>
						<option value="RETIRED">폐기</option>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-attention">확인 상태</label>
					<select id="filter-attention" name="attention" class="select">
						<option value="">전체</option>
						<option value="UNMAPPED">표준 제품 미연결</option>
						<option value="VERSION_UNKNOWN">버전 미확인</option>
						<option value="VERIFIED_UNKNOWN">확인일 미상</option>
					</select>
				</div>
				<div class="form-actions">
					<button type="submit" class="button button--primary">조회</button>
					<button type="button" id="filter-reset" class="button button--secondary">초기화</button>
					<c:if test="${canOperate}">
						<button type="button" id="add-asset" class="button button--secondary">자산 등록</button>
					</c:if>
				</div>
			</form>
			<div id="asset-query-error" class="error-summary" role="alert" tabindex="-1" hidden></div>

			<section aria-label="자산 목록">
				<div class="result-meta">
					<span id="asset-count" role="status"></span>
					<span>
						<label for="asset-page-size">페이지당</label>
						<select id="asset-page-size" class="select select--inline">
							<option value="20">20행</option>
							<option value="50">50행</option>
							<option value="100">100행</option>
						</select>
					</span>
				</div>
				<div class="table-wrap">
					<table class="table" id="asset-table" aria-describedby="asset-count">
						<thead>
							<tr>
								<th scope="col" data-sort="assetCode"><button type="button" class="sort-button">자산 코드</button></th>
								<th scope="col" data-sort="hostname"><button type="button" class="sort-button">호스트명·식별명</button></th>
								<th scope="col">시스템</th>
								<th scope="col" data-sort="assetType"><button type="button" class="sort-button">유형</button></th>
								<th scope="col">OS</th>
								<th scope="col" data-sort="softwareCount" class="num"><button type="button" class="sort-button">제품 수</button></th>
								<th scope="col" data-sort="lastVerifiedOn"><button type="button" class="sort-button">확인일</button></th>
								<th scope="col" class="num">확인 필요</th>
								<th scope="col">상태</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
					<div id="asset-state" class="state" hidden></div>
				</div>
				<nav class="pagination" aria-label="자산 목록 페이지">
					<button type="button" id="asset-prev" class="button button--secondary button--small">이전</button>
					<span id="asset-page-info"></span>
					<button type="button" id="asset-next" class="button button--secondary button--small">다음</button>
				</nav>
			</section>

			<section id="asset-detail" class="card" aria-labelledby="asset-title" hidden>
				<div class="toolbar">
					<h2 id="asset-title" class="card__title"></h2>
					<span id="asset-actions" class="toolbar__group"></span>
				</div>
				<dl id="asset-info" class="info-list"></dl>
				<p id="asset-hint" class="form-hint"></p>
				<div class="tabs" role="tablist" aria-label="자산 상세">
					<button type="button" class="tabs__tab" role="tab" id="atab-software" aria-controls="apanel-software" aria-selected="true">설치 제품</button>
					<button type="button" class="tabs__tab" role="tab" id="atab-history" aria-controls="apanel-history" aria-selected="false" tabindex="-1">자산 이력</button>
				</div>
				<div id="apanel-software" class="tabs__panel" role="tabpanel" aria-labelledby="atab-software">
					<p class="form-hint">한 자산에 같은 제품을 여러 곳에 설치했으면 설치 경로나 패키지명으로 구분합니다. 설치 제품은 삭제하지 않고 상태(미사용·폐기)와 점검 포함 여부로 관리합니다.</p>
					<div class="table-wrap table-wrap--auto">
						<table class="table" id="software-table">
							<thead>
								<tr>
									<th scope="col">제조사 / 제품</th>
									<th scope="col">분류</th>
									<th scope="col">버전</th>
									<th scope="col">설치 경로·패키지</th>
									<th scope="col">상태</th>
									<th scope="col">점검</th>
									<th scope="col">확인일</th>
									<th scope="col">출처</th>
									<th scope="col"><span class="visually-hidden">작업</span></th>
								</tr>
							</thead>
							<tbody></tbody>
						</table>
					</div>
					<p id="software-empty" class="form-hint" hidden>설치 제품이 없습니다.</p>
				</div>
				<div id="apanel-history" class="tabs__panel" role="tabpanel" aria-labelledby="atab-history" hidden>
					<div id="asset-history"></div>
				</div>
			</section>
		</div>

		<%@ include file="/WEB-INF/jsp/vuln/inventory/code-labels.jspf" %>

		<dialog id="asset-dialog" class="dialog dialog--wide" aria-labelledby="asset-dialog-title">
			<form id="asset-form" novalidate>
				<div class="dialog__header">
					<h2 id="asset-dialog-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<p id="asset-code-view" class="form-hint mono"></p>
					<div class="form-grid">
						<div class="form-field">
							<label class="form-label" for="asset-systemId">시스템 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="asset-systemId" name="systemId" class="select" aria-describedby="asset-systemId-error"></select>
							<p id="asset-systemId-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="asset-hostname">호스트명·식별명 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="asset-hostname" name="hostname" class="input" maxlength="200" autocomplete="off" aria-describedby="asset-hostname-error asset-hostname-hint">
							<p id="asset-hostname-hint" class="form-hint">서버는 hostname, 장비는 별도 식별명. 같은 시스템 안에서 겹칠 수 없습니다.</p>
							<p id="asset-hostname-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="asset-assetType">자산 유형 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="asset-assetType" name="assetType" class="select" aria-describedby="asset-assetType-error"></select>
							<p id="asset-assetType-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="asset-role">역할</label>
							<input id="asset-role" name="role" class="input" maxlength="100" autocomplete="off" aria-describedby="asset-role-error">
							<p id="asset-role-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide">
							<label class="form-label" for="asset-ipAddresses">IP</label>
							<textarea id="asset-ipAddresses" name="ipAddresses" class="textarea" rows="2" aria-describedby="asset-ipAddresses-hint asset-ipAddresses-error"></textarea>
							<p id="asset-ipAddresses-hint" class="form-hint">여러 개는 줄바꿈이나 쉼표로 나눕니다(최대 16개). IP만으로 자산을 식별하지 않습니다.</p>
							<p id="asset-ipAddresses-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide">
							<label class="form-label" for="asset-note">비고</label>
							<textarea id="asset-note" name="note" class="textarea" rows="2" maxlength="1000" aria-describedby="asset-note-error"></textarea>
							<p id="asset-note-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide" id="asset-reason-field">
							<label class="form-label" for="asset-reason">변경 사유</label>
							<input id="asset-reason" name="reason" class="input" maxlength="1000" autocomplete="off" aria-describedby="asset-reason-error">
							<p id="asset-reason-error" class="form-error" hidden></p>
							<p class="form-hint">시스템을 바꾸면 이관으로 기록합니다. 자산 ID·코드는 바뀌지 않습니다.</p>
						</div>
					</div>
					<fieldset id="asset-os" class="exposure-form">
						<legend>
							<label class="checkbox-field"><input type="checkbox" id="asset-os-enabled"> OS 함께 등록(분류 OS 설치 제품으로 저장)</label>
						</legend>
						<div id="asset-os-fields" class="form-grid" hidden>
							<div class="form-field">
								<label class="form-label" for="os-vendorRaw">OS 제조사 <span class="required-mark" aria-hidden="true">*</span></label>
								<input id="os-vendorRaw" name="os.vendorRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="os-vendorRaw-error">
								<p id="os-vendorRaw-error" class="form-error" hidden></p>
							</div>
							<div class="form-field">
								<label class="form-label" for="os-productRaw">OS 이름 <span class="required-mark" aria-hidden="true">*</span></label>
								<input id="os-productRaw" name="os.productRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="os-productRaw-error">
								<p id="os-productRaw-error" class="form-error" hidden></p>
							</div>
							<div class="form-field">
								<label class="form-label" for="os-versionRaw">OS 버전</label>
								<input id="os-versionRaw" name="os.versionRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="os-versionRaw-error">
								<label class="checkbox-field"><input type="checkbox" id="os-versionUnknown"> 버전 미확인</label>
								<p id="os-versionRaw-error" class="form-error" hidden></p>
							</div>
							<div class="form-field">
								<label class="form-label" for="os-build">커널·빌드</label>
								<input id="os-build" name="os.build" class="input" maxlength="100" autocomplete="off" aria-describedby="os-build-error">
								<p id="os-build-error" class="form-error" hidden></p>
							</div>
							<div class="form-field">
								<label class="form-label" for="os-architecture">아키텍처</label>
								<input id="os-architecture" name="os.architecture" class="input" maxlength="50" autocomplete="off" aria-describedby="os-architecture-error">
								<p id="os-architecture-error" class="form-error" hidden></p>
							</div>
							<div class="form-field">
								<label class="form-label" for="os-verifiedOn">확인일</label>
								<input id="os-verifiedOn" name="os.verifiedOn" type="date" class="input" aria-describedby="os-verifiedOn-error">
								<label class="checkbox-field"><input type="checkbox" id="os-verifiedUnknown"> 확인일 미상</label>
								<p id="os-verifiedOn-error" class="form-error" hidden></p>
							</div>
						</div>
					</fieldset>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">저장</button>
				</div>
			</form>
		</dialog>

		<dialog id="software-dialog" class="dialog dialog--wide" aria-labelledby="software-dialog-title">
			<form id="software-form" novalidate>
				<div class="dialog__header">
					<h2 id="software-dialog-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<p id="software-asset-view" class="form-hint"></p>
					<div class="form-field">
						<span class="form-label" id="software-product-label">표준 제품</span>
						<div class="picker" aria-labelledby="software-product-label">
							<p class="picker__current" id="software-product-current">고르지 않음</p>
							<div class="picker__search">
								<label class="visually-hidden" for="software-product-q">표준 제품 검색</label>
								<input id="software-product-q" type="search" class="input" maxlength="100" autocomplete="off" placeholder="제조사·제품명으로 찾기">
								<button type="button" id="software-product-search" class="button button--secondary button--small">검색</button>
								<button type="button" id="software-product-clear" class="button button--secondary button--small">연결 해제</button>
							</div>
							<ul class="picker__results" id="software-product-results" hidden></ul>
						</div>
						<input type="hidden" id="software-productId" name="productId">
						<p id="software-productId-error" class="form-error" hidden></p>
						<p class="form-hint">고르지 않으면 제조사·제품명으로 사용 중 표준 제품을 찾아 하나만 맞을 때 연결합니다. 없거나 여럿이면 미매핑·확인 필요로 저장합니다.</p>
					</div>
					<div class="form-grid">
						<div class="form-field">
							<label class="form-label" for="software-vendorRaw">제조사 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="software-vendorRaw" name="vendorRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="software-vendorRaw-error">
							<p id="software-vendorRaw-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-productRaw">제품명 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="software-productRaw" name="productRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="software-productRaw-error">
							<p id="software-productRaw-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-categoryCode">분류 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="software-categoryCode" name="categoryCode" class="select" aria-describedby="software-categoryCode-error"></select>
							<p id="software-categoryCode-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-versionRaw">버전 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="software-versionRaw" name="versionRaw" class="input" maxlength="200" autocomplete="off" aria-describedby="software-versionRaw-error">
							<label class="checkbox-field"><input type="checkbox" id="software-versionUnknown" name="versionUnknown"> 버전 미확인</label>
							<p id="software-versionRaw-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-edition">에디션</label>
							<input id="software-edition" name="edition" class="input" maxlength="100" autocomplete="off" aria-describedby="software-edition-error">
							<p id="software-edition-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-build">빌드·커널</label>
							<input id="software-build" name="build" class="input" maxlength="100" autocomplete="off" aria-describedby="software-build-error">
							<p id="software-build-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-patch">패치</label>
							<input id="software-patch" name="patch" class="input" maxlength="100" autocomplete="off" aria-describedby="software-patch-error">
							<p id="software-patch-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-architecture">아키텍처</label>
							<input id="software-architecture" name="architecture" class="input" maxlength="50" autocomplete="off" aria-describedby="software-architecture-error">
							<p id="software-architecture-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-packageName">패키지명</label>
							<input id="software-packageName" name="packageName" class="input" maxlength="200" autocomplete="off" aria-describedby="software-packageName-error">
							<p id="software-packageName-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-installPath">설치 경로</label>
							<input id="software-installPath" name="installPath" class="input" maxlength="500" autocomplete="off" aria-describedby="software-installPath-error">
							<p id="software-installPath-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-ports">포트</label>
							<input id="software-ports" name="ports" class="input" maxlength="120" autocomplete="off" placeholder="예: 443, 8443" aria-describedby="software-ports-error">
							<p id="software-ports-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-cpe">CPE</label>
							<input id="software-cpe" name="cpe" class="input" maxlength="500" autocomplete="off" aria-describedby="software-cpe-error">
							<p id="software-cpe-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-purl">PURL</label>
							<input id="software-purl" name="purl" class="input" maxlength="500" autocomplete="off" aria-describedby="software-purl-error">
							<p id="software-purl-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-status">상태 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="software-status" name="status" class="select" aria-describedby="software-status-error">
								<option value="IN_USE">사용</option>
								<option value="NOT_USED">미사용</option>
								<option value="RETIRED">폐기</option>
							</select>
							<p id="software-status-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<span class="form-label">점검</span>
							<label class="checkbox-field"><input type="checkbox" id="software-checkEnabled" name="checkEnabled" checked> 점검 포함</label>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-excludeReason">점검 제외 사유</label>
							<input id="software-excludeReason" name="excludeReason" class="input" maxlength="1000" autocomplete="off" aria-describedby="software-excludeReason-error">
							<p id="software-excludeReason-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide">
							<label class="form-label" for="software-evidence">근거</label>
							<input id="software-evidence" name="evidence" class="input" maxlength="1000" autocomplete="off" aria-describedby="software-evidence-error software-evidence-hint">
							<p id="software-evidence-hint" class="form-hint">미사용이면 부재를 확인한 근거(확인 방법·명령 결과 요약)를 적습니다.</p>
							<p id="software-evidence-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-verifiedOn">확인일 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="software-verifiedOn" name="verifiedOn" type="date" class="input" aria-describedby="software-verifiedOn-error">
							<label class="checkbox-field"><input type="checkbox" id="software-verifiedUnknown" name="verifiedUnknown"> 확인일 미상</label>
							<p id="software-verifiedOn-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="software-note">비고</label>
							<input id="software-note" name="note" class="input" maxlength="1000" autocomplete="off" aria-describedby="software-note-error">
							<p id="software-note-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide" id="software-reason-field">
							<label class="form-label" for="software-reason">수정 사유</label>
							<input id="software-reason" name="reason" class="input" maxlength="1000" autocomplete="off" aria-describedby="software-reason-error">
							<p id="software-reason-error" class="form-error" hidden></p>
						</div>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">저장</button>
				</div>
			</form>
		</dialog>

		<dialog id="status-dialog" class="dialog" aria-labelledby="status-dialog-title">
			<form id="status-form" novalidate>
				<div class="dialog__header">
					<h2 id="status-dialog-title" class="dialog__title">상태 변경</h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<p id="status-target"></p>
					<p id="status-impact" class="form-hint"></p>
					<div class="form-field">
						<label class="form-label" for="status-status">상태 <span class="required-mark" aria-hidden="true">*</span></label>
						<select id="status-status" name="status" class="select" aria-describedby="status-status-error"></select>
						<p id="status-status-error" class="form-error" hidden></p>
					</div>
					<div id="status-software-fields">
						<label class="checkbox-field"><input type="checkbox" id="status-checkEnabled" name="checkEnabled"> 점검 포함</label>
						<div class="form-field">
							<label class="form-label" for="status-excludeReason">점검 제외 사유</label>
							<input id="status-excludeReason" name="excludeReason" class="input" maxlength="1000" autocomplete="off" aria-describedby="status-excludeReason-error">
							<p id="status-excludeReason-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="status-evidence">근거(미사용이면 필수)</label>
							<input id="status-evidence" name="evidence" class="input" maxlength="1000" autocomplete="off" aria-describedby="status-evidence-error">
							<p id="status-evidence-error" class="form-error" hidden></p>
						</div>
					</div>
					<div class="form-field">
						<label class="form-label" for="status-reason">사유 <span id="status-reason-mark" class="required-mark" aria-hidden="true">*</span></label>
						<textarea id="status-reason" name="reason" class="textarea" rows="2" maxlength="1000" aria-describedby="status-reason-error"></textarea>
						<p id="status-reason-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">변경</button>
				</div>
			</form>
		</dialog>

		<dialog id="move-dialog" class="dialog" aria-labelledby="move-dialog-title">
			<form id="move-form" novalidate>
				<div class="dialog__header">
					<h2 id="move-dialog-title" class="dialog__title">실제 자산으로 이동</h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<p id="move-target"></p>
					<p class="form-hint">임시 논리 자산의 설치 제품을 같은 시스템의 실제 자산으로 옮깁니다. 설치 제품 ID와 이력은 그대로이며 이동 내역을 이력에 남깁니다.</p>
					<div class="form-field">
						<label class="form-label" for="move-targetAssetId">옮길 자산 <span class="required-mark" aria-hidden="true">*</span></label>
						<select id="move-targetAssetId" name="targetAssetId" class="select" aria-describedby="move-targetAssetId-error"></select>
						<p id="move-targetAssetId-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="move-reason">사유</label>
						<input id="move-reason" name="reason" class="input" maxlength="1000" autocomplete="off" aria-describedby="move-reason-error">
						<p id="move-reason-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">이동</button>
				</div>
			</form>
		</dialog>

		<dialog id="history-dialog" class="dialog dialog--wide" aria-labelledby="history-dialog-title">
			<div class="dialog__header">
				<h2 id="history-dialog-title" class="dialog__title">설치 제품 이력</h2>
			</div>
			<div class="dialog__body">
				<p id="history-target" class="form-hint"></p>
				<div id="software-history"></div>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-close data-autofocus>닫기</button>
			</div>
		</dialog>

		<dialog id="delete-dialog" class="dialog" aria-labelledby="delete-dialog-title">
			<div class="dialog__header">
				<h2 id="delete-dialog-title" class="dialog__title">자산 삭제</h2>
			</div>
			<div class="dialog__body">
				<p id="delete-target"></p>
				<p class="form-hint">설치 제품이 있는 자산은 먼저 폐기로 바꿔야 삭제됩니다. 이때 설치 제품도 함께 삭제됩니다. 삭제 기록은 자산·설치 제품 이력과 감사 로그에 남습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--danger" data-confirm="ok">삭제</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/inventory.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
