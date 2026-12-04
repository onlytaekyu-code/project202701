/*
 * sub01 SCR-03 공지 필드 매핑 및 적재 미리보기(DEV-01-02).
 * - 시트·헤더 행을 고르면 헤더 열과 제안 매핑을 불러온다(저장한 양식 > 이전 미리보기 매핑 > 헤더 이름 별칭).
 * - 미리보기(PUT .../mapping)는 수신 행을 저장하지 않고 건수와 행별 결과만 보여 준다. 응답 revision으로 확정한다.
 * - 매핑을 바꾸면 미리보기가 오래된 것이 되어 확정 버튼을 잠근다(다시 미리보기 필요).
 * - 확정(POST .../commit)은 미리보기 revision과 요청 키를 보낸다. 409는 원인별로 안내한다(TC-17).
 * - 확정 후에는 추출 검토(이 업로드로 좁힌 목록)와 업로드 상세로 이동할 수 있다.
 * - 숨김 열은 헤더 옆에 표시하고, 미리보기에서 숨김 행·매핑한 숨김 열 값은 경고로 보인다(D-066).
 * - 외부 링크·외부 데이터 연결이 있는 파일은 파일 정보 아래에 안내한다(D-066).
 * - 같은 이름의 헤더가 여러 열이거나 한 필드에 맞는 열이 여럿이면 서버 경고를 보이고 그 필드는 자동으로 고르지 않는다(D-065).
 * - 매핑을 바꾸고 미리보기 전이면(또는 미리보기 후 확정 전이면) 페이지를 떠나기 전에 확인한다.
 * - 서버·파일 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath, newRequestKey } from "../../core/api.js";
import { confirmDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

const PAGE_SIZE = 50;

/* 서버 AdvisoryField(sub01 §4.1)와 같은 이름·표시명·순서 */
const FIELDS = [
	["tenant_name", "기관명"],
	["registered_at", "등록일"],
	["source", "출처"],
	["title", "제목 (필수)"],
	["content", "내용 (필수)"],
	["required_action", "조치 필요사항"],
	["remark", "비고"],
	["action_detail", "조치 내용"],
	["action_due_date", "조치 예정일"],
	["completed_at", "조치일"],
];
const WORKBOOK_WARNINGS = {
	EXTERNAL_LINKS: "다른 통합 문서를 참조하는 외부 링크나 외부 데이터 연결이 있는 파일입니다. 서버는 수식을 계산하거나 연결을 열지 않으므로 외부에 접속하지 않고, 파일에 저장된 값을 그대로 씁니다. 값이 최신인지 원본에서 확인해 주세요.",
};
const STATUS_LABELS = {
	RECEIVED: "분석 완료",
	MAPPED: "매핑 완료",
	PREVIEWED: "미리보기 완료",
	COMMITTED: "적재 완료",
	FAILED: "실패",
	DUPLICATE: "중복",
};
const ROW_STATUS = {
	RECEIVED: ["정상", "badge--success"],
	CANDIDATE: ["후보", "badge--warning"],
	EXCLUDED: ["제외", "badge--neutral"],
};
const REASON_LABELS = {
	REPEATED_HEADER: "반복 헤더",
	NO_TITLE_CONTENT: "제목·내용 없음",
	SOURCE_MISSING: "출처 없음",
	TITLE_MISSING: "제목 없음",
	CONTENT_MISSING: "내용 없음",
	REGISTERED_AT_UNPARSED: "등록일 해석 실패(원문 보존)",
	ACTION_DUE_DATE_UNPARSED: "조치 예정일 해석 실패(원문 보존)",
	COMPLETED_AT_UNPARSED: "조치일 해석 실패(원문 보존)",
	FORMULA_IN_CORE_FIELD: "출처·제목·내용이 수식 셀",
	MERGED_VALUE: "병합 셀 값 사용",
	FORMULA_NO_CACHED_VALUE: "수식 결과가 저장되지 않은 셀(값 없음으로 처리)",
	HIDDEN_ROW: "숨김 행",
	HIDDEN_COLUMN: "숨김 열 값 사용",
};

const page = document.getElementById("advisory-mapping-page");
const batchId = page.dataset.batchId;
const apiBase = `/api/v1/advisory-imports/${encodeURIComponent(batchId)}`;

const alertBox = document.getElementById("mapping-alert");
const loadState = document.getElementById("mapping-load-state");
const fileCard = document.getElementById("file-card");
const headerForm = document.getElementById("header-form");
const sheetSelect = document.getElementById("mapping-sheetIndex");
const headerRowInput = document.getElementById("mapping-headerRow");
const headerLoadButton = document.getElementById("header-load");
const mappingForm = document.getElementById("mapping-form");
const mappingBody = document.querySelector("#mapping-table tbody");
const mappingSource = document.getElementById("mapping-source");
const saveTemplateInput = document.getElementById("mapping-saveTemplate");
const previewButton = document.getElementById("preview-submit");
const previewCard = document.getElementById("preview-card");
const previewStale = document.getElementById("preview-stale");
const previewFilter = document.getElementById("preview-filter");
const previewBody = document.querySelector("#preview-table tbody");
const previewPage = document.getElementById("preview-page");
const prevButton = document.getElementById("preview-prev");
const nextButton = document.getElementById("preview-next");
const commitButton = document.getElementById("commit-submit");
const commitCard = document.getElementById("commit-card");
const commitDialog = document.getElementById("commit-confirm-dialog");
const mappingWarnings = document.getElementById("mapping-warnings");

let sheets = [];
let revision = null;
let loadedHeader = null;
let preview = null;
let previewFresh = false;
let commitKey = null;
let pageIndex = 0;
/* 매핑을 바꿨거나 미리보기를 확정하지 않은 상태(떠나기 전 확인) */
let dirty = false;

window.addEventListener("beforeunload", (event) => {
	if (dirty) {
		event.preventDefault();
	}
});

/* ------------------------------------------------------------------ 공통 */

function showAlert(message, kind, traceId) {
	alertBox.className = "alert alert--" + kind;
	clear(alertBox);
	alertBox.append(el("p", {}, message));
	if (traceId) {
		alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
	}
	alertBox.hidden = false;
}

function hideAlert() {
	alertBox.hidden = true;
	clear(alertBox);
}

function setStep(current) {
	const order = ["step-file", "step-header", "step-mapping", "step-preview"];
	const index = order.indexOf(current);
	order.forEach((id, i) => {
		const item = document.getElementById(id);
		item.classList.toggle("is-current", i === index);
		item.classList.toggle("is-done", i < index);
		if (i === index) {
			item.setAttribute("aria-current", "step");
		} else {
			item.removeAttribute("aria-current");
		}
	});
}

function conflictMessage(error) {
	if (error.code === "REVISION_CONFLICT") {
		return "다른 담당자가 이 업로드의 매핑을 먼저 바꿨습니다. 화면을 새로 고쳐 최신 상태를 확인해 주세요.";
	}
	if (error.code === "STATE_CONFLICT") {
		return "이미 적재되었거나 지금 상태에서는 처리할 수 없습니다. 화면을 새로 고쳐 상태를 확인해 주세요.";
	}
	return describeApiError(error);
}

function handleError(error, form) {
	if (error.status === 400 && error.fieldErrors.length > 0 && form) {
		showFieldErrors(form, error.fieldErrors);
		return;
	}
	if (error.status === 409) {
		showAlert(conflictMessage(error), "warning", error.traceId);
		return;
	}
	if (error.status === 404) {
		showAlert("업로드 기록을 찾을 수 없습니다.", "danger", error.traceId);
		return;
	}
	showAlert(describeApiError(error), "danger", error.traceId);
}

/* ------------------------------------------------------------------ 불러오기 */

async function init() {
	try {
		const [detail, state] = await Promise.all([apiFetch(apiBase), apiFetch(apiBase + "/mapping")]);
		loadState.hidden = true;
		renderFile(detail.batch);
		renderWorkbookWarnings(detail.warnings || []);
		revision = state.revision;
		sheets = detail.sheets || [];
		const status = detail.batch.status;
		if (status === "DUPLICATE") {
			showDuplicate(detail.duplicateOf);
			return;
		}
		if (status === "COMMITTED") {
			renderCommitted(state.counts, state.committedAt, null);
			setStep("step-preview");
			return;
		}
		if (status === "FAILED") {
			showAlert("처리에 실패한 업로드입니다. 파일을 다시 올려 주세요.", "warning");
			return;
		}
		renderSheetOptions(state);
		headerForm.hidden = false;
		setStep("step-header");
		saveTemplateInput.checked = Boolean(state.saveTemplate);
		if (state.sheetIndex !== null && state.sheetIndex !== undefined) {
			await loadHeaders();
		}
	} catch (error) {
		loadState.hidden = true;
		handleError(error, null);
	}
}

function renderFile(batch) {
	setText(document.getElementById("file-id"), batch.id);
	setText(document.getElementById("file-name"), batch.originalFilename);
	setText(document.getElementById("file-month"), batch.reportMonth);
	setText(document.getElementById("file-status"), STATUS_LABELS[batch.status] || batch.status);
	setText(document.getElementById("file-uploaded"), `${formatDateTime(batch.createdAt)} · ${batch.createdBy}`);
	fileCard.hidden = false;
}

function renderWorkbookWarnings(warnings) {
	const box = document.getElementById("file-warnings");
	clear(box);
	box.hidden = warnings.length === 0;
	for (const code of warnings) {
		box.append(el("p", {}, WORKBOOK_WARNINGS[code] || code));
	}
}

function showDuplicate(original) {
	const message = "중복으로 기록된 업로드라 매핑할 수 없습니다. 원래 업로드에서 진행해 주세요.";
	showAlert(message, "warning");
	if (original) {
		alertBox.append(el("p", {}, el("a", {
			href: `${contextPath()}/vuln/advisories/import/${encodeURIComponent(original.id)}/mapping`,
		}, `원래 업로드(${original.originalFilename})로 이동`)));
	}
}

function bestHeaderRow(sheet) {
	const candidate = sheet && sheet.headerCandidates && sheet.headerCandidates[0];
	return candidate ? candidate.rowNumber : 1;
}

function renderSheetOptions(state) {
	clear(sheetSelect);
	let defaultIndex = 0;
	let mostRows = -1;
	for (const sheet of sheets) {
		const label = `시트 ${sheet.index + 1}: ${sheet.name}${sheet.hidden ? " (숨김)" : ""} - 값 있는 행 ${sheet.rowCount}개`;
		sheetSelect.append(el("option", { value: String(sheet.index) }, label));
		if (!sheet.hidden && sheet.rowCount > mostRows) {
			mostRows = sheet.rowCount;
			defaultIndex = sheet.index;
		}
	}
	const hasState = state.sheetIndex !== null && state.sheetIndex !== undefined;
	sheetSelect.value = String(hasState ? state.sheetIndex : defaultIndex);
	headerRowInput.value = String(hasState ? state.headerRow : bestHeaderRow(sheets[Number(sheetSelect.value)]));
}

sheetSelect.addEventListener("change", () => {
	headerRowInput.value = String(bestHeaderRow(sheets.find((s) => s.index === Number(sheetSelect.value))));
	markStale();
});
headerRowInput.addEventListener("input", markStale);

headerForm.addEventListener("submit", (event) => {
	event.preventDefault();
	withBusyButton(headerLoadButton, loadHeaders);
});

async function loadHeaders() {
	hideAlert();
	clearFieldErrors(headerForm);
	const headerRow = Number(headerRowInput.value);
	if (!Number.isInteger(headerRow) || headerRow < 1 || headerRow > 30) {
		showFieldErrors(headerForm, [{ field: "headerRow", message: "헤더 행은 1~30 사이로 지정해 주세요." }]);
		return;
	}
	try {
		loadedHeader = await apiFetch(apiBase + "/headers", {
			query: { sheetIndex: sheetSelect.value, headerRow },
		});
		renderMapping(loadedHeader);
		mappingForm.hidden = false;
		setStep("step-mapping");
		announce("헤더를 불러왔습니다. 표준 필드를 확인해 주세요.");
	} catch (error) {
		handleError(error, headerForm);
	}
}

/* ------------------------------------------------------------------ 매핑 */

function renderMapping(header) {
	clear(mappingBody);
	const byColumn = {};
	for (const [field, column] of Object.entries(header.suggested || {})) {
		byColumn[column] = field;
	}
	for (const column of header.columns) {
		const select = el("select", {
			className: "select mapping-select",
			"aria-label": `${column.letter}열 표준 필드`,
			"data-column": String(column.column),
		}, el("option", { value: "" }, "(매핑 안 함)"),
		...FIELDS.map(([key, label]) => el("option", { value: key }, label)));
		select.value = byColumn[column.column] || "";
		select.addEventListener("change", () => onFieldChange(select));
		mappingBody.append(el("tr", {},
			el("td", { className: "mono" }, column.letter),
			el("td", { className: "cell-wrap" }, column.text || "(빈 헤더)",
				column.hidden ? el("span", { className: "badge badge--warning" }, "숨김 열") : null),
			el("td", {}, select)));
	}
	renderHeaderWarnings(header.warnings || []);
	if (header.template) {
		setText(mappingSource, `저장한 양식(버전 ${header.template.version})의 매핑을 불러왔습니다. 확인 후 미리보기를 하세요.`);
	} else {
		setText(mappingSource, "헤더 이름으로 표준 필드를 제안했습니다. 맞는지 확인하고 필요하면 바꿔 주세요.");
	}
	setText(document.getElementById("mapping-title"),
		`필드 매핑 - ${header.sheetName}, ${header.headerRow}행 (아래 값 있는 행 ${header.dataRows}개)`);
}

function renderHeaderWarnings(warnings) {
	clear(mappingWarnings);
	mappingWarnings.hidden = warnings.length === 0;
	if (warnings.length === 0) {
		return;
	}
	mappingWarnings.append(el("p", {}, "헤더를 확인해 주세요."));
	mappingWarnings.append(el("ul", {}, ...warnings.map((warning) => el("li", {}, warning.message))));
}

/** 한 표준 필드는 한 열에만: 다른 열에서 같은 필드를 고르면 그쪽 선택을 지운다. */
function onFieldChange(changed) {
	if (changed.value) {
		for (const select of mappingBody.querySelectorAll("select")) {
			if (select !== changed && select.value === changed.value) {
				select.value = "";
			}
		}
	}
	markStale();
}

saveTemplateInput.addEventListener("change", markStale);

function currentFieldMap() {
	const map = {};
	for (const select of mappingBody.querySelectorAll("select")) {
		if (select.value) {
			map[select.value] = Number(select.dataset.column);
		}
	}
	return map;
}

function markStale() {
	if (!mappingForm.hidden) {
		dirty = true;
	}
	if (preview) {
		previewFresh = false;
		previewStale.hidden = false;
		commitButton.disabled = true;
	}
}

mappingForm.addEventListener("submit", (event) => {
	event.preventDefault();
	withBusyButton(previewButton, async () => {
		hideAlert();
		clearFieldErrors(mappingForm);
		const fieldMap = currentFieldMap();
		const missing = [["title", "제목"], ["content", "내용"]].filter(([key]) => !fieldMap[key]);
		if (missing.length > 0) {
			showFieldErrors(mappingForm, missing.map(([key, label]) => ({
				field: "fieldMap." + key, message: `${label} 열을 지정해 주세요.`,
			})));
			return;
		}
		try {
			preview = await apiFetch(apiBase + "/mapping", {
				method: "PUT",
				body: {
					sheetIndex: Number(sheetSelect.value),
					headerRow: Number(headerRowInput.value),
					fieldMap,
					saveTemplate: saveTemplateInput.checked,
					expectedRevision: revision,
				},
				timeoutMs: 120000,
			});
			revision = preview.revision;
			previewFresh = true;
			// 미리보기 매핑은 서버에 저장됐다. 확정 전에 떠나면 다시 확인한다.
			dirty = true;
			commitKey = newRequestKey();
			pageIndex = 0;
			renderPreview();
			setStep("step-preview");
			announce("미리보기를 만들었습니다.");
		} catch (error) {
			handleError(error, mappingForm);
		}
	});
});

/* ------------------------------------------------------------------ 미리보기 */

function countItems(counts) {
	const items = [
		["값 있는 행", counts.dataRows],
		["정상(제목·내용 있음)", counts.received],
		["후보(제목·내용 중 하나 없음)", counts.candidate],
		["제외", `${counts.excluded} (반복 헤더 ${counts.repeatedHeader}, 제목·내용 없음 ${counts.noTitleContent})`],
		["빈 행(적재 안 함)", counts.emptyRows],
		["경고 있는 행", counts.withWarnings],
	];
	if (!counts.sourceMapped) {
		items.push(["출처", "출처 열을 매핑하지 않았습니다"]);
	}
	for (const [code, count] of Object.entries(counts.warningCounts || {})) {
		items.push([`경고: ${REASON_LABELS[code] || code}`, count]);
	}
	return items;
}

function renderCounts(container, counts) {
	clear(container);
	for (const [label, value] of countItems(counts)) {
		container.append(el("dt", {}, label), el("dd", {}, String(value)));
	}
}

function filteredRows() {
	const filter = previewFilter.value;
	return preview.rows.filter((row) => {
		if (!filter) {
			return true;
		}
		if (filter === "WARNING") {
			return row.warnings.length > 0;
		}
		return row.status === filter;
	});
}

function renderPreview() {
	renderCounts(document.getElementById("preview-counts"), preview.counts);
	previewStale.hidden = previewFresh;
	commitButton.disabled = !previewFresh || preview.counts.received + preview.counts.candidate === 0;
	renderPreviewRows();
	previewCard.hidden = false;
}

function renderPreviewRows() {
	const rows = filteredRows();
	const pages = Math.max(1, Math.ceil(rows.length / PAGE_SIZE));
	pageIndex = Math.min(pageIndex, pages - 1);
	clear(previewBody);
	if (rows.length === 0) {
		previewBody.append(el("tr", {}, el("td", { colspan: "7", className: "cell-muted" }, "표시할 행이 없습니다.")));
	}
	for (const row of rows.slice(pageIndex * PAGE_SIZE, (pageIndex + 1) * PAGE_SIZE)) {
		const [label, badge] = ROW_STATUS[row.status] || [row.status, "badge--neutral"];
		const notes = [];
		if (row.exclusionReason) {
			notes.push(REASON_LABELS[row.exclusionReason] || row.exclusionReason);
		}
		for (const warning of row.warnings) {
			notes.push(REASON_LABELS[warning] || warning);
		}
		previewBody.append(el("tr", {},
			el("td", { className: "num" }, String(row.rowNumber)),
			el("td", {}, el("span", { className: "badge " + badge }, label)),
			el("td", { className: "cell-wrap" }, row.source || ""),
			el("td", { className: "cell-wrap" }, row.title || ""),
			el("td", { className: "cell-wrap" }, row.content || ""),
			el("td", {}, row.registered || ""),
			el("td", { className: "cell-wrap" }, notes.join(", "))));
	}
	setText(previewPage, `${rows.length}행 중 ${pageIndex + 1}/${pages}쪽`);
	prevButton.disabled = pageIndex === 0;
	nextButton.disabled = pageIndex >= pages - 1;
}

previewFilter.addEventListener("change", () => {
	pageIndex = 0;
	renderPreviewRows();
});
prevButton.addEventListener("click", () => {
	pageIndex -= 1;
	renderPreviewRows();
});
nextButton.addEventListener("click", () => {
	pageIndex += 1;
	renderPreviewRows();
});

/* ------------------------------------------------------------------ 확정 */

commitButton.addEventListener("click", () => {
	withBusyButton(commitButton, async () => {
		if (!previewFresh) {
			return;
		}
		const counts = preview.counts;
		setText(document.getElementById("commit-confirm-message"),
			`정상 ${counts.received}행, 후보 ${counts.candidate}행, 제외 ${counts.excluded}행을 수신 행으로 적재합니다.`);
		if (!(await confirmDialog(commitDialog))) {
			return;
		}
		hideAlert();
		try {
			const result = await apiFetch(apiBase + "/commit", {
				method: "POST",
				body: { expectedRevision: revision, requestKey: commitKey },
				timeoutMs: 120000,
			});
			dirty = false;
			renderCommitted(result.counts, result.committedAt, result);
			toast(result.replayed ? "이미 적재된 결과입니다." : "확정 적재를 마쳤습니다.");
			announce("확정 적재를 마쳤습니다.");
		} catch (error) {
			handleError(error, null);
			if (error.status === 409) {
				previewFresh = false;
				commitButton.disabled = true;
			}
		}
	});
});

function renderCommitted(counts, committedAt, result) {
	headerForm.hidden = true;
	mappingForm.hidden = true;
	previewCard.hidden = true;
	setText(document.getElementById("file-status"), STATUS_LABELS.COMMITTED);
	const notice = document.getElementById("commit-notice");
	const parts = [`적재 완료: ${committedAt ? formatDateTime(committedAt) : ""}`];
	if (result) {
		parts.push(`수신 행 ${result.receiptRows}개 저장`);
		if (result.mappingVersion) {
			parts.push(`양식 버전 ${result.mappingVersion}`);
		}
	}
	setText(notice, parts.join(" · ") + ". 추출 검토 화면에서 이 업로드의 공지로 취약점 정보를 추출할 수 있습니다.");
	if (counts) {
		renderCounts(document.getElementById("commit-counts"), counts);
	}
	const actions = clear(document.getElementById("commit-actions"));
	actions.append(
		el("a", {
			className: "button button--primary",
			href: `${contextPath()}/vuln/advisories/review?batchId=${encodeURIComponent(batchId)}`,
		}, "추출 검토로 이동"),
		el("a", {
			className: "button button--secondary",
			href: `${contextPath()}/vuln/advisories/history/${encodeURIComponent(batchId)}`,
		}, "업로드 상세 보기"));
	commitCard.hidden = false;
	commitCard.setAttribute("tabindex", "-1");
	commitCard.focus();
}

init();
