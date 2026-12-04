/*
 * sub01 SCR-06 공지 업로드 이력 목록(DEV-01-03).
 * - GET /api/v1/advisory-imports(from, to, reportMonth, status, q, source, page, size, sort). 조건은 URL에 유지한다(뒤로 가기 복원).
 * - 정렬: 등록일·기준월·파일명·적재일 오름/내림(기본 등록일 최신순). 바꾸면 1페이지로 돌아간다.
 * - 실패(FAILED) 업로드는 실패 사유를 상태 옆에 보인다(D-065).
 * - 화면 페이지는 1부터, API는 0부터 센다. 값 검증은 서버가 다시 한다.
 * - 조건 오류(서버 400, 주소의 잘못된 페이지 크기)는 입력 영역과 분리한 오류 상자에 모아 보이고
 *   틀린 칸은 테두리로만 표시한다(입력 줄 배치를 바꾸지 않음).
 * - 파일명을 누르면 상세 화면(수신 행·제외 사유·중복 시도)으로 이동한다.
 * - 서버 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { clear, el, setText } from "../../core/dom.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError } from "../../core/notify.js";
import { PAGE_SIZES, createUrlState } from "../../core/url-state.js";

const FILTER_KEYS = ["from", "to", "reportMonth", "status", "q", "source"];

/* 오류 상자에 쓰는 조건 이름(서버 fieldErrors.field와 같음) */
const FIELD_LABELS = {
	from: "등록일 시작",
	to: "등록일 끝",
	reportMonth: "기준월",
	status: "상태",
	q: "파일명",
	source: "출처",
	page: "페이지",
	size: "페이지 크기",
	sort: "정렬",
};
const DEFAULT_SORT = "createdAt,desc";
/* 서버 WorkbookRejectedException.Reason(실패 사유) 짧은 표시명 */
const FAILURE_LABELS = {
	NOT_XLSX: "XLSX 아님",
	ENCRYPTED: "암호 걸림",
	MACRO_NOT_ALLOWED: "매크로 포함",
	UNREADABLE: "읽을 수 없음",
	EMPTY: "내용 없음",
	TOO_MANY_SHEETS: "시트 수 초과",
	TOO_MANY_ROWS: "행 수 초과",
	TOO_MANY_COLUMNS: "열 수 초과",
	TOO_LARGE: "크기 초과",
	EMPTY_FILE: "빈 파일",
};

const STATUS_LABELS = {
	RECEIVED: "분석 완료",
	MAPPED: "매핑 완료",
	PREVIEWED: "미리보기 완료",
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

const page = document.getElementById("advisory-history-page");

if (page) {
	const urlState = createUrlState(FILTER_KEYS);
	const form = document.getElementById("history-filter");
	const resetButton = document.getElementById("history-filter-reset");
	const sizeSelect = document.getElementById("history-page-size");
	const sortSelect = document.getElementById("history-sort");
	const table = document.getElementById("history-table");
	const tbody = document.getElementById("history-tbody");
	const stateBox = document.getElementById("history-state");
	const countText = document.getElementById("history-result-count");
	const asOfText = document.getElementById("history-result-asof");
	const prevButton = document.getElementById("history-prev");
	const nextButton = document.getElementById("history-next");
	const pageInfo = document.getElementById("history-page-info");
	const queryError = document.getElementById("history-query-error");

	let state = urlState.read();
	let totalPages = 1;
	let requestSeq = 0;

	function fillForm() {
		for (const key of FILTER_KEYS) {
			const input = form.elements.namedItem(key);
			if (input) {
				input.value = state[key] || "";
			}
		}
		sizeSelect.value = String(state.size);
		sortSelect.value = state.sort || DEFAULT_SORT;
		if (sortSelect.value === "") {
			// 주소에 허용하지 않은 정렬이 있으면 선택 상자는 기본값으로 두고 서버 오류로 알린다.
			sortSelect.value = DEFAULT_SORT;
		}
	}

	function readForm() {
		const changes = {};
		for (const key of FILTER_KEYS) {
			const input = form.elements.namedItem(key);
			changes[key] = input ? input.value.trim() : "";
		}
		return changes;
	}

	async function load() {
		const seq = ++requestSeq;
		const urlErrors = invalidUrlValues();
		if (urlErrors.length > 0) {
			showQueryErrors(urlErrors, null);
			return;
		}
		showLoading();
		const query = { page: state.page - 1, size: state.size, sort: state.sort };
		for (const key of FILTER_KEYS) {
			query[key] = state[key];
		}
		try {
			const data = await apiFetch("/api/v1/advisory-imports", { query });
			if (seq !== requestSeq) {
				return;
			}
			totalPages = Math.max(1, Math.ceil(data.total / data.size));
			if (data.items.length === 0 && data.total > 0 && state.page > totalPages) {
				state = urlState.goToPage(state, totalPages);
				load();
				return;
			}
			clearQueryErrors();
			render(data);
		} catch (error) {
			if (seq !== requestSeq) {
				return;
			}
			showError(error);
		}
	}

	function showLoading() {
		clear(tbody);
		table.setAttribute("aria-busy", "true");
		stateBox.hidden = false;
		clear(stateBox).append(el("p", { className: "state__title" }, "불러오는 중입니다."), el("span", { className: "skeleton" }));
		setText(countText, "");
		setText(asOfText, "");
		prevButton.disabled = true;
		nextButton.disabled = true;
	}

	/**
	 * 주소에 직접 넣은 값 중 화면이 조용히 바꾸게 되는 값을 찾는다.
	 * 페이지 크기는 url-state가 기본값으로 바꾸므로 서버까지 가지 않아 여기서 알린다.
	 */
	function invalidUrlValues() {
		const raw = new URLSearchParams(window.location.search).get("size");
		if (raw !== null && raw !== "" && !PAGE_SIZES.includes(Number(raw))) {
			return [{ field: "size", message: "페이지 크기는 20, 50, 100 중 하나입니다." }];
		}
		return [];
	}

	function showError(error) {
		if (error.status === 400) {
			const items = error.fieldErrors.length > 0 ? error.fieldErrors : [{ field: null, message: describeApiError(error) }];
			showQueryErrors(items, error.traceId);
			return;
		}
		clearQueryErrors();
		table.removeAttribute("aria-busy");
		clear(tbody);
		stateBox.hidden = false;
		clear(stateBox);
		const title = "업로드 이력을 불러오지 못했습니다.";
		stateBox.append(el("p", { className: "state__title" }, title), el("p", {}, describeApiError(error)));
		if (error.traceId) {
			stateBox.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
		}
		if (error.status !== 403) {
			stateBox.append(el("div", { className: "form-actions state__actions" },
				el("button", { type: "button", className: "button button--secondary", "data-action": "retry" }, "다시 시도")));
		}
		announce(title);
	}

	/** 조건 오류: 입력 영역 아래 오류 상자에 모으고 틀린 칸은 테두리만 표시한다. 목록은 비운다. */
	function showQueryErrors(items, traceId) {
		clearQueryErrors();
		table.removeAttribute("aria-busy");
		clear(tbody);
		stateBox.hidden = true;
		clear(stateBox);
		setText(countText, "");
		setText(asOfText, "");
		setText(pageInfo, "");
		prevButton.disabled = true;
		nextButton.disabled = true;

		const list = el("ul", {});
		for (const item of items) {
			const input = fieldInput(item.field);
			if (input) {
				input.setAttribute("aria-invalid", "true");
			}
			const label = FIELD_LABELS[item.field];
			list.append(el("li", {}, (label ? label + ": " : "") + item.message));
		}
		queryError.append(el("p", { className: "error-summary__title" }, "조회 조건이 올바르지 않습니다."), list);
		if (traceId) {
			queryError.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
		}
		queryError.append(el("div", { className: "form-actions" },
			el("button", { type: "button", className: "button button--secondary button--small", "data-action": "reset" }, "조건 초기화")));
		queryError.hidden = false;
		queryError.focus();
		announce("조회 조건이 올바르지 않습니다.");
	}

	function clearQueryErrors() {
		for (const input of [...form.querySelectorAll('[aria-invalid="true"]'), sizeSelect, sortSelect]) {
			input.removeAttribute("aria-invalid");
		}
		clear(queryError);
		queryError.hidden = true;
	}

	function fieldInput(field) {
		if (field === "size") {
			return sizeSelect;
		}
		if (field === "sort") {
			return sortSelect;
		}
		return field && FILTER_KEYS.includes(field) ? form.elements.namedItem(field) : null;
	}

	function render(data) {
		table.removeAttribute("aria-busy");
		clear(tbody);
		for (const item of data.items) {
			tbody.append(renderRow(item));
		}
		setText(countText, `총 ${data.total.toLocaleString("ko-KR")}건`);
		setText(asOfText, "(기준 시각 " + formatDateTime(data.asOf, { seconds: true }) + ")");
		setText(pageInfo, `${state.page} / ${totalPages} 페이지`);
		prevButton.disabled = state.page <= 1;
		nextButton.disabled = state.page >= totalPages;
		if (data.items.length === 0) {
			stateBox.hidden = false;
			clear(stateBox);
			const filtered = FILTER_KEYS.some((key) => state[key]);
			stateBox.append(el("p", { className: "state__title" },
				filtered ? "조건에 맞는 업로드가 없습니다." : "업로드한 공지 파일이 없습니다."));
			if (filtered) {
				stateBox.append(el("div", { className: "form-actions state__actions" },
					el("button", { type: "button", className: "button button--secondary", "data-action": "reset" }, "조건 초기화")));
			}
		} else {
			stateBox.hidden = true;
			clear(stateBox);
		}
		announce(`업로드 이력 ${data.total}건을 불러왔습니다.`);
	}

	function renderRow(item) {
		const batch = item.batch;
		const counts = item.counts;
		const detailUrl = contextPath() + "/vuln/advisories/history/" + encodeURIComponent(batch.id);
		const status = STATUS_LABELS[batch.status] || batch.status;
		const countCell = (value) => el("td", { className: "num" }, counts ? String(value) : "-");
		return el("tr", {},
			el("td", {}, formatDateTime(batch.createdAt)),
			el("td", { className: "cell-wrap" }, el("a", { href: detailUrl }, batch.originalFilename || "(파일명 없음)")),
			el("td", {}, batch.reportMonth),
			el("td", {}, el("span", { className: "badge " + (STATUS_BADGE[batch.status] || "") }, status),
				batch.status === "FAILED" && batch.failureReason
					? el("span", { className: "cell-muted" }, " " + (FAILURE_LABELS[batch.failureReason] || batch.failureReason))
					: null),
			countCell(counts && counts.dataRows),
			countCell(counts && counts.received),
			countCell(counts && counts.candidate),
			countCell(counts && counts.excluded),
			el("td", {}, batch.createdBy || ""),
			el("td", {}, item.committedAt ? formatDateTime(item.committedAt) : "-"));
	}

	function resetFilters() {
		state = urlState.reset();
		clearQueryErrors();
		fillForm();
		load();
	}

	form.addEventListener("submit", (event) => {
		event.preventDefault();
		state = urlState.applyFilters(state, readForm());
		load();
	});
	resetButton.addEventListener("click", resetFilters);
	sortSelect.addEventListener("change", () => {
		state = urlState.applyFilters(state, { sort: sortSelect.value === DEFAULT_SORT ? "" : sortSelect.value });
		load();
	});
	sizeSelect.addEventListener("change", () => {
		state = urlState.applyFilters(state, { size: Number.parseInt(sizeSelect.value, 10) });
		load();
	});
	prevButton.addEventListener("click", () => {
		state = urlState.goToPage(state, state.page - 1);
		load();
	});
	nextButton.addEventListener("click", () => {
		state = urlState.goToPage(state, state.page + 1);
		load();
	});
	function onAction(event) {
		const action = event.target.closest("[data-action]")?.getAttribute("data-action");
		if (action === "reset") {
			resetFilters();
		} else if (action === "retry") {
			load();
		}
	}
	stateBox.addEventListener("click", onAction);
	queryError.addEventListener("click", onAction);
	window.addEventListener("popstate", () => {
		state = urlState.read();
		fillForm();
		load();
	});

	fillForm();
	load();
}
