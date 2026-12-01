<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  UI-03 자산 등록·상세(AssetPageController). formMode: create(/assets/new) 또는 detail(/assets/{id}).
  - 상세 데이터는 asset-form.js가 GET /api/v1/assets/{id}로 읽는다. 저장은 POST(등록) 또는 PATCH(수정, expectedRevision).
  - 조회자는 읽기 전용으로 본다. 실제 권한은 서버가 검사한다.
  - 수집 연결 정보(F10~F13)는 DEV-04에서 다룬다(D-028). 개인키·비밀번호 입력란을 두지 않는다.
  - 연결 시험(A03)·즉시 수집(A04)은 준비 중으로 비활성 표시한다(D-029).
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="asset-form-page" data-mode="<c:out value='${formMode}'/>" data-asset-id="<c:out value='${assetId}'/>"
			data-can-operate="<c:out value='${canOperate}'/>">
			<p class="page-desc"><a id="asset-back-link" href="<c:url value='/assets'/>">자산 목록으로</a></p>

			<div id="asset-alert" class="alert" role="alert" hidden></div>
			<div id="asset-load-state" class="state" hidden></div>

			<c:if test="${formMode eq 'detail'}">
				<section id="asset-summary-card" class="card" aria-labelledby="asset-summary-title" hidden>
					<h2 id="asset-summary-title" class="card__title">상태 요약</h2>
					<dl class="info-list">
						<dt>활성 여부</dt>
						<dd id="summary-active"></dd>
						<dt>수집 상태</dt>
						<dd id="summary-collection"></dd>
						<dt>마지막 성공</dt>
						<dd id="summary-last-success"></dd>
						<dt>마지막 시도</dt>
						<dd id="summary-last-attempt"></dd>
						<dt>진행 중 수집 작업</dt>
						<dd id="summary-active-jobs"></dd>
						<dt>등록</dt>
						<dd id="summary-created"></dd>
						<dt>최근 수정</dt>
						<dd id="summary-updated"></dd>
						<dt>revision</dt>
						<dd id="summary-revision" class="mono"></dd>
					</dl>
					<div class="form-actions card__actions">
						<button type="button" class="button button--secondary" disabled aria-describedby="asset-collect-reason">연결 시험</button>
						<button type="button" class="button button--secondary" disabled aria-describedby="asset-collect-reason">즉시 수집</button>
						<c:if test="${canOperate}">
							<button type="button" id="asset-deactivate" class="button button--secondary" hidden>비활성화</button>
						</c:if>
					</div>
					<p id="asset-collect-reason" class="disabled-reason">연결 시험과 즉시 수집은 수집 작업 기능(DEV-03) 구현 후 사용할 수 있습니다.</p>
				</section>
			</c:if>

			<form id="asset-form" class="card form" novalidate aria-labelledby="asset-form-title"
				<c:if test="${formMode eq 'detail'}">hidden</c:if>>
				<h2 id="asset-form-title" class="card__title">기본 정보</h2>
				<div class="error-summary" hidden></div>
				<div class="form-grid">
					<div class="form-field">
						<label class="form-label" for="asset-name">자산명<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<input id="asset-name" name="name" type="text" class="input" maxlength="100" required aria-describedby="asset-name-error">
						<p id="asset-name-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-address">IP/FQDN<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<input id="asset-address" name="address" type="text" class="input mono" maxlength="253" required
							autocapitalize="none" spellcheck="false" aria-describedby="asset-address-hint asset-address-error">
						<p id="asset-address-hint" class="form-hint">예: 192.0.2.10, 2001:db8::10, host.example.internal. 실제 접속 허용 여부는 수집기 정책이 따로 정합니다.</p>
						<p id="asset-address-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-osFamily">OS군<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<select id="asset-osFamily" name="osFamily" class="select" required aria-describedby="asset-osFamily-error">
							<option value="">선택하세요</option>
							<c:forEach var="option" items="${codeLabels['osFamily']}">
								<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
							</c:forEach>
						</select>
						<p id="asset-osFamily-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-env">환경<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<select id="asset-env" name="env" class="select" required aria-describedby="asset-env-error">
							<option value="">선택하세요</option>
							<c:forEach var="option" items="${codeLabels['env']}">
								<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
							</c:forEach>
						</select>
						<p id="asset-env-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-protocol">수집 방식<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<select id="asset-protocol" name="protocol" class="select" required aria-describedby="asset-protocol-hint asset-protocol-error">
							<option value="">선택하세요</option>
							<c:forEach var="option" items="${codeLabels['protocol']}">
								<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
							</c:forEach>
						</select>
						<p id="asset-protocol-hint" class="form-hint">Linux·Unix는 SSH, Windows는 WinRM HTTPS만 쓸 수 있습니다.</p>
						<p id="asset-protocol-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-port">포트</label>
						<input id="asset-port" name="port" type="number" class="input" min="1" max="65535" step="1" inputmode="numeric"
							aria-describedby="asset-port-hint asset-port-error">
						<p id="asset-port-hint" class="form-hint">비우면 SSH 22, WinRM HTTPS 5986을 씁니다.</p>
						<p id="asset-port-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-networkZone">구역</label>
						<input id="asset-networkZone" name="networkZone" type="text" class="input mono" maxlength="32"
							autocapitalize="characters" spellcheck="false" aria-describedby="asset-networkZone-hint asset-networkZone-error">
						<p id="asset-networkZone-hint" class="form-hint">영문 대문자·숫자·'-'·'_' 32자 이하(예: DEV-A). 중복 확인 기준(환경·구역·주소·포트)에 쓰입니다.</p>
						<p id="asset-networkZone-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-ownerName">담당자</label>
						<input id="asset-ownerName" name="ownerName" type="text" class="input" maxlength="100" aria-describedby="asset-ownerName-error">
						<p id="asset-ownerName-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="asset-criticality">중요도</label>
						<select id="asset-criticality" name="criticality" class="select" aria-describedby="asset-criticality-error">
							<option value="">지정 안 함</option>
							<c:forEach var="option" items="${codeLabels['criticality']}">
								<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
							</c:forEach>
						</select>
						<p id="asset-criticality-error" class="form-error" hidden></p>
					</div>
					<div class="form-field form-field--wide">
						<label class="form-label" for="asset-description">설명</label>
						<textarea id="asset-description" name="description" class="textarea" maxlength="1000" rows="3"
							aria-describedby="asset-description-error"></textarea>
						<p id="asset-description-error" class="form-error" hidden></p>
					</div>
					<div class="form-field form-field--wide">
						<span class="form-label" id="asset-active-label">활성 여부<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></span>
						<label class="checkbox-field" for="asset-active">
							<input id="asset-active" name="active" type="checkbox" aria-describedby="asset-active-hint"
								<c:if test="${formMode eq 'create'}">checked</c:if>>
							<span>활성</span>
						</label>
						<p id="asset-active-hint" class="form-hint">활성 여부는 실제 연결 허가와 별개입니다. 비활성이면 사유가 필요하며, 비활성 자산은 중복 확인에서 빠집니다.</p>
					</div>
					<div id="asset-reason-field" class="form-field form-field--wide" hidden>
						<label class="form-label" for="asset-deactivationReason">비활성 사유<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<textarea id="asset-deactivationReason" name="deactivationReason" class="textarea" maxlength="500" rows="2"
							aria-describedby="asset-deactivationReason-error"></textarea>
						<p id="asset-deactivationReason-error" class="form-error" hidden></p>
					</div>
				</div>
				<p class="form-hint">수집 연결 정보(프로필 참조, 호스트 공개 지문, 검증일, 허가 기록)는 실제 수집 기능(DEV-04)에서 입력합니다. 그 전까지 실제(REAL) 수집은 설정 필요(CONFIG_REQUIRED) 상태입니다. 비밀번호·개인키는 이 화면에 입력하지 않습니다.</p>
				<p class="form-hint">* 표시는 필수 입력 항목입니다.</p>
				<div class="form-actions">
					<c:if test="${canOperate}">
						<button type="submit" id="asset-save" class="button button--primary">저장</button>
					</c:if>
					<button type="button" id="asset-cancel" class="button button--secondary">
						<c:choose><c:when test="${canOperate}">취소</c:when><c:otherwise>목록으로</c:otherwise></c:choose>
					</button>
				</div>
			</form>

			<c:if test="${formMode eq 'detail'}">
				<section id="asset-exposure-card" class="card" aria-labelledby="asset-exposure-title" hidden>
					<h2 id="asset-exposure-title" class="card__title">노출 근거</h2>
					<p class="form-hint">관리자가 확인한 내부 접근·인터넷 노출 상태입니다. 리스닝 포트와 별개로 관리합니다. 기록은 고치거나 지우지 않고 새로 추가합니다. 확인되지 않았으면 "확인 안 됨"입니다.</p>
					<dl class="info-list">
						<dt>내부 접근</dt>
						<dd id="exposure-current-INTERNAL_ACCESS"></dd>
						<dt>인터넷 노출</dt>
						<dd id="exposure-current-INTERNET_EXPOSURE"></dd>
					</dl>
					<div class="table-wrap table-wrap--auto">
						<table class="table" aria-label="노출 근거 이력">
							<thead>
								<tr>
									<th scope="col">확인일</th>
									<th scope="col">유형</th>
									<th scope="col">상태</th>
									<th scope="col">확신</th>
									<th scope="col">출처</th>
									<th scope="col">근거</th>
									<th scope="col">기록자</th>
								</tr>
							</thead>
							<tbody id="exposure-tbody"></tbody>
						</table>
						<div id="exposure-state" class="state" hidden></div>
					</div>

					<c:if test="${canOperate}">
						<form id="exposure-form" class="form exposure-form" novalidate aria-labelledby="exposure-form-title">
							<h3 id="exposure-form-title" class="card__subtitle">노출 근거 기록</h3>
							<div class="error-summary" hidden></div>
							<div class="form-grid">
								<div class="form-field">
									<label class="form-label" for="exposure-type">유형<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
									<select id="exposure-type" name="exposureType" class="select" required aria-describedby="exposure-type-error">
										<c:forEach var="option" items="${codeLabels['exposureType']}">
											<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
										</c:forEach>
									</select>
									<p id="exposure-type-error" class="form-error" hidden></p>
								</div>
								<div class="form-field">
									<label class="form-label" for="exposure-claim">상태<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
									<select id="exposure-claim" name="claim" class="select" required aria-describedby="exposure-claim-error">
										<c:forEach var="option" items="${codeLabels['claim']}">
											<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
										</c:forEach>
									</select>
									<p id="exposure-claim-error" class="form-error" hidden></p>
								</div>
								<div class="form-field">
									<label class="form-label" for="exposure-confidence">확신<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
									<select id="exposure-confidence" name="confidence" class="select" required aria-describedby="exposure-confidence-error">
										<c:forEach var="option" items="${codeLabels['confidence']}">
											<option value="<c:out value='${option.code}'/>"><c:out value="${option.label}"/></option>
										</c:forEach>
									</select>
									<p id="exposure-confidence-error" class="form-error" hidden></p>
								</div>
								<div class="form-field">
									<label class="form-label" for="exposure-checkedOn">확인일<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
									<input id="exposure-checkedOn" name="checkedOn" type="date" class="input" min="2000-01-01" required
										aria-describedby="exposure-checkedOn-error">
									<p id="exposure-checkedOn-error" class="form-error" hidden></p>
								</div>
								<div class="form-field form-field--wide">
									<label class="form-label" for="exposure-note">근거(출처·확인 방법)</label>
									<textarea id="exposure-note" name="note" class="textarea" maxlength="1000" rows="2"
										aria-describedby="exposure-note-error"></textarea>
									<p id="exposure-note-error" class="form-error" hidden></p>
								</div>
							</div>
							<div class="form-actions">
								<button type="submit" id="exposure-save" class="button button--primary">기록</button>
							</div>
						</form>
					</c:if>
				</section>

				<section class="card" aria-labelledby="asset-collected-title">
					<h2 id="asset-collected-title" class="card__title">OS·설치 인스턴스·수집 이력</h2>
					<p class="state__text">수집 결과는 수집 작업 기능(DEV-03) 이후 이 영역에 표시됩니다.</p>
				</section>
			</c:if>
		</div>

		<dialog id="asset-leave-dialog" class="dialog" aria-labelledby="asset-leave-title">
			<div class="dialog__header">
				<h2 id="asset-leave-title" class="dialog__title">저장하지 않은 변경</h2>
			</div>
			<div class="dialog__body">
				<p>저장하지 않은 변경이 있습니다. 변경 내용을 버리고 목록으로 이동할까요?</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>계속 편집</button>
				<button type="button" class="button button--danger" data-confirm="ok">버리고 이동</button>
			</div>
		</dialog>

		<c:if test="${canOperate and formMode eq 'detail'}">
			<dialog id="asset-deactivate-dialog" class="dialog" aria-labelledby="asset-deactivate-title">
				<form id="asset-deactivate-form" method="dialog" novalidate>
					<div class="dialog__header">
						<h2 id="asset-deactivate-title" class="dialog__title">자산 비활성화</h2>
					</div>
					<div class="dialog__body">
						<p class="form-hint">비활성화한 자산은 새 수집 대상에서 빠지며 이력과 관측 기록은 남습니다. 진행 중인 수집 작업이 있으면 비활성화할 수 없습니다.</p>
						<div class="form-field">
							<label class="form-label" for="asset-deactivate-reason-input">사유<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
							<textarea id="asset-deactivate-reason-input" name="reason" class="textarea" maxlength="500" rows="3" required
								aria-describedby="asset-deactivate-reason-input-error"></textarea>
							<p id="asset-deactivate-reason-input-error" class="form-error" hidden></p>
						</div>
					</div>
					<div class="dialog__footer">
						<button type="button" class="button button--secondary" data-dialog-cancel>취소</button>
						<button type="submit" id="asset-deactivate-submit" class="button button--danger">비활성화</button>
					</div>
				</form>
			</dialog>
		</c:if>
<%@ include file="/WEB-INF/jsp/assets/code-labels.jspf" %>
<c:set var="pageScript" value="/js/pages/asset-form.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
