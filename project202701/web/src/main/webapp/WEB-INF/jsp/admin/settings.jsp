<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  시스템 설정(SystemSettingsPageController, sub01 시스템 관리, D-039-2). 관리자 전용.
  - 파일 저장 위치: admin-settings.js가 GET/PUT /api/v1/admin/settings/storage로 읽고 쓴다(expectedRevision).
  - 경로는 서버에서 존재·폴더·쓰기 가능 여부를 확인한다. 경로를 바꿔도 이미 올린 파일은 원래 위치에서 읽는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="settings-alert" class="alert" role="alert" hidden></div>

		<form id="storage-form" class="card" novalidate aria-labelledby="storage-title">
			<h2 id="storage-title" class="card__title">파일 저장 위치</h2>
			<p class="form-hint">업로드한 공지 원본 파일을 보관할 서버 폴더입니다. 웹으로 직접 접근할 수 없는 위치를 지정하고, 서버에 폴더를 먼저 만들어 두어야 합니다.</p>
			<dl class="info-list setting-current">
				<dt>현재 값</dt>
				<dd id="storage-current" class="mono cell-wrap"></dd>
				<dt>상태</dt>
				<dd id="storage-usable"></dd>
				<dt>마지막 변경</dt>
				<dd id="storage-updated"></dd>
			</dl>
			<div class="error-summary" hidden></div>
			<div class="form-field form-field--wide">
				<label class="form-label" for="storage-rootPath">저장 위치<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
				<input id="storage-rootPath" name="rootPath" type="text" class="input mono" maxlength="500" required
					autocapitalize="none" spellcheck="false" aria-describedby="storage-rootPath-hint storage-rootPath-error">
				<p id="storage-rootPath-hint" class="form-hint">전체 경로로 입력합니다. 예: D:\project202701-storage. 드라이브 최상위나 웹 애플리케이션 폴더는 쓸 수 없습니다. 바꿔도 이미 올린 파일은 원래 위치에서 그대로 읽습니다.</p>
				<p id="storage-rootPath-error" class="form-error" hidden></p>
			</div>
			<div class="form-actions">
				<button type="submit" id="storage-submit" class="button button--primary">저장</button>
			</div>
		</form>
<c:set var="pageScript" value="/js/pages/admin-settings.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
