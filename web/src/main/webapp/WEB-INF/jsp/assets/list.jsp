<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  UI-02 자산 목록(AssetPageController). 데이터는 asset-list.js가 GET /api/v1/assets로 읽는다.
  - 필터·정렬·페이지는 URL 쿼리로 유지한다(상세에서 돌아오면 복원).
  - 엑셀 양식·업로드·내보내기(A02~A04)와 선택 수집(A05)은 준비 중으로 비활성 표시한다(D-029).
  - 등록·비활성화 버튼은 작업자 이상에게만 보인다. 실제 권한은 서버가 검사한다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title>자산 - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="asset-list-page" data-can-operate="<c:out value='${canOperate}'/>">
			<p class="page-desc">등록된 서버 자산을 조회합니다. 자산명을 누르면 상세 화면으로 이동합니다.</p>

			<div class="toolbar">
				<div class="toolbar__group">
					<c:if test="${canOperate}">
						<a class="button button--primary" href="<c:url value='/assets/new'/>">자산 등록</a>
						<button type="button" id="asset-deactivate" class="button button--secondary" disabled
							aria-describedby="asset-deactivate-reason">비활성화</button>
						<span id="asset-deactivate-reason" class="disabled-reason">비활성화할 자산을 선택하세요.</span>
					</c:if>
				</div>
				<div class="toolbar__group">
					<button type="button" class="button button--secondary" disabled aria-describedby="asset-excel-reason">엑셀 양식</button>
					<button type="button" class="button button--secondary" disabled aria-describedby="asset-excel-reason">업로드</button>
					<button type="button" class="button button--secondary" disabled aria-describedby="asset-excel-reason">내보내기</button>
					<c:if test="${canOperate}">
						<button type="button" class="button button--secondary" disabled aria-describedby="asset-collect-reason">선택 수집</button>
					</c:if>
				</div>
			</div>
			<p class="toolbar-note">
				<span id="asset-excel-reason">엑셀 기능은 준비 중입니다(WP-02-04).</span>
				<c:if test="${canOperate}"><span id="asset-collect-reason">수집 요청은 수집 작업 기능(DEV-03) 구현 후 사용할 수 있습니다.</span></c:if>
			</p>

			<form id="asset-filter" class="filter-bar" role="search" aria-label="자산 검색" novalidate>
				<div class="form-field">
					<label class="form-label" for="filter-q">자산명/IP</label>
					<input id="filter-q" name="q" type="search" class="input" maxlength="100" autocomplete="off">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-osFamily">OS군</label>
					<select id="filter-osFamily" name="osFamily" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['osFamily']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-env">환경</label>
					<select id="filter-env" name="env" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['env']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-owner">담당자</label>
					<input id="filter-owner" name="owner" type="search" class="input" maxlength="100" autocomplete="off">
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-criticality">중요도</label>
					<select id="filter-criticality" name="criticality" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['criticality']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-active">활성</label>
					<select id="filter-active" name="active" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['active']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-collectionStatus">수집 상태</label>
					<select id="filter-collectionStatus" name="collectionStatus" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['collectionStatus']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-field">
					<label class="form-label" for="filter-lastSuccess">마지막 성공</label>
					<select id="filter-lastSuccess" name="lastSuccess" class="select">
						<option value="">전체</option>
						<c:forEach var="option" items="${codeLabels['lastSuccess']}">
							<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
						</c:forEach>
					</select>
				</div>
				<div class="form-actions">
					<button type="submit" class="button button--primary">검색</button>
					<button type="button" id="asset-filter-reset" class="button button--secondary">초기화</button>
				</div>
			</form>

			<ul id="asset-filter-chips" class="filter-chips" aria-label="적용된 조건"></ul>

			<div class="result-meta">
				<span><span id="asset-result-count" role="status"></span> <span id="asset-result-asof"></span></span>
				<span>
					<label for="asset-page-size">페이지당</label>
					<select id="asset-page-size" class="select select--inline">
						<option value="20">20행</option>
						<option value="50">50행</option>
						<option value="100">100행</option>
					</select>
				</span>
			</div>
			<p id="asset-selection-info" class="selection-info" role="status" hidden></p>

			<div class="table-wrap">
				<table class="table" id="asset-table" aria-describedby="asset-result-count">
					<thead>
						<tr>
							<c:if test="${canOperate}">
								<th scope="col" class="col-check">
									<input type="checkbox" id="asset-select-all" aria-label="현재 페이지의 자산 전체 선택">
								</th>
							</c:if>
							<th scope="col" data-sort="NAME"><button type="button" class="sort-button">자산명</button></th>
							<th scope="col" data-sort="ADDRESS"><button type="button" class="sort-button">주소</button></th>
							<th scope="col" data-sort="OS_FAMILY"><button type="button" class="sort-button">OS군</button></th>
							<th scope="col" data-sort="ENV"><button type="button" class="sort-button">환경</button></th>
							<th scope="col" data-sort="OWNER"><button type="button" class="sort-button">담당자</button></th>
							<th scope="col" data-sort="CRITICALITY"><button type="button" class="sort-button">중요도</button></th>
							<th scope="col">활성</th>
							<th scope="col" data-sort="LAST_SUCCESS"><button type="button" class="sort-button">마지막 성공</button></th>
							<th scope="col">수집 상태</th>
						</tr>
					</thead>
					<tbody id="asset-tbody"></tbody>
				</table>
				<div id="asset-state" class="state" hidden></div>
			</div>

			<nav class="pagination" aria-label="자산 목록 페이지">
				<button type="button" id="asset-prev" class="button button--secondary button--small">이전</button>
				<span id="asset-page-info"></span>
				<button type="button" id="asset-next" class="button button--secondary button--small">다음</button>
			</nav>
		</div>

		<c:if test="${canOperate}">
			<dialog id="asset-deactivate-dialog" class="dialog" aria-labelledby="asset-deactivate-title">
				<form id="asset-deactivate-form" method="dialog" novalidate>
					<div class="dialog__header">
						<h2 id="asset-deactivate-title" class="dialog__title">자산 비활성화</h2>
					</div>
					<div class="dialog__body">
						<p id="asset-deactivate-summary"></p>
						<ul id="asset-deactivate-targets" class="dialog__list"></ul>
						<p class="form-hint">비활성화한 자산은 새 수집 대상에서 빠지며 이력과 관측 기록은 남습니다. 진행 중인 수집 작업이 있는 자산은 비활성화할 수 없습니다.</p>
						<div class="form-field">
							<label class="form-label" for="asset-deactivate-reason-input">사유<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
							<textarea id="asset-deactivate-reason-input" name="reason" class="textarea" maxlength="500" rows="3" required
								aria-describedby="asset-deactivate-reason-input-error"></textarea>
							<p id="asset-deactivate-reason-input-error" class="form-error" hidden></p>
						</div>
						<div id="asset-deactivate-result" class="alert" role="status" hidden></div>
					</div>
					<div class="dialog__footer">
						<button type="button" class="button button--secondary" data-dialog-cancel>닫기</button>
						<button type="submit" id="asset-deactivate-submit" class="button button--danger">비활성화</button>
					</div>
				</form>
			</dialog>
		</c:if>
<%@ include file="/WEB-INF/jsp/assets/code-labels.jspf" %>
<c:set var="pageScript" value="/js/pages/asset-list.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
