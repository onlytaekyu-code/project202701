<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-07 회사·팀·시스템 관리(InventoryPageController, DEV-03-01, D-063). 조회자·감사자.
  - 왼쪽: 회사 > 팀 > 시스템 트리(GET /api/v1/org/tree). 회사·팀을 고르면 오른쪽 목록을 그 범위로 거른다.
  - 오른쪽: 시스템 검색·목록(GET /api/v1/systems, 허용 필드 정렬)과 선택한 회사·팀·시스템 상세·변경 이력.
  - 등록·수정·상태 변경은 작업자 이상, 삭제는 관리자. 버튼 표시만 여기서 정하고 실제 권한은 API가 검사한다.
  - 수집기 다운로드 링크는 DEV-07에서 추가한다(D-063 AI 진행 7). 서버 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="systems-page" data-can-operate="${canOperate ? 'true' : 'false'}" data-can-admin="${canAdmin ? 'true' : 'false'}">
			<p class="page-desc">점검 대상 조직(회사 > 팀)과 시스템을 관리합니다. 이름을 바꾸거나 시스템을 다른 팀으로 옮겨도 시스템 ID·코드는 그대로이며 변경은 이력에 남습니다. 하위 항목이 있으면 삭제할 수 없고 상태로 관리합니다.</p>

			<div class="org-layout">
				<section class="card org-layout__tree" aria-labelledby="org-tree-title">
					<div class="toolbar">
						<h2 id="org-tree-title" class="card__title">조직</h2>
						<c:if test="${canOperate}">
							<span class="toolbar__group">
								<button type="button" id="add-company" class="button button--secondary button--small">회사+</button>
								<button type="button" id="add-team" class="button button--secondary button--small">팀+</button>
							</span>
						</c:if>
					</div>
					<button type="button" id="tree-all" class="button button--secondary button--small org-tree__all" aria-pressed="true">전체 시스템</button>
					<label class="checkbox-field"><input type="checkbox" id="tree-show-inactive"> 미사용·폐기 포함</label>
					<div id="org-tree-state" class="state" hidden></div>
					<ul id="org-tree" class="org-tree" aria-label="회사 팀 시스템"></ul>
				</section>

				<div class="org-layout__main">
					<form id="system-filter" class="filter-bar" role="search" aria-label="시스템 검색" novalidate>
						<div class="form-field">
							<label class="form-label" for="filter-q">검색어</label>
							<input id="filter-q" name="q" type="search" class="input" maxlength="100" autocomplete="off" placeholder="시스템 코드·이름·담당자">
						</div>
						<div class="form-field">
							<label class="form-label" for="filter-environment">환경</label>
							<select id="filter-environment" name="environment" class="select">
								<option value="">전체</option>
								<option value="PROD">운영</option>
								<option value="DEV">개발</option>
								<option value="TEST">검증</option>
								<option value="DR">DR</option>
							</select>
						</div>
						<div class="form-field">
							<label class="form-label" for="filter-status">운영 상태</label>
							<select id="filter-status" name="status" class="select">
								<option value="">전체</option>
								<option value="OPERATING">운영</option>
								<option value="SUSPENDED">중지</option>
								<option value="RETIRED">폐기</option>
							</select>
						</div>
						<div class="form-actions">
							<button type="submit" class="button button--primary">조회</button>
							<button type="button" id="filter-reset" class="button button--secondary">초기화</button>
							<c:if test="${canOperate}">
								<button type="button" id="add-system" class="button button--secondary">시스템 등록</button>
							</c:if>
						</div>
					</form>
					<div id="system-query-error" class="error-summary" role="alert" tabindex="-1" hidden></div>

					<section aria-label="시스템 목록">
						<div class="result-meta">
							<span><span id="system-scope"></span> <span id="system-count" role="status"></span></span>
							<span>
								<label for="system-page-size">페이지당</label>
								<select id="system-page-size" class="select select--inline">
									<option value="20">20행</option>
									<option value="50">50행</option>
									<option value="100">100행</option>
								</select>
							</span>
						</div>
						<div class="table-wrap">
							<table class="table" id="system-table" aria-describedby="system-count">
								<thead>
									<tr>
										<th scope="col" data-sort="systemCode"><button type="button" class="sort-button">시스템 코드</button></th>
										<th scope="col" data-sort="name"><button type="button" class="sort-button">시스템명</button></th>
										<th scope="col">회사 / 팀</th>
										<th scope="col" data-sort="environment"><button type="button" class="sort-button">환경</button></th>
										<th scope="col" data-sort="status"><button type="button" class="sort-button">운영 상태</button></th>
										<th scope="col" class="num">자산</th>
										<th scope="col" class="num">제품</th>
										<th scope="col" data-sort="updatedAt"><button type="button" class="sort-button">변경일시</button></th>
									</tr>
								</thead>
								<tbody></tbody>
							</table>
							<div id="system-state" class="state" hidden></div>
						</div>
						<nav class="pagination" aria-label="시스템 목록 페이지">
							<button type="button" id="system-prev" class="button button--secondary button--small">이전</button>
							<span id="system-page-info"></span>
							<button type="button" id="system-next" class="button button--secondary button--small">다음</button>
						</nav>
					</section>

					<section id="detail" class="card" aria-labelledby="detail-title" hidden>
						<div class="toolbar">
							<h2 id="detail-title" class="card__title"></h2>
							<span id="detail-actions" class="toolbar__group"></span>
						</div>
						<dl id="detail-info" class="info-list"></dl>
						<p id="detail-hint" class="form-hint"></p>
						<h3 class="section-title">변경 이력</h3>
						<div id="detail-history"></div>
					</section>
				</div>
			</div>
		</div>

		<%@ include file="/WEB-INF/jsp/vuln/inventory/code-labels.jspf" %>

		<dialog id="org-dialog" class="dialog" aria-labelledby="org-dialog-title">
			<form id="org-form" novalidate>
				<div class="dialog__header">
					<h2 id="org-dialog-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<div class="form-field" id="org-company-field">
						<label class="form-label" for="org-companyId">회사 <span class="required-mark" aria-hidden="true">*</span></label>
						<select id="org-companyId" name="companyId" class="select" aria-describedby="org-companyId-error"></select>
						<p id="org-companyId-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="org-name">이름 <span class="required-mark" aria-hidden="true">*</span></label>
						<input id="org-name" name="name" class="input" maxlength="100" autocomplete="off" aria-describedby="org-name-error">
						<p id="org-name-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="org-note">비고</label>
						<textarea id="org-note" name="note" class="textarea" rows="3" maxlength="1000" aria-describedby="org-note-error"></textarea>
						<p id="org-note-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">저장</button>
				</div>
			</form>
		</dialog>

		<dialog id="system-dialog" class="dialog dialog--wide" aria-labelledby="system-dialog-title">
			<form id="system-form" novalidate>
				<div class="dialog__header">
					<h2 id="system-dialog-title" class="dialog__title"></h2>
				</div>
				<div class="dialog__body">
					<div class="error-summary" role="alert" tabindex="-1" hidden></div>
					<p id="system-code-view" class="form-hint mono"></p>
					<div class="form-grid">
						<div class="form-field">
							<label class="form-label" for="system-teamId">회사 / 팀 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="system-teamId" name="teamId" class="select" aria-describedby="system-teamId-error"></select>
							<p id="system-teamId-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="system-name">시스템명 <span class="required-mark" aria-hidden="true">*</span></label>
							<input id="system-name" name="name" class="input" maxlength="100" autocomplete="off" aria-describedby="system-name-error">
							<p id="system-name-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="system-environment">환경 <span class="required-mark" aria-hidden="true">*</span></label>
							<select id="system-environment" name="environment" class="select" aria-describedby="system-environment-error">
								<option value="">선택</option>
								<option value="PROD">운영</option>
								<option value="DEV">개발</option>
								<option value="TEST">검증</option>
								<option value="DR">DR</option>
							</select>
							<p id="system-environment-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="system-criticality">중요도</label>
							<select id="system-criticality" name="criticality" class="select" aria-describedby="system-criticality-error">
								<option value="UNDECIDED">미정</option>
								<option value="HIGH">상</option>
								<option value="MEDIUM">중</option>
								<option value="LOW">하</option>
							</select>
							<p id="system-criticality-error" class="form-error" hidden></p>
						</div>
						<div class="form-field">
							<label class="form-label" for="system-manager">담당자</label>
							<input id="system-manager" name="manager" class="input" maxlength="100" autocomplete="off" aria-describedby="system-manager-error">
							<p id="system-manager-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide">
							<label class="form-label" for="system-note">비고</label>
							<textarea id="system-note" name="note" class="textarea" rows="3" maxlength="1000" aria-describedby="system-note-error"></textarea>
							<p id="system-note-error" class="form-error" hidden></p>
						</div>
						<div class="form-field form-field--wide" id="system-reason-field">
							<label class="form-label" for="system-reason">변경 사유</label>
							<input id="system-reason" name="reason" class="input" maxlength="1000" autocomplete="off" aria-describedby="system-reason-error">
							<p id="system-reason-error" class="form-error" hidden></p>
							<p class="form-hint">팀을 바꾸면 이관으로 기록합니다. 시스템 ID·코드는 바뀌지 않습니다.</p>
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
					<div class="form-field">
						<label class="form-label" for="status-reason">사유 <span id="status-reason-mark" class="required-mark" aria-hidden="true">*</span></label>
						<textarea id="status-reason" name="reason" class="textarea" rows="3" maxlength="1000" aria-describedby="status-reason-error"></textarea>
						<p id="status-reason-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-close>취소</button>
					<button type="submit" class="button button--primary">변경</button>
				</div>
			</form>
		</dialog>

		<dialog id="delete-dialog" class="dialog" aria-labelledby="delete-dialog-title">
			<div class="dialog__header">
				<h2 id="delete-dialog-title" class="dialog__title">삭제</h2>
			</div>
			<div class="dialog__body">
				<p id="delete-target"></p>
				<p class="form-hint">하위 항목이 없는 경우에만 삭제됩니다. 삭제 기록은 변경 이력과 감사 로그에 남습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--danger" data-confirm="ok">삭제</button>
			</div>
		</dialog>
		<dialog id="similar-dialog" class="dialog" aria-labelledby="similar-dialog-title">
			<div class="dialog__header">
				<h2 id="similar-dialog-title" class="dialog__title">비슷한 이름 확인</h2>
			</div>
			<div class="dialog__body">
				<p id="similar-message"></p>
				<p class="form-hint">같은 대상이면 취소하고 기존 항목을 쓰세요. 다른 대상이면 그대로 저장할 수 있습니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">그래도 저장</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/systems.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
