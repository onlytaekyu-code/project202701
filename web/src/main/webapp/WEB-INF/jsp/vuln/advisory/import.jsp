<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-02 공지 파일 업로드(AdvisoryImportPageController, DEV-01-01). 작업자 이상.
  - 업로드·분석: advisory-import.js가 POST /api/v1/advisory-imports(multipart)로 보낸다.
  - 같은 파일·같은 기준월은 다시 적재하지 않고 중복으로 기록한다. 같은 파일이 다른 기준월로만 있으면 확인 대화상자를 띄운다(D-039-3).
  - 분석 후 필드 매핑(SCR-03, DEV-01-02) 화면으로 이동한다(결과 영역 버튼, 최근 업로드 파일명 링크).
  - 서버·파일 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-import-page" data-max-upload-mb="<c:out value='${maxUploadMb}'/>"
			data-storage-status="<c:out value='${storageStatus}'/>" data-can-admin="<c:out value='${canAdmin}'/>">
			<p class="page-desc">월별 보안공지 XLSX 원본을 올리고 시트·헤더 후보를 확인합니다. 원본 파일은 서버의 지정된 저장 위치에 보관됩니다.</p>

			<c:if test="${storageStatus ne 'READY'}">
				<div id="import-storage-notice" class="alert alert--warning" role="status">
					<p>
						<c:choose>
							<c:when test="${storageStatus eq 'NOT_CONFIGURED'}">파일 저장 위치가 설정되지 않아 업로드할 수 없습니다.</c:when>
							<c:otherwise>설정된 파일 저장 위치를 지금 쓸 수 없어(폴더 없음·쓰기 권한 없음 등) 업로드할 수 없습니다.</c:otherwise>
						</c:choose>
					</p>
					<c:choose>
						<c:when test="${canAdmin}"><p><a href="<c:url value='/admin/settings'/>">시스템 설정에서 저장 위치 지정하기</a></p></c:when>
						<c:otherwise><p>관리자에게 [관리 &gt; 시스템 설정]에서 저장 위치를 지정해 달라고 요청해 주세요.</p></c:otherwise>
					</c:choose>
				</div>
			</c:if>

			<div id="import-alert" class="alert" role="alert" hidden></div>

			<form id="import-form" class="card" novalidate aria-labelledby="import-form-title">
				<h2 id="import-form-title" class="card__title">파일 업로드</h2>
				<div class="error-summary" hidden></div>
				<div class="form-grid">
					<div class="form-field">
						<label class="form-label" for="import-file">파일<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<div id="import-dropzone" class="dropzone">
							<input id="import-file" name="file" type="file" class="input" required
								accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
								aria-describedby="import-file-hint import-file-error">
							<p class="dropzone__text" aria-hidden="true">또는 파일을 이 영역에 끌어다 놓으세요.</p>
						</div>
						<p id="import-file-hint" class="form-hint">XLSX 파일만, 최대 <c:out value="${maxUploadMb}"/>MB. 암호가 걸리거나 매크로가 포함된 파일은 올릴 수 없습니다.</p>
						<p id="import-file-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="import-reportMonth">기준월<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<input id="import-reportMonth" name="reportMonth" type="month" class="input" required min="2000-01"
							aria-describedby="import-reportMonth-hint import-reportMonth-error">
						<p id="import-reportMonth-hint" class="form-hint">파일명에 월이 있으면 자동으로 채웁니다. 연도는 직접 확인해 주세요.</p>
						<p id="import-reportMonth-error" class="form-error" hidden></p>
					</div>
					<div class="form-field form-field--wide">
						<label class="form-label" for="import-note">비고</label>
						<textarea id="import-note" name="note" class="textarea" maxlength="500" rows="2"
							aria-describedby="import-note-error"></textarea>
						<p id="import-note-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="form-actions">
					<button type="submit" id="import-submit" class="button button--primary">분석</button>
					<button type="button" id="import-reset" class="button button--secondary">취소</button>
				</div>
			</form>

			<section id="import-result" class="card" aria-labelledby="import-result-title" hidden>
				<h2 id="import-result-title" class="card__title">분석 결과</h2>
				<div id="import-result-notice" class="alert" role="status" hidden></div>
				<dl class="info-list">
					<dt>업로드 ID</dt>
					<dd id="result-id" class="mono"></dd>
					<dt>파일</dt>
					<dd id="result-file"></dd>
					<dt>기준월</dt>
					<dd id="result-month"></dd>
					<dt>상태</dt>
					<dd id="result-status"></dd>
					<dt>SHA-256</dt>
					<dd id="result-sha256" class="mono cell-wrap"></dd>
				</dl>
				<div id="result-sheets"></div>
				<div id="result-actions" class="form-actions"></div>
			</section>

			<section class="card" aria-labelledby="recent-title">
				<h2 id="recent-title" class="card__title">최근 업로드</h2>
				<div id="recent-state" class="state" hidden></div>
				<div class="table-wrap table-wrap--auto">
					<table class="table" id="recent-table">
						<thead>
							<tr>
								<th scope="col">등록 시각</th>
								<th scope="col">파일</th>
								<th scope="col">기준월</th>
								<th scope="col">상태</th>
								<th scope="col" class="num">크기</th>
								<th scope="col">등록자</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
				</div>
			</section>

			<dialog id="import-confirm-dialog" class="dialog" aria-labelledby="import-confirm-title">
				<div class="dialog__header">
					<h2 id="import-confirm-title" class="dialog__title">같은 파일이 있습니다</h2>
				</div>
				<div class="dialog__body">
					<p id="import-confirm-message"></p>
					<p class="form-hint">기준월을 잘못 고른 것이 아닌지 확인해 주세요. 계속하면 선택한 기준월로 새로 업로드합니다.</p>
				</div>
				<div class="dialog__footer">
					<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
					<button type="button" class="button button--primary" data-confirm="ok">계속 업로드</button>
				</div>
			</dialog>
		</div>
<c:set var="pageScript" value="/js/pages/vuln/advisory-import.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
