/*
 * sub01 SCR-17 취약점 설정 > 공통코드 탭(DEV-03-03, D-063-12). 관리자만.
 * - 목록: GET /api/v1/codes/{group} (group: product-category, asset-type)
 * - 이력: GET /api/v1/admin/codes/{group}/{code}
 * - 등록 POST /api/v1/admin/codes/{group}, 라벨·순서 PUT .../{code}, 사용 여부 PATCH .../{code}/status
 *   사용 중인 코드를 사용 중지하면 409 CONFIRMATION_REQUIRED(사용 건수 안내) -> 확인 후 confirmInUse로 다시 보낸다.
 * 코드 값은 바꾸지 않는다. 서버 값은 textContent로만 넣는다.
 */

import { apiFetch } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { renderHistory } from "./inventory-common.js";

/**
 * @param {{onChanged?: (group: string) => void}} options 코드가 바뀌면 부른다(표준 제품 탭의 분류 목록 갱신)
 */
export function createCodeTab(options = {}) {
	const groupSelect = document.getElementById("code-group");
	const body = document.querySelector("#code-table tbody");
	const stateBox = document.getElementById("code-state");
	const historyBox = document.getElementById("code-history-box");
	const dialog = document.getElementById("code-dialog");
	const form = document.getElementById("code-form");
	let editing = null;
	let seq = 0;

	function group() {
		return groupSelect.value;
	}

	function groupLabel() {
		return groupSelect.options[groupSelect.selectedIndex].textContent;
	}

	async function load() {
		const current = ++seq;
		clear(body);
		historyBox.hidden = true;
		stateBox.hidden = false;
		clear(stateBox).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		try {
			const items = await apiFetch(`/api/v1/codes/${encodeURIComponent(group())}`);
			if (current !== seq) {
				return;
			}
			for (const item of items) {
				body.append(row(item));
			}
			stateBox.hidden = items.length > 0;
			clear(stateBox);
			if (items.length === 0) {
				stateBox.append(el("p", { className: "state__title" }, "등록된 코드가 없습니다."));
			}
		} catch (error) {
			if (current === seq) {
				clear(stateBox).append(el("p", { className: "state__title" }, "불러오지 못했습니다."), el("p", {}, describeApiError(error)));
			}
		}
	}

	function button(label, handler, kind = "secondary") {
		const node = el("button", { type: "button", className: `button button--${kind} button--small` }, label);
		node.addEventListener("click", () => withBusyButton(node, handler));
		return node;
	}

	function row(item) {
		const ops = el("td", { className: "nowrap" },
			button("수정", async () => openEditor(item)), " ",
			button("이력", () => showHistory(item)));
		if (!(item.reserved && item.active)) {
			ops.append(" ", button(item.active ? "사용 중지" : "사용", () => changeStatus(item, !item.active)));
		}
		return el("tr", {},
			el("td", { className: "mono" }, item.code),
			el("td", {}, item.label, item.reserved ? el("span", { className: "badge badge--info" }, "예약") : null),
			el("td", { className: "num" }, String(item.sortOrder)),
			el("td", {}, el("span", { className: item.active ? "badge badge--success" : "badge badge--neutral" }, item.active ? "사용" : "사용 중지")),
			el("td", { className: "num" }, String(item.usageCount)),
			el("td", { className: "nowrap" }, `${formatDateTime(item.updatedAt)} ${item.updatedBy || ""}`.trim() || "-"),
			ops);
	}

	async function showHistory(item) {
		historyBox.hidden = false;
		setText(document.getElementById("code-history-title"), `변경 이력: ${groupLabel()} ${item.code}`);
		const box = document.getElementById("code-history");
		clear(box).append(el("p", { className: "form-hint" }, "불러오는 중입니다."));
		try {
			const data = await apiFetch(`/api/v1/admin/codes/${encodeURIComponent(group())}/${encodeURIComponent(item.code)}`);
			renderHistory(box, data.history);
		} catch (error) {
			clear(box).append(el("p", { className: "form-error" }, describeApiError(error)));
		}
	}

	function openEditor(item) {
		editing = item;
		setText(document.getElementById("code-dialog-title"), `${groupLabel()} ${item ? "수정" : "등록"}`);
		const codeInput = form.elements.namedItem("code");
		codeInput.value = item ? item.code : "";
		codeInput.readOnly = Boolean(item);
		form.elements.namedItem("label").value = item ? item.label : "";
		form.elements.namedItem("sortOrder").value = item ? String(item.sortOrder) : "";
		clearFieldErrors(form);
		openDialog(dialog, { initialFocus: item ? form.elements.namedItem("label") : codeInput });
	}

	async function save() {
		const sortText = form.elements.namedItem("sortOrder").value.trim();
		const body = {
			code: editing ? null : form.elements.namedItem("code").value.trim().toUpperCase(),
			label: form.elements.namedItem("label").value,
			sortOrder: /^[0-9]{1,4}$/.test(sortText) ? Number.parseInt(sortText, 10) : null,
			expectedRowVersion: editing ? editing.rowVersion : null,
		};
		const path = editing
			? `/api/v1/admin/codes/${encodeURIComponent(group())}/${encodeURIComponent(editing.code)}`
			: `/api/v1/admin/codes/${encodeURIComponent(group())}`;
		try {
			await apiFetch(path, { method: editing ? "PUT" : "POST", body });
			closeDialog(dialog);
			toast("코드를 저장했습니다.");
			announce("코드를 저장했습니다.");
			await load();
			options.onChanged?.(group());
		} catch (error) {
			if (error.fieldErrors && error.fieldErrors.length > 0) {
				showFieldErrors(form, error.fieldErrors);
			} else {
				showFieldErrors(form, [{ field: null, message: describeApiError(error) }]);
			}
		}
	}

	async function changeStatus(item, active, confirmInUse = false) {
		try {
			await apiFetch(`/api/v1/admin/codes/${encodeURIComponent(group())}/${encodeURIComponent(item.code)}/status`, {
				method: "PATCH",
				body: { active, confirmInUse, expectedRowVersion: item.rowVersion },
			});
			toast(active ? "코드를 다시 사용합니다." : "코드를 사용 중지했습니다.");
			announce("코드 사용 여부를 바꿨습니다.");
			await load();
			options.onChanged?.(group());
		} catch (error) {
			if (error.code === "CONFIRMATION_REQUIRED" && !confirmInUse) {
				setText(document.getElementById("code-confirm-message"), error.fieldErrors?.[0]?.message || "이 코드를 쓰는 항목이 있습니다.");
				if (await confirmDialog(document.getElementById("code-confirm-dialog"))) {
					await changeStatus(item, active, true);
				}
				return;
			}
			const message = error.fieldErrors?.[0]?.message || describeApiError(error);
			toast(message, "danger", error.traceId);
			if (error.status === 409) {
				await load();
			}
		}
	}

	dialog.addEventListener("click", (event) => {
		if (event.target.closest("[data-close]")) {
			closeDialog(dialog);
		}
	});
	form.addEventListener("submit", (event) => {
		event.preventDefault();
		withBusyButton(form.querySelector('button[type="submit"]'), save);
	});
	groupSelect.addEventListener("change", load);
	document.getElementById("code-new").addEventListener("click", () => openEditor(null));

	return { load };
}
