/*
 * 대상 화면(SCR-07 회사·팀·시스템, SCR-08 자산·제품) 공통 도구. 서버 값은 textContent로만 넣는다.
 * - labels: JSP의 #code-labels(코드 표시 이름)
 * - renderHistory: 변경 이력 표(이전 값 -> 이후 값 중 바뀐 항목만)
 * - createSortablePager: 허용 필드 정렬 머리글, 페이지 크기(20/50/100), 이전·다음
 * - showSaveError: 서버 fieldErrors를 폼에, 나머지는 폼 요약에 보인다
 */

import { readCodeLabels } from "../../core/code-labels.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

export const labels = readCodeLabels();

export function badge(text, kind = "neutral") {
	return el("span", { className: "badge badge--" + kind }, text);
}

export function statusKind(status) {
	switch (status) {
		case "OPERATING":
		case "ACTIVE":
		case "IN_USE":
		case "LINKED":
			return "success";
		case "SUSPENDED":
		case "NOT_USED":
		case "AMBIGUOUS":
		case "UNMAPPED":
			return "warning";
		case "RETIRED":
		case "INACTIVE":
			return "neutral";
		default:
			return "info";
	}
}

/** 선택 목록을 채운다. options: [{value, label}] */
export function fillSelect(select, options, placeholder = null) {
	clear(select);
	if (placeholder !== null) {
		select.append(el("option", { value: "" }, placeholder));
	}
	for (const option of options) {
		select.append(el("option", { value: option.value }, option.label));
	}
}

/** 저장 결과의 경고(비슷한 이름, 다른 시스템의 같은 호스트명, 자동 연결 등)를 알린다. */
export function notifySaved(message, warnings) {
	if (Array.isArray(warnings) && warnings.length > 0) {
		toast(message + " " + warnings.join(" "), "warning");
		announce(message + " 확인할 안내가 있습니다.");
	} else {
		toast(message);
		announce(message);
	}
}

/**
 * 저장 실패 표시. 입력란이 있는 오류는 그 칸에, 없으면 폼 오류 요약에 보인다.
 * @returns {boolean} 409 확인 필요(CONFIRMATION_REQUIRED)면 true
 */
export function showSaveError(form, error) {
	if (error && error.code === "CONFIRMATION_REQUIRED") {
		return true;
	}
	const fieldErrors = error && Array.isArray(error.fieldErrors) ? error.fieldErrors : [];
	if (fieldErrors.length > 0) {
		showFieldErrors(form, fieldErrors);
	} else {
		clearFieldErrors(form);
		const summary = form.querySelector(".error-summary");
		if (summary) {
			summary.append(el("p", { className: "error-summary__title" }, describeApiError(error)));
			summary.hidden = false;
			summary.setAttribute("tabindex", "-1");
			summary.focus();
		} else {
			toast(describeApiError(error), "danger", error && error.traceId);
		}
	}
	return false;
}

function parseJson(text) {
	if (!text) {
		return {};
	}
	try {
		const value = JSON.parse(text);
		return value && typeof value === "object" ? value : {};
	} catch {
		return {};
	}
}

function show(value) {
	if (value === null || value === undefined || value === "") {
		return "-";
	}
	if (Array.isArray(value)) {
		return value.length === 0 ? "-" : value.join(", ");
	}
	if (typeof value === "boolean") {
		return value ? "예" : "아니오";
	}
	return String(value);
}

/** 이력 한 건의 바뀐 항목 요약. 등록·삭제는 그때의 값 전체를 보인다. */
export function describeChange(item) {
	const before = parseJson(item.beforeValue);
	const after = parseJson(item.afterValue);
	const keys = [...new Set([...Object.keys(before), ...Object.keys(after)])];
	const lines = [];
	for (const key of keys) {
		const a = show(before[key]);
		const b = show(after[key]);
		if (a === b) {
			continue;
		}
		const name = labels.label("field", key);
		if (item.beforeValue && item.afterValue) {
			lines.push(`${name}: ${a} -> ${b}`);
		} else {
			lines.push(`${name}: ${item.afterValue ? b : a}`);
		}
	}
	return lines;
}

/** 변경 이력 표를 container에 그린다. */
export function renderHistory(container, items) {
	clear(container);
	if (!items || items.length === 0) {
		container.append(el("p", { className: "form-hint" }, "변경 이력이 없습니다."));
		return;
	}
	const body = el("tbody", {});
	for (const item of items) {
		const lines = describeChange(item);
		const detail = el("td", {});
		for (const line of lines) {
			detail.append(el("div", {}, line));
		}
		if (lines.length === 0) {
			detail.append("-");
		}
		body.append(el("tr", {},
			el("td", { className: "nowrap" }, formatDateTime(item.changedAt)),
			el("td", {}, labels.label("change", item.changeType)),
			el("td", {}, item.source ? labels.label("source", item.source) : "-"),
			el("td", {}, item.changedBy || "-"),
			detail,
			el("td", {}, item.reason || "-")));
	}
	container.append(el("div", { className: "table-wrap table-wrap--auto" },
		el("table", { className: "table" },
			el("thead", {}, el("tr", {},
				el("th", { scope: "col" }, "일시"),
				el("th", { scope: "col" }, "구분"),
				el("th", { scope: "col" }, "출처"),
				el("th", { scope: "col" }, "변경자"),
				el("th", { scope: "col" }, "내용"),
				el("th", { scope: "col" }, "사유"))),
			body)));
	if (items.length >= 50) {
		container.append(el("p", { className: "form-hint" }, "최근 50건만 보입니다."));
	}
}

/**
 * 정렬 머리글과 페이지 이동.
 * @param {{table: HTMLTableElement, sizeSelect: HTMLSelectElement, prev: HTMLButtonElement, next: HTMLButtonElement, info: HTMLElement, onChange: () => void}} spec
 */
export function createSortablePager(spec) {
	const state = { sort: null, desc: true, page: 0, size: 50, pages: 1 };

	function updateHeaders() {
		for (const th of spec.table.querySelectorAll("th[data-sort]")) {
			const active = th.getAttribute("data-sort") === state.sort;
			th.setAttribute("aria-sort", active ? (state.desc ? "descending" : "ascending") : "none");
			const button = th.querySelector(".sort-button");
			let indicator = button.querySelector(".sort-indicator");
			if (!indicator) {
				indicator = el("span", { className: "sort-indicator" });
				button.append(indicator);
			}
			setText(indicator, active ? (state.desc ? "내림차순" : "오름차순") : "");
		}
	}

	spec.table.querySelector("thead").addEventListener("click", (event) => {
		const button = event.target.closest(".sort-button");
		if (!button) {
			return;
		}
		const key = button.closest("th").getAttribute("data-sort");
		state.desc = state.sort === key ? !state.desc : false;
		state.sort = key;
		state.page = 0;
		updateHeaders();
		spec.onChange();
	});
	spec.sizeSelect.addEventListener("change", () => {
		state.size = Number.parseInt(spec.sizeSelect.value, 10) || 50;
		state.page = 0;
		spec.onChange();
	});
	spec.prev.addEventListener("click", () => {
		state.page = Math.max(0, state.page - 1);
		spec.onChange();
	});
	spec.next.addEventListener("click", () => {
		state.page += 1;
		spec.onChange();
	});
	spec.sizeSelect.value = String(state.size);
	updateHeaders();

	return {
		/** API 쿼리 값(sort, page, size). 정렬을 고르지 않으면 서버 기본(최근 변경 순). */
		query() {
			return { sort: state.sort ? `${state.sort},${state.desc ? "desc" : "asc"}` : null, page: state.page, size: state.size };
		},
		reset() {
			state.page = 0;
		},
		loading() {
			spec.prev.disabled = true;
			spec.next.disabled = true;
		},
		loaded(data) {
			state.pages = Math.max(1, Math.ceil(data.total / data.size));
			setText(spec.info, `${state.page + 1} / ${state.pages} 페이지`);
			spec.prev.disabled = state.page <= 0;
			spec.next.disabled = state.page + 1 >= state.pages;
		},
	};
}

/** 정보 목록(dl) 한 줄. */
export function infoRow(term, value) {
	return [el("dt", {}, term), el("dd", {}, value === null || value === undefined || value === "" ? "-" : value)];
}
