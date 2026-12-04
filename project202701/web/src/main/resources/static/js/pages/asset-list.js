/*
 * UI-02 자산 목록.
 * - 서버 필터·정렬·페이지(GET /api/v1/assets). 조건은 URL 쿼리로 유지하고 뒤로 가기·상세 복귀 때 복원한다.
 * - 필터·정렬·페이지가 바뀌면 선택을 비운다(숨겨진 선택 실행 방지). 선택은 현재 페이지의 불변 ID 기준이다.
 * - 비활성화(A06): 선택 자산마다 그 행의 revision으로 요청하고 결과를 건별로 보인다. 서버가 권한·revision·진행 작업을 다시 확인한다.
 * - 서버·사용자 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath, newRequestKey } from "../core/api.js";
import { readCodeLabels } from "../core/code-labels.js";
import { closeDialog, openDialog } from "../core/dialog.js";
import { clear, el, setText } from "../core/dom.js";
import { formatDateTime } from "../core/format.js";
import { withBusyButton } from "../core/form.js";
import { announce, describeApiError, toast } from "../core/notify.js";
import { createSelection } from "../core/selection.js";
import { createUrlState, PAGE_SIZES } from "../core/url-state.js";

const FILTERS = [
	{ key: "q", label: "자산명/IP", group: null },
	{ key: "osFamily", label: "OS군", group: "osFamily" },
	{ key: "env", label: "환경", group: "env" },
	{ key: "owner", label: "담당자", group: null },
	{ key: "criticality", label: "중요도", group: "criticality" },
	{ key: "active", label: "활성", group: "active" },
	{ key: "collectionStatus", label: "수집 상태", group: "collectionStatus" },
	{ key: "lastSuccess", label: "마지막 성공", group: "lastSuccess" },
];
const FILTER_KEYS = FILTERS.map((filter) => filter.key);
const DEFAULT_SORT = "NAME";

const STATUS_BADGE = {
	NEVER: "badge--neutral",
	SUCCESS: "badge--success",
	PARTIAL_SUCCESS: "badge--warning",
	FAILED: "badge--danger",
	TIMEOUT: "badge--danger",
	ABANDONED: "badge--danger",
	CANCELLED: "badge--neutral",
};

const page = document.getElementById("asset-list-page");
if (page) {
	init();
}

function init() {
	const canOperate = page.getAttribute("data-can-operate") === "true";
	const labels = readCodeLabels();
	const urlState = createUrlState([...FILTER_KEYS, "direction"]);
	const filterForm = document.getElementById("asset-filter");
	const chips = document.getElementById("asset-filter-chips");
	const tbody = document.getElementById("asset-tbody");
	const table = document.getElementById("asset-table");
	const stateBox = document.getElementById("asset-state");
	const countText = document.getElementById("asset-result-count");
	const asOfText = document.getElementById("asset-result-asof");
	const pageSize = document.getElementById("asset-page-size");
	const prevButton = document.getElementById("asset-prev");
	const nextButton = document.getElementById("asset-next");
	const pageInfo = document.getElementById("asset-page-info");
	const selectAll = document.getElementById("asset-select-all");
	const selectionInfo = document.getElementById("asset-selection-info");
	const deactivateButton = document.getElementById("asset-deactivate");
	const deactivateReasonText = document.getElementById("asset-deactivate-reason");

	let state = readState();
	let currentItems = [];
	let totalPages = 1;
	let requestSeq = 0;

	const selection = createSelection(updateSelectionUi);

	/** URL 상태를 읽고 정렬 키·방향 표기를 맞춘다(주소창에 소문자로 입력해도 머리글 표시가 맞게). */
	function readState() {
		const next = urlState.read();
		if (next.sort) {
			next.sort = next.sort.toUpperCase();
		}
		if (next.direction) {
			next.direction = next.direction.toLowerCase();
		}
		return next;
	}

	// ---------------------------------------------------------------- 조회

	async function load() {
		const seq = ++requestSeq;
		selection.clear();
		showLoading();
		const query = { sort: state.sort || DEFAULT_SORT, direction: state.direction || "asc", page: state.page - 1, size: state.size };
		for (const key of FILTER_KEYS) {
			query[key] = state[key];
		}
		try {
			const data = await apiFetch("/api/v1/assets", { query });
			if (seq !== requestSeq) {
				return;
			}
			totalPages = Math.max(1, Math.ceil(data.total / data.size));
			if (data.items.length === 0 && data.total > 0 && state.page > totalPages) {
				// 다른 사용자의 변경 등으로 현재 페이지가 범위를 벗어났으면 마지막 페이지로 이동한다.
				state = urlState.goToPage(state, totalPages);
				load();
				return;
			}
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

	function showError(error) {
		table.removeAttribute("aria-busy");
		clear(tbody);
		stateBox.hidden = false;
		clear(stateBox);
		const title = error.status === 400 ? "검색 조건이 올바르지 않습니다." : "자산 목록을 불러오지 못했습니다.";
		stateBox.append(el("p", { className: "state__title" }, title), el("p", {}, describeApiError(error)));
		if (error.traceId) {
			stateBox.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
		}
		const actions = el("div", { className: "form-actions state__actions" });
		if (error.status === 400) {
			actions.append(el("button", { type: "button", className: "button button--secondary", "data-action": "reset" }, "조건 초기화"));
		} else if (error.status !== 403) {
			actions.append(el("button", { type: "button", className: "button button--secondary", "data-action": "retry" }, "다시 시도"));
		}
		stateBox.append(actions);
		announce(title);
	}

	function render(data) {
		table.removeAttribute("aria-busy");
		currentItems = data.items;
		clear(tbody);
		for (const item of data.items) {
			tbody.append(renderRow(item));
		}
		setText(countText, `총 ${data.total.toLocaleString("ko-KR")}건`);
		setText(asOfText, "(기준 시각 " + formatDateTime(data.asOf, { seconds: true }) + ")");
		setText(pageInfo, `${state.page} / ${totalPages} 페이지`);
		prevButton.disabled = state.page <= 1;
		nextButton.disabled = state.page >= totalPages;
		updateSortHeaders();
		renderChips();
		if (data.items.length === 0) {
			showEmpty();
		} else {
			stateBox.hidden = true;
			clear(stateBox);
		}
		if (selectAll) {
			selectAll.checked = false;
			selectAll.disabled = data.items.length === 0;
		}
		announce(`자산 ${data.total}건을 불러왔습니다.`);
	}

	function showEmpty() {
		stateBox.hidden = false;
		clear(stateBox);
		const filtered = FILTER_KEYS.some((key) => state[key]);
		if (filtered) {
			stateBox.append(
				el("p", { className: "state__title" }, "조건에 맞는 자산이 없습니다."),
				el("p", {}, "검색 조건을 바꾸거나 초기화해 보세요."),
				el("div", { className: "form-actions state__actions" },
					el("button", { type: "button", className: "button button--secondary", "data-action": "reset" }, "조건 초기화")));
		} else {
			const actions = el("div", { className: "form-actions state__actions" });
			if (canOperate) {
				actions.append(el("a", { className: "button button--primary", href: contextPath() + "/assets/new" }, "자산 등록"));
			}
			stateBox.append(
				el("p", { className: "state__title" }, "등록된 자산이 없습니다."),
				el("p", {}, canOperate ? "자산 등록 버튼으로 첫 자산을 등록하세요." : "작업자가 자산을 등록하면 이 목록에 표시됩니다."),
				actions);
		}
	}

	function renderRow(item) {
		const row = el("tr", { "data-id": item.id });
		if (canOperate) {
			const checkbox = el("input", { type: "checkbox", "aria-label": item.name + " 선택" });
			checkbox.addEventListener("change", () => {
				selection.toggle(item.id, checkbox.checked);
				row.classList.toggle("is-selected", checkbox.checked);
			});
			row.append(el("td", { className: "col-check" }, checkbox));
		}
		const detailHref = contextPath() + "/assets/" + encodeURIComponent(item.id) + "?back=" + encodeURIComponent(window.location.search);
		row.append(
			el("td", {}, el("a", { href: detailHref }, item.name)),
			el("td", { className: "mono" }, item.address),
			el("td", {}, labels.label("osFamily", item.osFamily)),
			el("td", {}, labels.label("env", item.env)),
			el("td", { className: item.ownerName ? null : "cell-muted" }, item.ownerName || "지정 안 함"),
			el("td", { className: item.criticality ? null : "cell-muted" }, labels.label("criticality", item.criticality, "지정 안 함")),
			el("td", {}, el("span", { className: "badge " + (item.active ? "badge--success" : "badge--neutral") },
				labels.label("active", String(item.active)))),
			el("td", { className: item.lastSuccessAt ? null : "cell-muted" }, item.lastSuccessAt ? formatDateTime(item.lastSuccessAt) : "성공 이력 없음"),
			el("td", {}, el("span", { className: "badge " + (STATUS_BADGE[item.collectionStatus] || "badge--neutral") },
				labels.label("collectionStatus", item.collectionStatus))),
		);
		return row;
	}

	// ---------------------------------------------------------------- 정렬·필터·페이지

	function updateSortHeaders() {
		const sort = state.sort || DEFAULT_SORT;
		const direction = state.direction === "desc" ? "descending" : "ascending";
		for (const th of table.querySelectorAll("th[data-sort]")) {
			const button = th.querySelector(".sort-button");
			const active = th.getAttribute("data-sort") === sort;
			th.setAttribute("aria-sort", active ? direction : "none");
			let indicator = button.querySelector(".sort-indicator");
			if (!indicator) {
				indicator = el("span", { className: "sort-indicator" });
				button.append(indicator);
			}
			setText(indicator, active ? (direction === "ascending" ? "오름차순" : "내림차순") : "");
		}
	}

	table.querySelector("thead").addEventListener("click", (event) => {
		const button = event.target.closest(".sort-button");
		if (!button) {
			return;
		}
		const key = button.closest("th").getAttribute("data-sort");
		const sameKey = (state.sort || DEFAULT_SORT) === key;
		const direction = sameKey && state.direction !== "desc" ? "desc" : "asc";
		state = urlState.applyFilters(state, { sort: key, direction });
		load();
	});

	function syncFilterForm() {
		for (const key of FILTER_KEYS) {
			const field = filterForm.elements.namedItem(key);
			if (field) {
				field.value = state[key] || "";
			}
		}
		pageSize.value = String(PAGE_SIZES.includes(state.size) ? state.size : 50);
	}

	function renderChips() {
		clear(chips);
		for (const filter of FILTERS) {
			const value = state[filter.key];
			if (!value) {
				continue;
			}
			const text = filter.label + ": " + (filter.group ? labels.label(filter.group, value) : value);
			const remove = el("button", { type: "button", className: "chip__remove", "aria-label": filter.label + " 조건 해제", "data-key": filter.key }, "해제");
			chips.append(el("li", { className: "chip" }, el("span", {}, text), remove));
		}
	}

	chips.addEventListener("click", (event) => {
		const button = event.target.closest("[data-key]");
		if (!button) {
			return;
		}
		state = urlState.applyFilters(state, { [button.getAttribute("data-key")]: "" });
		syncFilterForm();
		load();
	});

	filterForm.addEventListener("submit", (event) => {
		event.preventDefault();
		const changes = {};
		for (const key of FILTER_KEYS) {
			const field = filterForm.elements.namedItem(key);
			changes[key] = field ? field.value.trim() : "";
		}
		state = urlState.applyFilters(state, changes);
		load();
	});

	function resetFilters() {
		state = urlState.reset();
		syncFilterForm();
		load();
	}

	document.getElementById("asset-filter-reset").addEventListener("click", resetFilters);

	stateBox.addEventListener("click", (event) => {
		const action = event.target.closest("[data-action]")?.getAttribute("data-action");
		if (action === "reset") {
			resetFilters();
		} else if (action === "retry") {
			load();
		}
	});

	pageSize.addEventListener("change", () => {
		state = urlState.applyFilters(state, { size: Number.parseInt(pageSize.value, 10) });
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

	window.addEventListener("popstate", () => {
		state = readState();
		syncFilterForm();
		load();
	});

	// ---------------------------------------------------------------- 선택·비활성화

	function updateSelectionUi(count) {
		if (!canOperate) {
			return;
		}
		for (const row of tbody.querySelectorAll("tr[data-id]")) {
			const selected = selection.has(row.getAttribute("data-id"));
			row.classList.toggle("is-selected", selected);
			const checkbox = row.querySelector('input[type="checkbox"]');
			if (checkbox) {
				checkbox.checked = selected;
			}
		}
		if (selectAll) {
			selectAll.checked = count > 0 && count === currentItems.length;
			selectAll.indeterminate = count > 0 && count < currentItems.length;
		}
		selectionInfo.hidden = count === 0;
		setText(selectionInfo, count > 0 ? `현재 페이지에서 ${count}건 선택됨` : "");
		if (deactivateButton) {
			deactivateButton.disabled = count === 0;
			setText(deactivateReasonText, count === 0 ? "비활성화할 자산을 선택하세요." : "");
		}
	}

	if (selectAll) {
		selectAll.addEventListener("change", () => {
			for (const item of currentItems) {
				selection.toggle(item.id, selectAll.checked);
			}
		});
	}

	if (canOperate && deactivateButton) {
		setupDeactivation();
	}

	function setupDeactivation() {
		const dialog = document.getElementById("asset-deactivate-dialog");
		const form = document.getElementById("asset-deactivate-form");
		const summary = document.getElementById("asset-deactivate-summary");
		const targetsList = document.getElementById("asset-deactivate-targets");
		const reasonInput = document.getElementById("asset-deactivate-reason-input");
		const reasonError = document.getElementById("asset-deactivate-reason-input-error");
		const resultBox = document.getElementById("asset-deactivate-result");
		const submitButton = document.getElementById("asset-deactivate-submit");
		let targets = [];
		let processed = false;

		deactivateButton.addEventListener("click", () => {
			const selectedIds = new Set(selection.ids());
			const selectedItems = currentItems.filter((item) => selectedIds.has(item.id));
			targets = selectedItems.filter((item) => item.active);
			const skipped = selectedItems.length - targets.length;
			processed = false;
			clear(targetsList);
			for (const item of targets) {
				targetsList.append(el("li", {}, item.name + " (" + item.address + ")"));
			}
			setText(summary, `선택한 자산 ${targets.length}건을 비활성화합니다.` + (skipped > 0 ? ` 이미 비활성인 ${skipped}건은 제외합니다.` : ""));
			reasonInput.value = "";
			reasonInput.removeAttribute("aria-invalid");
			reasonError.hidden = true;
			resultBox.hidden = true;
			clear(resultBox);
			submitButton.disabled = targets.length === 0;
			reasonInput.disabled = targets.length === 0;
			openDialog(dialog, {
				initialFocus: reasonInput,
				onClose: () => {
					if (processed) {
						load();
					}
				},
			});
		});

		dialog.querySelector("[data-dialog-cancel]").addEventListener("click", () => closeDialog(dialog));

		form.addEventListener("submit", (event) => {
			event.preventDefault();
			const reason = reasonInput.value.trim();
			if (!reason) {
				reasonInput.setAttribute("aria-invalid", "true");
				setText(reasonError, "비활성 사유를 입력하세요.");
				reasonError.hidden = false;
				reasonInput.focus();
				return;
			}
			reasonInput.removeAttribute("aria-invalid");
			reasonError.hidden = true;
			withBusyButton(submitButton, async () => {
				const failures = [];
				let succeeded = 0;
				for (const item of targets) {
					try {
						await apiFetch(`/api/v1/assets/${encodeURIComponent(item.id)}/deactivation`, {
							method: "POST",
							body: { requestKey: newRequestKey(), expectedRevision: item.revision, reason },
						});
						succeeded++;
					} catch (error) {
						failures.push({ item, error });
					}
				}
				processed = true;
				showDeactivationResult(succeeded, failures);
			}).then(() => {
				// 처리 후에는 같은 대상으로 다시 보내지 않게 잠근다. 닫으면 목록을 다시 읽는다.
				submitButton.disabled = true;
				reasonInput.disabled = true;
			});
		});

		function showDeactivationResult(succeeded, failures) {
			clear(resultBox);
			resultBox.hidden = false;
			resultBox.className = "alert " + (failures.length === 0 ? "alert--info" : "alert--warning");
			resultBox.append(el("p", {}, `비활성화 완료 ${succeeded}건, 실패 ${failures.length}건`));
			if (failures.length > 0) {
				const list = el("ul", {});
				for (const { item, error } of failures) {
					list.append(el("li", {}, item.name + ": " + describeApiError(error) + (error.traceId ? " (trace ID: " + error.traceId + ")" : "")));
				}
				resultBox.append(list);
			}
			if (succeeded > 0) {
				toast(`자산 ${succeeded}건을 비활성화했습니다.`);
			}
			announce(`비활성화 완료 ${succeeded}건, 실패 ${failures.length}건`);
		}
	}

	// ---------------------------------------------------------------- 시작

	syncFilterForm();
	load();
}
