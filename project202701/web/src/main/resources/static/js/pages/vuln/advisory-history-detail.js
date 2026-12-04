/*
 * sub01 SCR-06 공지 업로드 상세(DEV-01-03).
 * - GET .../{id}/summary: 업로드 기록, 건수, 원래 업로드(중복 기록이면), 같은 파일의 중복 시도.
 * - GET .../{id}/receipts?filter=&page=&size=: 수신 행(정상·후보·제외·경고). 적재한 업로드만 행이 있다.
 * - 원본 내려받기(작업자 이상): fetch로 받아 저장한다. 오류(파일 없음·변경됨)는 화면에 안내한다.
 * - 서버 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { clear, el, setText } from "../../core/dom.js";
import { withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

const RECEIPT_PAGE_SIZE = 50;
const XLSX_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
const DOWNLOAD_TIMEOUT_MS = 120000;
const MAPPABLE = new Set(["RECEIVED", "MAPPED", "PREVIEWED", "COMMITTED"]);

const STATUS_LABELS = {
	RECEIVED: "분석 완료",
	MAPPED: "매핑 완료",
	PREVIEWED: "미리보기 완료",
	COMMITTED: "적재 완료",
	FAILED: "실패",
	DUPLICATE: "중복",
};
const RECEIPT_LABELS = { RECEIVED: "정상", CANDIDATE: "후보", EXCLUDED: "제외" };
const RECEIPT_BADGE = { RECEIVED: "badge--success", CANDIDATE: "badge--warning", EXCLUDED: "badge--neutral" };
/* 서버 ReceiptClassifier의 제외 사유·경고 코드 */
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
};

const page = document.getElementById("advisory-history-detail-page");

if (page) {
	const batchId = page.getAttribute("data-batch-id");
	const canOperate = page.getAttribute("data-can-operate") === "true";
	const basePath = "/api/v1/advisory-imports/" + encodeURIComponent(batchId);

	const alertBox = document.getElementById("detail-alert");
	const loadState = document.getElementById("detail-load-state");
	const detailCard = document.getElementById("detail-card");
	const countsList = document.getElementById("detail-counts");
	const actions = document.getElementById("detail-actions");
	const duplicateCard = document.getElementById("duplicate-card");
	const duplicateOriginal = document.getElementById("duplicate-original");
	const duplicateBody = document.querySelector("#duplicate-table tbody");
	const receiptCard = document.getElementById("receipt-card");
	const receiptFilter = document.getElementById("receipt-filter");
	const receiptTable = document.getElementById("receipt-table");
	const receiptBody = receiptTable.querySelector("tbody");
	const receiptState = document.getElementById("receipt-state");
	const receiptCount = document.getElementById("receipt-result-count");
	const receiptPrev = document.getElementById("receipt-prev");
	const receiptNext = document.getElementById("receipt-next");
	const receiptPageInfo = document.getElementById("receipt-page-info");

	let detail = null;
	let receiptPage = 0;
	let receiptTotalPages = 1;
	let receiptSeq = 0;

	function showAlert(message, traceId) {
		clear(alertBox).append(el("p", {}, message));
		if (traceId) {
			alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
		}
		alertBox.className = "alert alert--danger";
		alertBox.hidden = false;
	}

	async function loadDetail() {
		try {
			detail = await apiFetch(basePath + "/summary");
		} catch (error) {
			clear(loadState).append(
				el("p", { className: "state__title" },
					error.status === 404 ? "업로드 기록을 찾을 수 없습니다." : "업로드 정보를 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
			if (error.traceId) {
				loadState.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
			}
			announce("업로드 정보를 불러오지 못했습니다.");
			return;
		}
		loadState.hidden = true;
		renderDetail();
		renderDuplicates();
		if (detail.batch.status === "COMMITTED") {
			receiptCard.hidden = false;
			loadReceipts();
		}
	}

	function renderDetail() {
		const batch = detail.batch;
		setText(document.getElementById("detail-id"), batch.id);
		setText(document.getElementById("detail-file"),
			`${batch.originalFilename || "(파일명 없음)"} (${batch.fileSize.toLocaleString("ko-KR")} 바이트)`);
		setText(document.getElementById("detail-month"), batch.reportMonth);
		setText(document.getElementById("detail-status"), STATUS_LABELS[batch.status] || batch.status);
		setText(document.getElementById("detail-created"), `${formatDateTime(batch.createdAt)} ${batch.createdBy || ""}`);
		setText(document.getElementById("detail-sha256"), batch.fileSha256);
		setText(document.getElementById("detail-sheet"),
			detail.sheetName ? `${detail.sheetName} / ${detail.headerRow}행` : "-");
		setText(document.getElementById("detail-template"), detail.mappingVersion ? `v${detail.mappingVersion}` : "-");
		setText(document.getElementById("detail-committed"), detail.committedAt ? formatDateTime(detail.committedAt) : "-");
		setText(document.getElementById("detail-note"), batch.note || "-");

		clear(countsList);
		const counts = detail.counts;
		if (counts) {
			for (const [name, value] of countItems(counts)) {
				countsList.append(el("dt", {}, name), el("dd", {}, String(value)));
			}
		}

		clear(actions);
		if (canOperate && detail.fileAvailable) {
			const button = el("button", { type: "button", className: "button button--secondary" }, "원본 내려받기");
			button.addEventListener("click", () => withBusyButton(button, download));
			actions.append(button);
		}
		if (canOperate && batch.status === "COMMITTED") {
			actions.append(el("a", {
				className: "button button--primary",
				href: contextPath() + "/vuln/advisories/review?batchId=" + encodeURIComponent(batch.id),
			}, "추출 검토"));
		}
		if (canOperate && MAPPABLE.has(batch.status)) {
			actions.append(el("a", {
				className: "button button--secondary",
				href: contextPath() + "/vuln/advisories/import/" + encodeURIComponent(batch.id) + "/mapping",
			}, batch.status === "COMMITTED" ? "매핑 기록 보기" : "매핑 계속"));
		}
		detailCard.hidden = false;
	}

	function renderDuplicates() {
		const original = detail.duplicateOf;
		const duplicates = detail.duplicates || [];
		if (!original && duplicates.length === 0) {
			return;
		}
		duplicateCard.hidden = false;
		if (original) {
			duplicateOriginal.hidden = false;
			clear(duplicateOriginal).append("이 기록은 이미 업로드한 파일의 중복 시도입니다. 원래 업로드: ",
				el("a", { href: contextPath() + "/vuln/advisories/history/" + encodeURIComponent(original.id) },
					`${original.originalFilename || original.id} (${original.reportMonth}, ${formatDateTime(original.createdAt)})`));
		}
		clear(duplicateBody);
		if (duplicates.length === 0) {
			duplicateBody.closest(".table-wrap").hidden = true;
			return;
		}
		for (const item of duplicates) {
			duplicateBody.append(el("tr", {},
				el("td", {}, formatDateTime(item.createdAt)),
				el("td", { className: "cell-wrap" }, item.originalFilename || ""),
				el("td", {}, item.reportMonth),
				el("td", {}, item.createdBy || "")));
		}
	}

	async function loadReceipts() {
		const seq = ++receiptSeq;
		clear(receiptBody);
		receiptTable.setAttribute("aria-busy", "true");
		receiptState.hidden = false;
		clear(receiptState).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		receiptPrev.disabled = true;
		receiptNext.disabled = true;
		try {
			const data = await apiFetch(basePath + "/receipts", {
				query: { filter: receiptFilter.value, page: receiptPage, size: RECEIPT_PAGE_SIZE },
			});
			if (seq !== receiptSeq) {
				return;
			}
			receiptTable.removeAttribute("aria-busy");
			receiptTotalPages = Math.max(1, Math.ceil(data.total / data.size));
			for (const row of data.items) {
				receiptBody.append(renderReceipt(row));
			}
			setText(receiptCount, `총 ${data.total.toLocaleString("ko-KR")}행`);
			setText(receiptPageInfo, `${receiptPage + 1} / ${receiptTotalPages} 페이지`);
			receiptPrev.disabled = receiptPage <= 0;
			receiptNext.disabled = receiptPage + 1 >= receiptTotalPages;
			if (data.items.length === 0) {
				clear(receiptState).append(el("p", { className: "state__title" }, "해당하는 수신 행이 없습니다."));
			} else {
				receiptState.hidden = true;
				clear(receiptState);
			}
		} catch (error) {
			if (seq !== receiptSeq) {
				return;
			}
			receiptTable.removeAttribute("aria-busy");
			clear(receiptState).append(
				el("p", { className: "state__title" }, "수신 행을 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
			if (error.traceId) {
				receiptState.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
			}
		}
	}

	function renderReceipt(row) {
		const notes = [];
		if (row.exclusionReason) {
			notes.push(REASON_LABELS[row.exclusionReason] || row.exclusionReason);
		}
		for (const warning of row.warnings || []) {
			notes.push(REASON_LABELS[warning] || warning);
		}
		return el("tr", {},
			el("td", { className: "num" }, String(row.rowNumber)),
			el("td", {}, el("span", { className: "badge " + (RECEIPT_BADGE[row.status] || "") },
				RECEIPT_LABELS[row.status] || row.status)),
			el("td", { className: "cell-wrap" }, row.source || ""),
			el("td", { className: "cell-wrap" }, row.title || ""),
			el("td", { className: "cell-wrap" }, row.content || ""),
			el("td", {}, row.registered || ""),
			el("td", { className: "cell-wrap" }, notes.join(", ")));
	}

	async function download() {
		alertBox.hidden = true;
		try {
			const blob = await apiFetch(basePath + "/file", { accept: XLSX_TYPE, timeoutMs: DOWNLOAD_TIMEOUT_MS });
			const url = URL.createObjectURL(blob);
			// blob: 주소는 이 화면이 만든 값이라 el()의 같은 출처 경로 규칙 대신 직접 만든다.
			const link = document.createElement("a");
			link.href = url;
			link.download = detail.batch.originalFilename || `advisory-${detail.batch.reportMonth}.xlsx`;
			document.body.append(link);
			link.click();
			link.remove();
			window.setTimeout(() => URL.revokeObjectURL(url), 10000);
			toast("원본 파일을 내려받았습니다.");
		} catch (error) {
			let message = describeApiError(error);
			if (error.status === 503) {
				message = "저장된 원본 파일을 찾거나 읽을 수 없습니다. 관리자에게 저장 위치를 확인해 달라고 요청하세요.";
			} else if (error.status === 409) {
				message = "저장된 원본 파일이 업로드 때와 다릅니다(SHA-256 불일치). 관리자에게 알려 주세요.";
			}
			showAlert(message, error.traceId);
			announce("원본 파일을 내려받지 못했습니다.");
		}
	}

	receiptFilter.addEventListener("change", () => {
		receiptPage = 0;
		loadReceipts();
	});
	receiptPrev.addEventListener("click", () => {
		receiptPage = Math.max(0, receiptPage - 1);
		loadReceipts();
	});
	receiptNext.addEventListener("click", () => {
		receiptPage += 1;
		loadReceipts();
	});

	loadDetail();
}

function countItems(counts) {
	const items = [
		["값 있는 행", counts.dataRows],
		["정상(제목·내용 있음)", counts.received],
		["후보(제목·내용 중 하나 없음)", counts.candidate],
		["제외", `${counts.excluded} (반복 헤더 ${counts.repeatedHeader}, 제목·내용 없음 ${counts.noTitleContent})`],
		["빈 행(적재 안 함)", counts.emptyRows],
		["경고 있는 행", counts.withWarnings],
	];
	for (const [code, count] of Object.entries(counts.warningCounts || {})) {
		items.push([`경고: ${REASON_LABELS[code] || code}`, count]);
	}
	return items;
}
