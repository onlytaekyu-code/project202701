/*
 * 관리자 화면(취약점 설정, 요청 목록) 공통 도구. 서버 값은 textContent로만 넣는다.
 * - createPagedTable: 페이지가 있는 목록(#<key>-table tbody, [data-state-for=key], [data-pager-for=key])
 * - createPicker: 표준 제품 검색 선택기(GET /api/v1/products, 사용 중 제품만)
 * - askText: 한 줄 입력 대화상자(#text-dialog)
 */

import { apiFetch } from "../../core/api.js";
import { closeDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { withBusyButton } from "../../core/form.js";
import { describeApiError } from "../../core/notify.js";

/**
 * 페이지가 있는 목록.
 * @param {{key: string, path: string, query: () => object, render: (item: object) => HTMLElement, empty: string, onLoaded?: (data: object) => void}} spec
 * @param {(error: object) => string} describeError 오류 문구
 */
export function createPagedTable(spec, describeError) {
	const body = document.querySelector(`#${spec.key}-table tbody`);
	const stateBox = document.querySelector(`[data-state-for="${spec.key}"]`);
	const pager = document.querySelector(`[data-pager-for="${spec.key}"]`);
	const prev = el("button", { type: "button", className: "button button--secondary button--small" }, "이전");
	const info = el("span", {});
	const next = el("button", { type: "button", className: "button button--secondary button--small" }, "다음");
	pager.append(prev, info, next);
	let pageNo = 0;
	let seq = 0;

	async function load(reset = false) {
		if (reset) {
			pageNo = 0;
		}
		const current = ++seq;
		clear(body);
		stateBox.hidden = false;
		clear(stateBox).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		prev.disabled = true;
		next.disabled = true;
		try {
			const data = await apiFetch(spec.path, { query: { ...spec.query(), page: pageNo, size: 50 } });
			if (current !== seq) {
				return;
			}
			const pages = Math.max(1, Math.ceil(data.total / data.size));
			for (const item of data.items) {
				body.append(spec.render(item));
			}
			stateBox.hidden = data.items.length > 0;
			clear(stateBox);
			if (data.items.length === 0) {
				stateBox.append(el("p", { className: "state__title" }, spec.empty));
			}
			setText(info, `${pageNo + 1} / ${pages} 페이지 · 총 ${data.total.toLocaleString("ko-KR")}건`);
			prev.disabled = pageNo <= 0;
			next.disabled = pageNo + 1 >= pages;
			if (spec.onLoaded) {
				spec.onLoaded(data);
			}
		} catch (error) {
			if (current !== seq) {
				return;
			}
			clear(stateBox).append(el("p", { className: "state__title" }, "불러오지 못했습니다."), el("p", {}, describeError(error)));
		}
	}

	prev.addEventListener("click", () => {
		pageNo = Math.max(0, pageNo - 1);
		load();
	});
	next.addEventListener("click", () => {
		pageNo += 1;
		load();
	});
	return { load };
}

/** 표준 제품 검색 선택기(작업자 검색 API, 사용 중 제품만). */
export function createPicker({ input, button, results, current, hidden }) {
	async function search() {
		clear(results);
		const q = input.value.trim();
		if (q === "") {
			results.hidden = true;
			return;
		}
		try {
			const items = await apiFetch("/api/v1/products", { query: { q } });
			results.hidden = false;
			if (items.length === 0) {
				results.append(el("li", { className: "form-hint" }, "맞는 표준 제품이 없습니다."));
			}
			for (const item of items) {
				const label = `${item.vendorName} ${item.productName}`;
				results.append(el("li", {}, el("button", { type: "button", className: "link-button", "data-pick": item.id, "data-label": label }, label)));
			}
		} catch (error) {
			results.hidden = false;
			results.append(el("li", { className: "form-error" }, describeApiError(error)));
		}
	}
	button.addEventListener("click", () => withBusyButton(button, search));
	input.addEventListener("keydown", (event) => {
		if (event.key === "Enter") {
			event.preventDefault();
			search();
		}
	});
	results.addEventListener("click", (event) => {
		const target = event.target.closest("[data-pick]");
		if (target) {
			hidden.value = target.getAttribute("data-pick");
			setText(current, "선택: " + target.getAttribute("data-label"));
			results.hidden = true;
			clear(results);
		}
	});
	return {
		reset(text) {
			hidden.value = "";
			input.value = "";
			setText(current, text);
			results.hidden = true;
			clear(results);
		},
	};
}

/** 한 줄 입력 대화상자(#text-dialog). 취소면 null. */
export function askText({ title, description, label, okLabel, value = "", required = true, maxlength = 1000, danger = false }) {
	const dialog = document.getElementById("text-dialog");
	const ok = document.getElementById("text-dialog-ok");
	// 반려처럼 되돌리기 어려운 작업은 붉은 계열 버튼으로 보인다
	ok.classList.toggle("button--danger", danger);
	ok.classList.toggle("button--primary", !danger);
	const input = document.getElementById("text-dialog-input");
	const error = document.getElementById("text-dialog-error");
	setText(document.getElementById("text-dialog-title"), title);
	setText(document.getElementById("text-dialog-desc"), description);
	setText(document.getElementById("text-dialog-label"), label);
	setText(document.getElementById("text-dialog-ok"), okLabel);
	input.value = value;
	input.maxLength = maxlength;
	input.removeAttribute("aria-invalid");
	error.hidden = true;
	return new Promise((resolve) => {
		let result = null;
		const onClick = (event) => {
			const action = event.target.closest("[data-text]")?.getAttribute("data-text");
			if (action === "cancel") {
				closeDialog(dialog);
			} else if (action === "ok") {
				if (required && input.value.trim() === "") {
					input.setAttribute("aria-invalid", "true");
					setText(error, "입력해 주세요.");
					error.hidden = false;
					input.focus();
					return;
				}
				result = input.value.trim();
				closeDialog(dialog, "ok");
			}
		};
		dialog.addEventListener("click", onClick);
		openDialog(dialog, {
			initialFocus: input,
			onClose: () => {
				dialog.removeEventListener("click", onClick);
				resolve(result);
			},
		});
	});
}

export function actionButton(label, attributes, kind = "secondary") {
	return el("button", { type: "button", className: `button button--${kind} button--small`, ...attributes }, label);
}

/** 탭 목록: 처음 열 때 한 번 loaders[tab.id]()를 부르고, 좌우 화살표로 옮긴다. */
export function setupTabs(tabs, loaders) {
	const loaded = new Set();
	function selectTab(tab) {
		for (const item of tabs) {
			const selected = item === tab;
			item.setAttribute("aria-selected", String(selected));
			item.tabIndex = selected ? 0 : -1;
			document.getElementById(item.getAttribute("aria-controls")).hidden = !selected;
		}
		if (!loaded.has(tab.id)) {
			loaded.add(tab.id);
			loaders[tab.id]?.();
		}
	}
	for (const tab of tabs) {
		tab.addEventListener("click", () => selectTab(tab));
		tab.addEventListener("keydown", (event) => {
			const index = tabs.indexOf(tab);
			let next = null;
			if (event.key === "ArrowRight") {
				next = tabs[(index + 1) % tabs.length];
			} else if (event.key === "ArrowLeft") {
				next = tabs[(index - 1 + tabs.length) % tabs.length];
			}
			if (next) {
				event.preventDefault();
				selectTab(next);
				next.focus();
			}
		});
	}
	return { selectTab };
}
