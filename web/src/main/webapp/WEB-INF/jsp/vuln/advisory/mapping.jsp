<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--
  sub01 SCR-03 공지 필드 매핑 및 적재 미리보기(AdvisoryImportPageController, DEV-01-02). 작업자 이상.
  - 단계: 1 파일 확인 → 2 시트·헤더 행 → 3 필드 매핑 → 4 미리보기 → 확정 적재.
  - advisory-mapping.js가 /api/v1/advisory-imports/{id}의 상세·mapping·headers·commit API를 호출한다.
  - 미리보기는 수신 행을 저장하지 않는다. 확정은 미리보기 revision을 확인한다(다른 담당자가 바꾸면 409).
  - 서버·파일 값은 스크립트가 textContent로만 넣는다.
--%>
<!DOCTYPE html>
<html lang="ko">
<head>
<%@ include file="/WEB-INF/jsp/layout/head.jspf" %>
<title><c:out value="${pageTitle}"/> - Project202701</title>
</head>
<%@ include file="/WEB-INF/jsp/layout/app-top.jspf" %>
		<div id="advisory-mapping-page" data-batch-id="<c:out value='${batchId}'/>">
			<p class="page-desc"><a href="<c:url value='/vuln/advisories/import'/>">공지 파일 업로드로</a></p>
			<ol class="steps" aria-label="진행 단계">
				<li id="step-file" class="steps__item">1 파일</li>
				<li id="step-header" class="steps__item">2 시트·헤더 행</li>
				<li id="step-mapping" class="steps__item">3 필드 매핑</li>
				<li id="step-preview" class="steps__item">4 미리보기·적재</li>
			</ol>

			<div id="mapping-alert" class="alert" role="alert" hidden></div>
			<div id="mapping-load-state" class="state">불러오는 중입니다.</div>

			<section id="file-card" class="card" aria-labelledby="file-title" hidden>
				<h2 id="file-title" class="card__title">파일</h2>
				<dl class="info-list">
					<dt>업로드 ID</dt>
					<dd id="file-id" class="mono"></dd>
					<dt>파일</dt>
					<dd id="file-name"></dd>
					<dt>기준월</dt>
					<dd id="file-month"></dd>
					<dt>상태</dt>
					<dd id="file-status"></dd>
					<dt>업로드</dt>
					<dd id="file-uploaded"></dd>
				</dl>
				<div id="file-warnings" class="alert alert--warning" role="status" hidden></div>
			</section>

			<form id="header-form" class="card" novalidate aria-labelledby="header-title" hidden>
				<h2 id="header-title" class="card__title">시트·헤더 행</h2>
				<div class="error-summary" hidden></div>
				<div class="form-grid">
					<div class="form-field">
						<label class="form-label" for="mapping-sheetIndex">시트<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<select id="mapping-sheetIndex" name="sheetIndex" class="select" required aria-describedby="mapping-sheetIndex-error"></select>
						<p id="mapping-sheetIndex-error" class="form-error" hidden></p>
					</div>
					<div class="form-field">
						<label class="form-label" for="mapping-headerRow">헤더 행<span class="required-mark" aria-hidden="true">*</span><span class="visually-hidden">(필수)</span></label>
						<input id="mapping-headerRow" name="headerRow" type="number" class="input" min="1" max="30" required
							aria-describedby="mapping-headerRow-hint mapping-headerRow-error">
						<p id="mapping-headerRow-hint" class="form-hint">분석에서 찾은 후보 행으로 채웁니다. 1~30행 중에서 바꿀 수 있습니다.</p>
						<p id="mapping-headerRow-error" class="form-error" hidden></p>
					</div>
				</div>
				<div class="form-actions">
					<button type="submit" id="header-load" class="button button--secondary">헤더 불러오기</button>
				</div>
			</form>

			<form id="mapping-form" class="card" novalidate aria-labelledby="mapping-title" hidden>
				<h2 id="mapping-title" class="card__title">필드 매핑</h2>
				<p id="mapping-source" class="form-hint"></p>
				<div id="mapping-warnings" class="alert alert--warning" role="status" hidden></div>
				<div class="error-summary" hidden></div>
				<p class="form-hint">원본 열마다 표준 필드를 고릅니다. 제목·내용은 필수이고, 한 열은 한 필드에만 쓸 수 있습니다. 매핑하지 않은 열도 원본으로 보존됩니다.</p>
				<div class="table-wrap table-wrap--auto">
					<table class="table" id="mapping-table">
						<thead>
							<tr>
								<th scope="col">열</th>
								<th scope="col">원본 헤더</th>
								<th scope="col">표준 필드</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
				</div>
				<p id="fieldMap-error" class="form-error" hidden></p>
				<div class="checkbox-field">
					<input id="mapping-saveTemplate" name="saveTemplate" type="checkbox">
					<label for="mapping-saveTemplate">이 매핑을 양식으로 저장(같은 헤더의 다음 파일에 자동 적용)</label>
				</div>
				<div class="form-actions">
					<button type="submit" id="preview-submit" class="button button--primary">미리보기</button>
				</div>
			</form>

			<section id="preview-card" class="card" aria-labelledby="preview-title" hidden>
				<h2 id="preview-title" class="card__title">미리보기</h2>
				<p id="preview-stale" class="alert alert--warning" hidden>매핑을 바꿨습니다. 다시 미리보기를 한 뒤 확정할 수 있습니다.</p>
				<dl class="info-list" id="preview-counts"></dl>
				<div class="filter-bar">
					<div class="form-field">
						<label class="form-label" for="preview-filter">표시</label>
						<select id="preview-filter" class="select">
							<option value="">전체</option>
							<option value="RECEIVED">정상</option>
							<option value="CANDIDATE">후보(제목·내용 중 하나 없음)</option>
							<option value="EXCLUDED">제외</option>
							<option value="WARNING">경고 있음</option>
						</select>
					</div>
				</div>
				<div class="table-wrap">
					<table class="table" id="preview-table">
						<thead>
							<tr>
								<th scope="col" class="num">행</th>
								<th scope="col">상태</th>
								<th scope="col">출처</th>
								<th scope="col">제목</th>
								<th scope="col">내용(앞부분)</th>
								<th scope="col">등록일</th>
								<th scope="col">경고·사유</th>
							</tr>
						</thead>
						<tbody></tbody>
					</table>
				</div>
				<div class="pager">
					<button type="button" id="preview-prev" class="button button--secondary button--small">이전</button>
					<span id="preview-page" class="pager__status"></span>
					<button type="button" id="preview-next" class="button button--secondary button--small">다음</button>
				</div>
				<div class="form-actions">
					<button type="button" id="commit-submit" class="button button--primary" disabled>확정 적재</button>
				</div>
			</section>

			<section id="commit-card" class="card" aria-labelledby="commit-title" hidden>
				<h2 id="commit-title" class="card__title">적재 결과</h2>
				<div id="commit-notice" class="alert alert--info" role="status"></div>
				<dl class="info-list" id="commit-counts"></dl>
				<div id="commit-actions" class="form-actions"></div>
			</section>
		</div>

		<dialog id="commit-confirm-dialog" class="dialog" aria-labelledby="commit-confirm-title">
			<div class="dialog__header">
				<h2 id="commit-confirm-title" class="dialog__title">확정 적재</h2>
			</div>
			<div class="dialog__body">
				<p id="commit-confirm-message"></p>
				<p class="form-hint">적재한 수신 행은 수정·삭제할 수 없습니다. 같은 업로드는 한 번만 적재합니다.</p>
			</div>
			<div class="dialog__footer">
				<button type="button" class="button button--secondary" data-confirm="cancel" data-autofocus>취소</button>
				<button type="button" class="button button--primary" data-confirm="ok">확정 적재</button>
			</div>
		</dialog>
<c:set var="pageScript" value="/js/pages/vuln/advisory-mapping.js"/>
<%@ include file="/WEB-INF/jsp/layout/app-bottom.jspf" %>
</html>
