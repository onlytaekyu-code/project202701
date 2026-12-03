/*
 * sub01 SCR-17 취약점 설정 일부(DEV-02-04, D-047-6·9, D-050, D-052-7·8). 관리자만.
 * - 표준 제품: GET/POST/PUT /api/v1/admin/products, 상태 POST .../{id}/status, 버전 규칙 변경 영향 GET .../{id}/impact
 * - 별칭: GET/POST /api/v1/admin/product-aliases, 상태 POST .../{id}/status. 다른 제품과 겹치면 409 CONFIRMATION_REQUIRED 후 확인해 다시 보냄
 * - 등록 요청: GET /api/v1/admin/product-requests, 처리 POST .../{id}/resolve (REGISTER 또는 REJECT)
 * - 헤더 매핑: GET /api/v1/admin/import-mappings, 버전 GET .../versions, 이름·사용·사용 중지 POST .../{id}/name|activate|deactivate
 * - 추출 규칙 버전: GET /api/v1/admin/extraction-rules-versions(읽기 전용)
 * - 변경은 row_version(expectedRowVersion)으로 동시 수정을 막는다(409면 다시 읽음). 서버 값은 textContent로만 넣는다.
 */

import { apiFetch } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

const SCHEME_LABELS = { NUMERIC_DOTTED: "숫자 점", VENDOR_DEFINED: "제조사 고유", UNSUPPORTED: "비교 불가" };
const OMITTED_LABELS = { ZERO_FILL: "0으로 채움", AS_WRITTEN: "쓴 그대로" };
const STATUS_LABELS = { ACTIVE: "사용", INACTIVE: "사용 중지" };
const REQUEST_LABELS = { PENDING: "처리 대기", REGISTERED: "등록 완료", REJECTED: "반려" };
const CHANGE_LABELS = { CREATE: "등록", UPDATE: "수정", SCHEME_CHANGE: "버전 규칙 변경", STATUS: "상태 변경" };
const FIELD_LABELS = {
	vendorAlias: "제조사 별칭", productAlias: "제품 별칭", productId: "표준 제품", note: "메모", reason: "사유",
	templateName: "양식 이름", status: "상태", q: "검색어", page: "페이지", size: "페이지 크기",
};

const page = document.getElementById("vuln-settings-page");

if (page) {
	const alertBox = document.getElementById("settings-alert");
	const tabs = [...page.querySelectorAll('[role="tab"]')];
	const loaded = new Set();
	let categories = [];

	// ------------------------------------------------------------ 공통

	function showAlert(message, traceId, kind = "alert--danger") {
		clear(alertBox).append(el("p", {}, message));
		if (traceId) {
			alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
		}
		alertBox.className = "alert " + kind;
		alertBox.hidden = false;
		announce(message);
	}

	function hideAlert() {
		alertBox.hidden = true;
		clear(alertBox);
	}

	function conflictMessage(error) {
		if (error.code === "REVISION_CONFLICT") {
			return "다른 관리자가 먼저 바꿨습니다. 목록을 다시 불러왔습니다.";
		}
		if (error.code === "STATE_CONFLICT") {
			return "현재 상태에서는 할 수 없습니다. 목록을 다시 불러왔습니다.";
		}
		if (error.code === "DUPLICATE_RESOURCE") {
			return error.fieldErrors?.[0]?.message || "같은 이름이 이미 있습니다.";
		}
		if (error.status === 400 && error.fieldErrors?.length > 0) {
			return error.fieldErrors.map((item) => (FIELD_LABELS[item.field] ? FIELD_LABELS[item.field] + ": " : "") + item.message).join(" ");
		}
		return describeApiError(error);
	}

	/**
	 * 페이지가 있는 목록.
	 * @param {{key: string, path: string, query: () => object, render: (item: object) => HTMLElement, empty: string}} spec
	 */
	function pagedTable(spec) {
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
			} catch (error) {
				if (current !== seq) {
					return;
				}
				clear(stateBox).append(el("p", { className: "state__title" }, "불러오지 못했습니다."), el("p", {}, conflictMessage(error)));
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
	function picker({ input, button, results, current, hidden }) {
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

	/** 한 줄 입력 대화상자. 취소면 null. */
	function askText({ title, description, label, okLabel, value = "", required = true, maxlength = 1000 }) {
		const dialog = document.getElementById("text-dialog");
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

	function actionButton(label, attributes, kind = "secondary") {
		return el("button", { type: "button", className: `button button--${kind} button--small`, ...attributes }, label);
	}

	// ------------------------------------------------------------ 표준 제품

	const productFilter = document.getElementById("product-filter");
	const productDialog = document.getElementById("product-dialog");
	const productForm = document.getElementById("product-form");
	const products = pagedTable({
		key: "product",
		path: "/api/v1/admin/products",
		empty: "표준 제품이 없습니다. [새 표준 제품]으로 등록하세요.",
		query: () => ({
			q: productFilter.elements.namedItem("q").value.trim(),
			categoryCode: productFilter.elements.namedItem("categoryCode").value,
			status: productFilter.elements.namedItem("status").value,
		}),
		render: (item) => el("tr", {},
			el("td", { className: "cell-wrap" }, item.vendorName),
			el("td", { className: "cell-wrap" }, item.productName),
			el("td", {}, item.categoryLabel),
			el("td", {}, SCHEME_LABELS[item.versionScheme] || item.versionScheme,
				item.omittedComponent ? el("div", { className: "form-hint" }, OMITTED_LABELS[item.omittedComponent]) : null),
			el("td", {}, el("span", { className: "badge " + (item.status === "ACTIVE" ? "badge--success" : "badge--neutral") }, STATUS_LABELS[item.status])),
			el("td", { className: "num" }, String(item.aliasCount)),
			el("td", { className: "num" }, String(item.ruleCount)),
			el("td", {}, `${formatDateTime(item.updatedAt)} ${item.updatedBy || ""}`),
			el("td", {},
				actionButton("수정", { "data-product-edit": item.id }),
				" ",
				actionButton(item.status === "ACTIVE" ? "사용 중지" : "다시 사용", {
					"data-product-status": item.id, "data-target": item.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
					"data-row-version": String(item.rowVersion),
				}))),
	});

	async function loadCategories() {
		try {
			categories = await apiFetch("/api/v1/product-categories");
		} catch (error) {
			showAlert("제품 분류를 불러오지 못했습니다. " + describeApiError(error), error.traceId);
			categories = [];
		}
		const filterSelect = document.getElementById("product-category");
		for (const category of categories) {
			filterSelect.append(el("option", { value: category.code }, category.label));
		}
	}

	let editing = null;

	function fillCategorySelect(selected) {
		const select = document.getElementById("pf-categoryCode");
		clear(select).append(el("option", { value: "" }, "선택"));
		for (const category of categories) {
			if (category.active || category.code === selected) {
				select.append(el("option", { value: category.code, selected: category.code === selected }, category.label));
			}
		}
	}

	function syncOmitted() {
		const numeric = productForm.elements.namedItem("versionScheme").value === "NUMERIC_DOTTED";
		const omitted = productForm.elements.namedItem("omittedComponent");
		omitted.disabled = !numeric;
		omitted.closest(".form-field").hidden = !numeric;
	}

	async function openProduct(id) {
		hideAlert();
		clearFieldErrors(productForm);
		editing = null;
		document.getElementById("pf-reason-field").hidden = true;
		document.getElementById("pf-history").hidden = true;
		productForm.elements.namedItem("reason").value = "";
		if (id) {
			try {
				const data = await apiFetch("/api/v1/admin/products/" + encodeURIComponent(id));
				editing = data.product;
				renderHistory(data.history);
			} catch (error) {
				showAlert(describeApiError(error), error.traceId);
				return;
			}
		}
		const p = editing || { vendorName: "", productName: "", categoryCode: "", versionScheme: "NUMERIC_DOTTED", omittedComponent: "ZERO_FILL", cpe: "", purl: "" };
		setText(document.getElementById("product-dialog-title"), editing ? "표준 제품 수정" : "새 표준 제품");
		for (const name of ["vendorName", "productName", "cpe", "purl"]) {
			productForm.elements.namedItem(name).value = p[name] || "";
		}
		fillCategorySelect(p.categoryCode);
		productForm.elements.namedItem("versionScheme").value = p.versionScheme;
		productForm.elements.namedItem("omittedComponent").value = p.omittedComponent || "ZERO_FILL";
		syncOmitted();
		openDialog(productDialog);
	}

	function renderHistory(history) {
		const body = document.getElementById("pf-history-body");
		clear(body);
		document.getElementById("pf-history").hidden = history.length === 0;
		for (const h of history) {
			body.append(el("tr", {},
				el("td", {}, `${formatDateTime(h.changedAt)} ${h.changedBy || ""}`),
				el("td", {}, CHANGE_LABELS[h.changeType] || h.changeType),
				el("td", { className: "cell-wrap" }, h.reason || "-"),
				el("td", {}, h.changeType === "SCHEME_CHANGE" ? `${h.affectedRuleCount}건 중 재검토 ${h.rereviewRuleCount}건` : "-")));
		}
	}

	function schemeChanged() {
		if (!editing) {
			return false;
		}
		const scheme = productForm.elements.namedItem("versionScheme").value;
		const omitted = scheme === "NUMERIC_DOTTED" ? productForm.elements.namedItem("omittedComponent").value : null;
		return scheme !== editing.versionScheme || (omitted || null) !== (editing.omittedComponent || null);
	}

	async function saveProduct(button) {
		clearFieldErrors(productForm);
		const reasonField = document.getElementById("pf-reason-field");
		if (schemeChanged() && editing.ruleCount > 0 && reasonField.hidden) {
			// 효력 있는 승인 규칙이 있으면 영향(재검토 대상 수)을 먼저 보이고 사유를 받는다(D-047-9).
			try {
				const impact = await apiFetch(`/api/v1/admin/products/${encodeURIComponent(editing.id)}/impact`, {
					query: { versionScheme: productForm.elements.namedItem("versionScheme").value },
				});
				setText(document.getElementById("pf-impact"),
					`승인 규칙 ${impact.affectedRuleCount}건이 이 제품을 씁니다. 새 형식에 맞지 않는 ${impact.rereviewRuleCount}건은 "재검토 필요"로 표시됩니다. 과거 점검 결과는 바뀌지 않습니다.`);
				reasonField.hidden = false;
				productForm.elements.namedItem("reason").focus();
				return;
			} catch (error) {
				showFieldErrors(productForm, [{ field: null, message: describeApiError(error) }]);
				return;
			}
		}
		const scheme = productForm.elements.namedItem("versionScheme").value;
		const body = {
			vendorName: productForm.elements.namedItem("vendorName").value,
			productName: productForm.elements.namedItem("productName").value,
			categoryCode: productForm.elements.namedItem("categoryCode").value,
			versionScheme: scheme,
			omittedComponent: scheme === "NUMERIC_DOTTED" ? productForm.elements.namedItem("omittedComponent").value : null,
			cpe: productForm.elements.namedItem("cpe").value,
			purl: productForm.elements.namedItem("purl").value,
			expectedRowVersion: editing ? editing.rowVersion : null,
			reason: productForm.elements.namedItem("reason").value,
		};
		await withBusyButton(button, async () => {
			try {
				await apiFetch(editing ? "/api/v1/admin/products/" + encodeURIComponent(editing.id) : "/api/v1/admin/products", {
					method: editing ? "PUT" : "POST",
					body,
				});
				closeDialog(productDialog, "ok");
				toast(editing ? "표준 제품을 수정했습니다." : "표준 제품을 등록했습니다.");
				products.load();
			} catch (error) {
				if (error.status === 400 && error.fieldErrors?.length > 0) {
					showFieldErrors(productForm, error.fieldErrors);
				} else if (error.code === "DUPLICATE_RESOURCE") {
					showFieldErrors(productForm, error.fieldErrors?.length > 0 ? error.fieldErrors : [{ field: "productName", message: "같은 제조사·제품명이 이미 있습니다." }]);
				} else {
					showFieldErrors(productForm, [{ field: null, message: conflictMessage(error) }]);
					if (error.code === "REVISION_CONFLICT") {
						products.load();
					}
				}
			}
		});
	}

	async function changeProductStatus(button) {
		const target = button.getAttribute("data-target");
		hideAlert();
		try {
			await apiFetch(`/api/v1/admin/products/${encodeURIComponent(button.getAttribute("data-product-status"))}/status`, {
				method: "POST",
				body: { status: target, expectedRowVersion: Number(button.getAttribute("data-row-version")) },
			});
			toast(target === "ACTIVE" ? "다시 사용합니다." : "사용 중지했습니다. 기존 승인 규칙은 그대로입니다.");
		} catch (error) {
			showAlert(conflictMessage(error), error.traceId);
		}
		products.load();
	}

	productFilter.addEventListener("submit", (event) => {
		event.preventDefault();
		products.load(true);
	});
	document.getElementById("product-new").addEventListener("click", () => openProduct(null));
	productForm.elements.namedItem("versionScheme").addEventListener("change", () => {
		syncOmitted();
		document.getElementById("pf-reason-field").hidden = true;
	});
	productForm.elements.namedItem("omittedComponent").addEventListener("change", () => {
		document.getElementById("pf-reason-field").hidden = true;
	});
	productDialog.addEventListener("click", (event) => {
		const action = event.target.closest("[data-product-form]")?.getAttribute("data-product-form");
		if (action === "cancel") {
			closeDialog(productDialog);
		} else if (action === "save") {
			saveProduct(event.target.closest("button"));
		}
	});
	document.getElementById("product-table").addEventListener("click", (event) => {
		const edit = event.target.closest("[data-product-edit]");
		if (edit) {
			withBusyButton(edit, () => openProduct(edit.getAttribute("data-product-edit")));
			return;
		}
		const status = event.target.closest("[data-product-status]");
		if (status) {
			withBusyButton(status, () => changeProductStatus(status));
		}
	});

	// ------------------------------------------------------------ 별칭

	const aliasForm = document.getElementById("alias-form");
	const aliasFilter = document.getElementById("alias-filter");
	const aliasPicker = picker({
		input: document.getElementById("alias-product-search"),
		button: document.getElementById("alias-product-find"),
		results: document.getElementById("alias-product-results"),
		current: document.getElementById("alias-product-current"),
		hidden: document.getElementById("alias-productId"),
	});
	const aliases = pagedTable({
		key: "alias",
		path: "/api/v1/admin/product-aliases",
		empty: "별칭이 없습니다.",
		query: () => ({
			q: aliasFilter.elements.namedItem("q").value.trim(),
			status: aliasFilter.elements.namedItem("status").value,
		}),
		render: (item) => el("tr", {},
			el("td", { className: "cell-wrap" }, item.productLabel,
				item.productStatus !== "ACTIVE" ? el("span", { className: "badge badge--neutral" }, "제품 사용 중지") : null),
			el("td", { className: "cell-wrap" }, item.vendorAlias || "-"),
			el("td", { className: "cell-wrap" }, item.productAlias),
			el("td", {}, el("span", { className: "badge " + (item.status === "ACTIVE" ? "badge--success" : "badge--neutral") }, STATUS_LABELS[item.status])),
			el("td", {}, item.conflictCount > 0 ? el("span", { className: "badge badge--warning" }, `다른 제품 ${item.conflictCount}`) : "-"),
			el("td", {}, `${formatDateTime(item.updatedAt)} ${item.updatedBy || ""}`),
			el("td", {}, actionButton(item.status === "ACTIVE" ? "사용 중지" : "다시 사용", {
				"data-alias-status": item.id, "data-target": item.status === "ACTIVE" ? "INACTIVE" : "ACTIVE",
				"data-row-version": String(item.rowVersion),
			}))),
	});

	async function createAlias(confirmConflict = false) {
		const body = {
			productId: aliasForm.elements.namedItem("productId").value || null,
			vendorAlias: aliasForm.elements.namedItem("vendorAlias").value,
			productAlias: aliasForm.elements.namedItem("productAlias").value,
			confirmConflict,
		};
		try {
			await apiFetch("/api/v1/admin/product-aliases", { method: "POST", body });
			clearFieldErrors(aliasForm);
			aliasForm.elements.namedItem("vendorAlias").value = "";
			aliasForm.elements.namedItem("productAlias").value = "";
			aliasPicker.reset("고르지 않음");
			toast("별칭을 등록했습니다.");
			aliases.load(true);
		} catch (error) {
			if (error.code === "CONFIRMATION_REQUIRED" && !confirmConflict) {
				if (await confirmDialog(document.getElementById("alias-conflict-dialog"))) {
					await createAlias(true);
				}
				return;
			}
			const fieldErrors = error.fieldErrors?.length > 0 ? error.fieldErrors : [{ field: null, message: conflictMessage(error) }];
			showFieldErrors(aliasForm, fieldErrors.map((item) => item.field === "productId" ? { ...item, field: null, message: "표준 제품: " + item.message } : item));
		}
	}

	async function changeAliasStatus(button) {
		const target = button.getAttribute("data-target");
		hideAlert();
		try {
			await apiFetch(`/api/v1/admin/product-aliases/${encodeURIComponent(button.getAttribute("data-alias-status"))}/status`, {
				method: "POST",
				body: { status: target, expectedRowVersion: Number(button.getAttribute("data-row-version")) },
			});
			toast(target === "ACTIVE" ? "별칭을 다시 사용합니다." : "별칭을 사용 중지했습니다.");
		} catch (error) {
			showAlert(conflictMessage(error), error.traceId);
		}
		aliases.load();
	}

	aliasForm.addEventListener("submit", (event) => {
		event.preventDefault();
		withBusyButton(aliasForm.querySelector("button[type='submit']"), () => createAlias(false));
	});
	aliasFilter.addEventListener("submit", (event) => {
		event.preventDefault();
		aliases.load(true);
	});
	document.getElementById("alias-table").addEventListener("click", (event) => {
		const button = event.target.closest("[data-alias-status]");
		if (button) {
			withBusyButton(button, () => changeAliasStatus(button));
		}
	});

	// ------------------------------------------------------------ 등록 요청

	const requestFilter = document.getElementById("request-filter");
	const resolveDialog = document.getElementById("resolve-dialog");
	const resolveForm = document.getElementById("resolve-form");
	const resolvePicker = picker({
		input: document.getElementById("resolve-product-search"),
		button: document.getElementById("resolve-product-find"),
		results: document.getElementById("resolve-product-results"),
		current: document.getElementById("resolve-product-current"),
		hidden: document.getElementById("resolve-productId"),
	});
	const requestItems = new Map();
	const requests = pagedTable({
		key: "request",
		path: "/api/v1/admin/product-requests",
		empty: "등록 요청이 없습니다.",
		query: () => ({ status: requestFilter.elements.namedItem("status").value }),
		render: (item) => {
			requestItems.set(item.id, item);
			const actions = el("td", {});
			if (item.status === "PENDING") {
				actions.append(actionButton("등록 완료", { "data-request-register": item.id }, "primary"), " ",
					actionButton("반려", { "data-request-reject": item.id }));
			}
			const resolved = item.status === "PENDING"
				? null
				: el("div", { className: "form-hint" }, `${formatDateTime(item.resolvedAt)} ${item.resolvedBy || ""}`
					+ (item.productLabel ? ` · ${item.productLabel}` : "") + (item.resolveNote ? ` · ${item.resolveNote}` : ""));
			return el("tr", {},
				el("td", {}, `${formatDateTime(item.requestedAt)} ${item.requestedBy || ""}`),
				el("td", { className: "cell-wrap" }, [item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")),
				el("td", {}, item.reportMonth ? `${item.reportMonth} · ${item.rowNumber}행` : "-"),
				el("td", { className: "cell-wrap" }, item.note || "-"),
				el("td", {}, REQUEST_LABELS[item.status] || item.status, resolved),
				actions);
		},
	});

	async function loadPendingCount() {
		try {
			const data = await apiFetch("/api/v1/admin/product-requests/pending-count");
			setText(document.getElementById("request-pending"), data.count > 0 ? `(${data.count})` : "");
		} catch {
			setText(document.getElementById("request-pending"), "");
		}
	}

	function registerRequest(item) {
		clearFieldErrors(resolveForm);
		resolvePicker.reset("표준 제품을 고르세요. 없으면 표준 제품 탭에서 먼저 등록합니다.");
		resolveForm.elements.namedItem("note").value = "";
		resolveForm.elements.namedItem("addAlias").checked = true;
		setText(document.getElementById("resolve-target"), `요청: ${[item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")}`);
		document.getElementById("resolve-product-search").value = item.productRaw || "";
		const onClick = async (event) => {
			const button = event.target.closest("[data-resolve]");
			const action = button?.getAttribute("data-resolve");
			if (action === "cancel") {
				closeDialog(resolveDialog);
			} else if (action === "ok") {
				await withBusyButton(button, async () => {
					try {
						await apiFetch(`/api/v1/admin/product-requests/${encodeURIComponent(item.id)}/resolve`, {
							method: "POST",
							body: {
								action: "REGISTER",
								productId: resolveForm.elements.namedItem("productId").value || null,
								note: resolveForm.elements.namedItem("note").value,
								addAlias: resolveForm.elements.namedItem("addAlias").checked,
								expectedRowVersion: item.rowVersion,
							},
						});
						closeDialog(resolveDialog, "ok");
						toast("등록 완료로 처리했습니다.");
						requests.load();
						loadPendingCount();
					} catch (error) {
						showFieldErrors(resolveForm, [{ field: null, message: conflictMessage(error) }]);
					}
				});
			}
		};
		resolveDialog.addEventListener("click", onClick);
		openDialog(resolveDialog, { onClose: () => resolveDialog.removeEventListener("click", onClick) });
	}

	async function rejectRequest(item) {
		const note = await askText({
			title: "등록 요청 반려",
			description: `요청: ${[item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")}`,
			label: "반려 사유",
			okLabel: "반려",
		});
		if (note === null) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(`/api/v1/admin/product-requests/${encodeURIComponent(item.id)}/resolve`, {
				method: "POST",
				body: { action: "REJECT", note, addAlias: false, expectedRowVersion: item.rowVersion },
			});
			toast("반려했습니다.");
		} catch (error) {
			showAlert(conflictMessage(error), error.traceId);
		}
		requests.load();
		loadPendingCount();
	}

	requestFilter.addEventListener("submit", (event) => {
		event.preventDefault();
		requests.load(true);
	});
	document.getElementById("request-table").addEventListener("click", (event) => {
		const register = event.target.closest("[data-request-register]");
		if (register) {
			registerRequest(requestItems.get(register.getAttribute("data-request-register")));
			return;
		}
		const reject = event.target.closest("[data-request-reject]");
		if (reject) {
			withBusyButton(reject, () => rejectRequest(requestItems.get(reject.getAttribute("data-request-reject"))));
		}
	});

	// ------------------------------------------------------------ 헤더 매핑

	const versionsBox = document.getElementById("mapping-versions");
	let openFingerprint = null;
	const mappings = pagedTable({
		key: "mapping",
		path: "/api/v1/admin/import-mappings",
		empty: "저장한 양식이 없습니다. 공지 업로드 매핑에서 [양식 저장]을 고르면 생깁니다.",
		query: () => ({}),
		render: (item) => el("tr", {},
			el("td", { className: "cell-wrap" }, item.templateName || "(이름 없음)"),
			el("td", { className: "cell-wrap" }, item.headerTexts.slice(0, 5).join(" | ") + (item.headerTexts.length > 5 ? " ..." : "")),
			el("td", {}, item.active ? `${item.version}판 사용 중` : el("span", { className: "badge badge--neutral" }, "사용 중 버전 없음"),
				el("div", { className: "form-hint" }, `버전 ${item.versionCount}개`)),
			el("td", { className: "num" }, String(item.uploadCount)),
			el("td", {}, `${formatDateTime(item.lastUpdatedAt)} ${item.updatedBy || ""}`),
			el("td", {}, actionButton("버전 보기", { "data-fingerprint": item.headerFingerprint }))),
	});

	async function loadVersions(fingerprint) {
		openFingerprint = fingerprint;
		const body = document.querySelector("#mapping-version-table tbody");
		clear(body);
		versionsBox.hidden = false;
		setText(document.getElementById("mapping-versions-fingerprint"), "헤더 지문 " + fingerprint);
		try {
			const versions = await apiFetch("/api/v1/admin/import-mappings/versions", { query: { headerFingerprint: fingerprint } });
			for (const v of versions) {
				const actions = el("td", {}, actionButton("이름", { "data-mapping-rename": v.id, "data-name": v.templateName || "" }), " ");
				actions.append(v.active
					? actionButton("사용 중지", { "data-mapping-deactivate": v.id })
					: actionButton("이 버전 사용", { "data-mapping-activate": v.id }));
				const map = Object.entries(v.fieldMap).map(([field, column]) => `${field}=${column}열`).join(", ");
				body.append(el("tr", {},
					el("td", { className: "num" }, String(v.version)),
					el("td", { className: "cell-wrap" }, v.templateName || "-"),
					el("td", {}, el("span", { className: "badge " + (v.active ? "badge--success" : "badge--neutral") }, v.active ? "사용 중" : "사용 안 함")),
					el("td", { className: "cell-wrap mono" }, map),
					el("td", { className: "num" }, String(v.uploadCount)),
					el("td", {}, `${formatDateTime(v.createdAt)} ${v.createdBy || ""}`, el("div", { className: "form-hint" }, `${formatDateTime(v.updatedAt)} ${v.updatedBy || ""}`)),
					actions));
			}
			versionsBox.scrollIntoView({ block: "nearest" });
		} catch (error) {
			showAlert(describeApiError(error), error.traceId);
		}
	}

	async function mappingAction(path, body, done) {
		hideAlert();
		try {
			await apiFetch(path, { method: "POST", body });
			toast(done);
		} catch (error) {
			showAlert(conflictMessage(error), error.traceId);
		}
		mappings.load();
		if (openFingerprint) {
			loadVersions(openFingerprint);
		}
	}

	page.querySelector("#spanel-mappings").addEventListener("click", async (event) => {
		const open = event.target.closest("[data-fingerprint]");
		if (open) {
			withBusyButton(open, () => loadVersions(open.getAttribute("data-fingerprint")));
			return;
		}
		const rename = event.target.closest("[data-mapping-rename]");
		if (rename) {
			const name = await askText({
				title: "양식 이름",
				description: "업로드 매핑 화면과 이 목록에 보일 이름입니다. 비우면 이름을 지웁니다.",
				label: "이름",
				okLabel: "저장",
				value: rename.getAttribute("data-name"),
				required: false,
				maxlength: 100,
			});
			if (name !== null) {
				mappingAction(`/api/v1/admin/import-mappings/${encodeURIComponent(rename.getAttribute("data-mapping-rename"))}/name`, { templateName: name }, "이름을 저장했습니다.");
			}
			return;
		}
		const activate = event.target.closest("[data-mapping-activate]");
		if (activate) {
			withBusyButton(activate, () => mappingAction(`/api/v1/admin/import-mappings/${encodeURIComponent(activate.getAttribute("data-mapping-activate"))}/activate`, {}, "이 버전을 사용합니다. 같은 헤더의 다음 업로드부터 적용됩니다."));
			return;
		}
		const deactivate = event.target.closest("[data-mapping-deactivate]");
		if (deactivate) {
			withBusyButton(deactivate, () => mappingAction(`/api/v1/admin/import-mappings/${encodeURIComponent(deactivate.getAttribute("data-mapping-deactivate"))}/deactivate`, {}, "사용 중지했습니다. 같은 헤더의 업로드는 매핑을 다시 고릅니다."));
		}
	});

	// ------------------------------------------------------------ 추출 규칙 버전

	async function loadRules() {
		const body = document.querySelector("#rules-table tbody");
		clear(body);
		try {
			const items = await apiFetch("/api/v1/admin/extraction-rules-versions");
			for (const item of items) {
				body.append(el("tr", {},
					el("td", { className: "mono" }, item.rulesVersion, item.current ? el("span", { className: "badge badge--success" }, "현재") : null),
					el("td", { className: "num" }, String(item.revisionCount)),
					el("td", {}, item.firstExtractedAt ? formatDateTime(item.firstExtractedAt) : "-"),
					el("td", {}, item.lastExtractedAt ? formatDateTime(item.lastExtractedAt) : "-")));
			}
		} catch (error) {
			showAlert(describeApiError(error), error.traceId);
		}
	}

	// ------------------------------------------------------------ 탭

	const loaders = {
		"stab-products": () => products.load(true),
		"stab-aliases": () => aliases.load(true),
		"stab-requests": () => requests.load(true),
		"stab-mappings": () => mappings.load(true),
		"stab-rules": () => loadRules(),
	};

	function selectTab(tab) {
		for (const item of tabs) {
			const selected = item === tab;
			item.setAttribute("aria-selected", String(selected));
			item.tabIndex = selected ? 0 : -1;
			document.getElementById(item.getAttribute("aria-controls")).hidden = !selected;
		}
		if (!loaded.has(tab.id)) {
			loaded.add(tab.id);
			loaders[tab.id]();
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

	loadCategories().then(() => selectTab(tabs[0]));
	loadPendingCount();
}
