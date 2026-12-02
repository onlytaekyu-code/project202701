/*
 * sub01 SCR-02 공지 파일 업로드(DEV-01-01).
 * - 파일을 고르면 파일명에서 월을 찾아 기준월 후보를 채운다. 연도는 파일명에 없을 수 있으므로 사용자가 확인한다(sub01 §1.4).
 * - 분석: POST /api/v1/advisory-imports(multipart). 요청 키는 입력(파일·기준월·비고)이 같은 동안 재사용해
 *   응답을 못 받고 다시 보내도 1건만 기록된다(D-027). 성공하면 양식을 비운다.
 * - 같은 파일·같은 기준월이면 서버가 중복으로 기록하고 원래 업로드를 알려 준다(D-039-3).
 * - 409 CONFIRMATION_REQUIRED(같은 파일이 다른 기준월로만 있음)는 확인 대화상자 후 confirmOtherMonth=true로 다시 보낸다.
 * - 분석이 끝난 업로드는 필드 매핑 화면(SCR-03, DEV-01-02)으로 이동할 수 있다(결과 영역 버튼, 최근 업로드 파일명 링크).
 * - 서버·파일 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath, newRequestKey } from "../../core/api.js";
import { confirmDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

const UPLOAD_TIMEOUT_MS = 120000;
const RECENT_LIMIT = 10;
/* 매핑 화면으로 갈 수 있는 상태(중복·실패는 매핑하지 않음) */
const MAPPABLE = new Set(["RECEIVED", "MAPPED", "PREVIEWED", "COMMITTED"]);

const STATUS_LABELS = {
	RECEIVED: "분석 완료",
	MAPPED: "매핑 완료",
	PREVIEWED: "미리보기",
	COMMITTED: "적재 완료",
	FAILED: "실패",
	DUPLICATE: "중복",
};
const STATUS_BADGE = {
	RECEIVED: "badge--info",
	MAPPED: "badge--info",
	PREVIEWED: "badge--info",
	COMMITTED: "badge--success",
	FAILED: "badge--danger",
	DUPLICATE: "badge--warning",
};
/* 서버 AdvisoryField(sub01 §4.1 표준 필드)와 같은 이름·표시명 */
const FIELD_LABELS = {
	tenant_name: "기관명",
	registered_at: "등록일",
	source: "출처",
	title: "제목",
	content: "내용",
	required_action: "조치 필요사항",
	remark: "비고",
	action_detail: "조치 내용",
	action_due_date: "조치 예정일",
	completed_at: "조치일",
};

const page = document.getElementById("advisory-import-page");
const form = document.getElementById("import-form");
const fileInput = document.getElementById("import-file");
const monthInput = document.getElementById("import-reportMonth");
const monthHint = document.getElementById("import-reportMonth-hint");
const noteInput = document.getElementById("import-note");
const submitButton = document.getElementById("import-submit");
const resetButton = document.getElementById("import-reset");
const alertBox = document.getElementById("import-alert");
const resultSection = document.getElementById("import-result");
const resultNotice = document.getElementById("import-result-notice");
const confirmDialogEl = document.getElementById("import-confirm-dialog");
const confirmMessage = document.getElementById("import-confirm-message");
const recentBody = document.querySelector("#recent-table tbody");
const recentState = document.getElementById("recent-state");

const maxBytes = Number(page.dataset.maxUploadMb || "20") * 1024 * 1024;
const defaultMonthHint = monthHint.textContent;

let autoFilledMonth = null;
let requestKey = null;
let requestFingerprint = null;

/* ------------------------------------------------------------------ 기준월 후보 */

/** 파일명에서 기준월 후보. "2026년 5월", "2026-05", "(5월)" 등. 연도가 없으면 올해로 채우고 확인을 요청한다. */
function guessMonth(filename) {
	const name = filename.normalize("NFKC");
	const full = name.match(/(20\d{2})\s*[년.\-_/ ]?\s*(\d{1,2})\s*월/) || name.match(/(20\d{2})[.\-_](\d{1,2})(?!\d)/);
	if (full) {
		return toMonth(Number(full[1]), Number(full[2]), true);
	}
	const monthOnly = name.match(/(?:^|[^\d])(\d{1,2})\s*월/);
	if (monthOnly) {
		return toMonth(new Date().getFullYear(), Number(monthOnly[1]), false);
	}
	return null;
}

function toMonth(year, month, hasYear) {
	if (month < 1 || month > 12) {
		return null;
	}
	return { value: `${year}-${String(month).padStart(2, "0")}`, hasYear };
}

fileInput.addEventListener("change", () => {
	const file = fileInput.files && fileInput.files[0];
	setText(monthHint, defaultMonthHint);
	if (!file) {
		return;
	}
	const guess = guessMonth(file.name);
	if (guess && (!monthInput.value || monthInput.value === autoFilledMonth)) {
		monthInput.value = guess.value;
		autoFilledMonth = guess.value;
		setText(monthHint, guess.hasYear
			? `파일명에서 기준월 ${guess.value}을(를) 찾아 채웠습니다. 맞는지 확인해 주세요.`
			: `파일명에 연도가 없어 올해(${guess.value.slice(0, 4)}년)로 채웠습니다. 연도를 꼭 확인해 주세요.`);
	}
});

/* ------------------------------------------------------------------ 업로드 */

function currentFingerprint(file) {
	return [file.name, file.size, file.lastModified, monthInput.value, noteInput.value.trim()].join("\u0001");
}

function clientErrors(file) {
	const errors = [];
	if (!file) {
		errors.push({ field: "file", message: "파일을 선택해 주세요." });
	} else if (!file.name.toLowerCase().endsWith(".xlsx")) {
		errors.push({ field: "file", message: "XLSX 파일만 올릴 수 있습니다." });
	} else if (file.size > maxBytes) {
		errors.push({ field: "file", message: `파일이 너무 큽니다(최대 ${page.dataset.maxUploadMb}MB).` });
	} else if (file.size === 0) {
		errors.push({ field: "file", message: "빈 파일입니다." });
	}
	if (!/^\d{4}-(0[1-9]|1[0-2])$/.test(monthInput.value)) {
		errors.push({ field: "reportMonth", message: "기준월을 선택해 주세요." });
	}
	return errors;
}

function hideAlert() {
	alertBox.hidden = true;
	alertBox.className = "alert";
	clear(alertBox);
}

function showAlert(message, kind, traceId) {
	alertBox.className = "alert alert--" + kind;
	clear(alertBox);
	alertBox.append(el("p", {}, message));
	if (traceId) {
		alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
	}
	alertBox.hidden = false;
}

async function send(file, confirmOtherMonth) {
	const body = new FormData();
	body.append("file", file);
	body.append("reportMonth", monthInput.value);
	body.append("note", noteInput.value);
	body.append("requestKey", requestKey);
	body.append("confirmOtherMonth", confirmOtherMonth ? "true" : "false");
	return apiFetch("/api/v1/advisory-imports", { method: "POST", body, timeoutMs: UPLOAD_TIMEOUT_MS });
}

async function upload(file) {
	const fingerprint = currentFingerprint(file);
	if (fingerprint !== requestFingerprint) {
		requestFingerprint = fingerprint;
		requestKey = newRequestKey();
	}
	try {
		return await send(file, false);
	} catch (error) {
		if (error.status !== 409 || error.code !== "CONFIRMATION_REQUIRED") {
			throw error;
		}
		const reason = error.fieldErrors.find((item) => item.field === "reportMonth");
		setText(confirmMessage, reason ? reason.message : error.message);
		if (!(await confirmDialog(confirmDialogEl))) {
			announce("업로드를 취소했습니다.");
			return null;
		}
		return send(file, true);
	}
}

form.addEventListener("submit", (event) => {
	event.preventDefault();
	withBusyButton(submitButton, async () => {
		hideAlert();
		clearFieldErrors(form);
		const file = fileInput.files && fileInput.files[0];
		const errors = clientErrors(file);
		if (errors.length > 0) {
			showFieldErrors(form, errors);
			return;
		}
		try {
			const result = await upload(file);
			if (!result) {
				return;
			}
			renderResult(result);
			resetForm(false);
			loadRecent();
		} catch (error) {
			handleError(error);
		}
	});
});

function handleError(error) {
	if (error.status === 400 && error.fieldErrors.length > 0) {
		showFieldErrors(form, error.fieldErrors);
		return;
	}
	if (error.code === "STORAGE_UNAVAILABLE") {
		showAlert(error.message, "danger", error.traceId);
		return;
	}
	if (error.status === 413) {
		showFieldErrors(form, [{ field: "file", message: `파일이 너무 큽니다(최대 ${page.dataset.maxUploadMb}MB).` }]);
		return;
	}
	showAlert(describeApiError(error), "danger", error.traceId);
}

function resetForm(hideResult) {
	form.reset();
	clearFieldErrors(form);
	setText(monthHint, defaultMonthHint);
	autoFilledMonth = null;
	requestKey = null;
	requestFingerprint = null;
	if (hideResult) {
		resultSection.hidden = true;
		hideAlert();
	}
}

resetButton.addEventListener("click", () => resetForm(true));

/* ------------------------------------------------------------------ 결과 표시 */

function statusBadge(status) {
	return el("span", { className: "badge " + (STATUS_BADGE[status] || "badge--neutral") }, STATUS_LABELS[status] || status);
}

function mappingPath(id) {
	return `${contextPath()}/vuln/advisories/import/${encodeURIComponent(id)}/mapping`;
}

function formatSize(bytes) {
	if (bytes >= 1024 * 1024) {
		return (bytes / (1024 * 1024)).toFixed(1) + " MB";
	}
	if (bytes >= 1024) {
		return Math.ceil(bytes / 1024) + " KB";
	}
	return bytes + " B";
}

function renderResult(result) {
	const batch = result.batch;
	setText(document.getElementById("result-id"), batch.id);
	setText(document.getElementById("result-file"), `${batch.originalFilename} (${formatSize(batch.fileSize)})`);
	setText(document.getElementById("result-month"), batch.reportMonth);
	clear(document.getElementById("result-status")).append(statusBadge(batch.status));
	setText(document.getElementById("result-sha256"), batch.fileSha256);

	clear(resultNotice);
	resultNotice.hidden = true;
	if (batch.status === "DUPLICATE") {
		const original = result.duplicateOf;
		resultNotice.className = "alert alert--warning";
		resultNotice.append(el("p", {}, "같은 파일이 이 기준월로 이미 업로드되어 있어 다시 적재하지 않고 중복으로 기록했습니다."));
		if (original) {
			resultNotice.append(el("p", {},
				`원래 업로드: ${original.originalFilename}, ${formatDateTime(original.createdAt)}, ${original.createdBy}, ID ${original.id}`));
		}
		resultNotice.hidden = false;
	} else if (result.replayed) {
		resultNotice.className = "alert alert--info";
		resultNotice.append(el("p", {}, "같은 요청이 이미 처리되어 이전 결과를 표시합니다."));
		resultNotice.hidden = false;
	}

	renderSheets(result.sheets || []);
	const actions = document.getElementById("result-actions");
	clear(actions);
	if (MAPPABLE.has(batch.status)) {
		actions.append(el("a", { className: "button button--primary", href: mappingPath(batch.id) },
			batch.status === "COMMITTED" ? "적재 결과 보기" : "필드 매핑으로 이동"));
	}
	resultSection.hidden = false;
	resultSection.setAttribute("tabindex", "-1");
	resultSection.focus();
	const message = batch.status === "DUPLICATE" ? "중복 업로드로 기록했습니다." : "업로드와 분석을 마쳤습니다.";
	toast(message, batch.status === "DUPLICATE" ? "warning" : "success");
	announce(message);
}

function renderSheets(sheets) {
	const container = clear(document.getElementById("result-sheets"));
	if (sheets.length === 0) {
		return;
	}
	container.append(el("p", { className: "form-hint" },
		"시트별 헤더 후보입니다. 필드 매핑과 적재(다음 단계)에서 시트와 헤더 행을 최종 선택합니다."));
	for (const sheet of sheets) {
		const title = `시트 ${sheet.index + 1}: ${sheet.name}` + (sheet.hidden ? " (숨김)" : "");
		container.append(el("h3", { className: "card__subtitle" }, title));
		container.append(el("p", { className: "form-hint" },
			`값이 있는 행 ${sheet.rowCount.toLocaleString("ko-KR")}개, 열 ${sheet.columnCount}개`));
		if (!sheet.headerCandidates || sheet.headerCandidates.length === 0) {
			container.append(el("p", { className: "cell-muted" }, "위쪽 30행에서 헤더 후보를 찾지 못했습니다."));
			continue;
		}
		const rows = sheet.headerCandidates.map((candidate, order) => el("tr", {},
			el("td", { className: "num" }, String(order + 1)),
			el("td", { className: "num" }, String(candidate.rowNumber)),
			el("td", { className: "num" }, String(candidate.matchedFields)),
			el("td", { className: "cell-wrap" }, ...headerCells(candidate.cells))));
		container.append(el("div", { className: "table-wrap table-wrap--auto" },
			el("table", { className: "table" },
				el("caption", { className: "visually-hidden" }, title + " 헤더 후보"),
				el("thead", {}, el("tr", {},
					el("th", { scope: "col", className: "num" }, "순위"),
					el("th", { scope: "col", className: "num" }, "행"),
					el("th", { scope: "col", className: "num" }, "표준 필드 일치"),
					el("th", { scope: "col" }, "헤더 값"))),
				el("tbody", {}, ...rows))));
	}
}

function headerCells(cells) {
	const nodes = [];
	for (const cell of cells) {
		const label = cell.field ? FIELD_LABELS[cell.field] || cell.field : null;
		nodes.push(el("span", { className: "chip" + (label ? " chip--matched" : "") },
			cell.text, label ? ` → ${label}` : null));
	}
	return nodes;
}

/* ------------------------------------------------------------------ 최근 업로드 */

async function loadRecent() {
	recentState.hidden = true;
	try {
		const items = await apiFetch("/api/v1/advisory-imports/recent", { query: { limit: RECENT_LIMIT } });
		clear(recentBody);
		if (!items || items.length === 0) {
			recentState.className = "state";
			setText(recentState, "아직 업로드한 파일이 없습니다. 위에서 공지 파일을 올려 주세요.");
			recentState.hidden = false;
			return;
		}
		for (const item of items) {
			recentBody.append(el("tr", {},
				el("td", {}, formatDateTime(item.createdAt)),
				el("td", { className: "cell-wrap" }, MAPPABLE.has(item.status)
					? el("a", { href: mappingPath(item.id) }, item.originalFilename) : item.originalFilename),
				el("td", {}, item.reportMonth),
				el("td", {}, statusBadge(item.status)),
				el("td", { className: "num" }, formatSize(item.fileSize)),
				el("td", {}, item.createdBy)));
		}
	} catch (error) {
		clear(recentBody);
		recentState.className = "state state--error";
		setText(recentState, "최근 업로드를 불러오지 못했습니다. " + describeApiError(error));
		recentState.hidden = false;
	}
}

loadRecent();
