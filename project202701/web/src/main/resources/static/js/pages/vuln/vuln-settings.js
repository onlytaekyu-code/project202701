/*
 * sub01 SCR-17 취약점 설정 일부(DEV-02-04, D-047-6·9, D-050, D-052-7·8). 관리자만.
 * - 표준 제품: GET/POST/PUT /api/v1/admin/products, 상태 POST .../{id}/status, 버전 규칙 변경 영향 GET .../{id}/impact
 * - 별칭: GET/POST /api/v1/admin/product-aliases, 상태 POST .../{id}/status. 다른 제품과 겹치면 409 CONFIRMATION_REQUIRED 후 확인해 다시 보냄
 * - 등록 요청 처리는 관리 > 요청 목록(vuln-requests.js)으로 옮겼다(D-061).
 * - 헤더 매핑: GET /api/v1/admin/import-mappings, 버전 GET .../versions, 이름·사용·사용 중지 POST .../{id}/name|activate|deactivate
 * - 추출 규칙 버전: GET /api/v1/admin/extraction-rules-versions(읽기 전용)
 * - 공통코드(제품 분류·자산 유형, DEV-03-03): vuln-settings-codes.js
 * - 변경은 row_version(expectedRowVersion)으로 동시 수정을 막는다(409면 다시 읽음). 서버 값은 textContent로만 넣는다.
 */

import { apiFetch } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { actionButton, askText, createPagedTable, createPicker as picker, setupTabs } from "./admin-common.js";
import { createCodeTab } from "./vuln-settings-codes.js";

const SCHEME_LABELS = { NUMERIC_DOTTED: "숫자 점", VENDOR_DEFINED: "제조사 고유", UNSUPPORTED: "비교 불가" };
const OMITTED_LABELS = { ZERO_FILL: "0으로 채움", AS_WRITTEN: "쓴 그대로" };
const STATUS_LABELS = { ACTIVE: "사용", INACTIVE: "사용 중지" };
const CHANGE_LABELS = { CREATE: "등록", UPDATE: "수정", SCHEME_CHANGE: "버전 규칙 변경", STATUS: "상태 변경" };
const FIELD_LABELS = {
	vendorAlias: "제조사 별칭", productAlias: "제품 별칭", productId: "표준 제품", note: "메모", reason: "사유",
	templateName: "양식 이름", status: "상태", q: "검색어", page: "페이지", size: "페이지 크기",
};

const page = document.getElementById("vuln-settings-page");

if (page) {
	const alertBox = document.getElementById("settings-alert");
	const tabs = [...page.querySelectorAll('[role="tab"]')];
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

	/** 페이지가 있는 목록(공용 모듈, 오류 문구는 이 화면 기준). */
	const pagedTable = (spec) => createPagedTable(spec, conflictMessage);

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
				}, item.status === "ACTIVE" ? "danger" : "secondary"))),
	});

	async function loadCategories() {
		try {
			categories = await apiFetch("/api/v1/product-categories");
		} catch (error) {
			showAlert("제품 분류를 불러오지 못했습니다. " + describeApiError(error), error.traceId);
			categories = [];
		}
		// 공통코드 탭에서 분류를 바꾸면 다시 부른다(D-063-12). 선택 값은 유지한다.
		const filterSelect = document.getElementById("product-category");
		const keep = filterSelect.value;
		clear(filterSelect).append(el("option", { value: "" }, "전체"));
		for (const category of categories) {
			filterSelect.append(el("option", { value: category.code }, category.label));
		}
		if (categories.some((c) => c.code === keep)) {
			filterSelect.value = keep;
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
			}, item.status === "ACTIVE" ? "danger" : "secondary"))),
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
					? actionButton("사용 중지", { "data-mapping-deactivate": v.id }, "danger")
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

	const codes = createCodeTab({
		onChanged: (group) => {
			if (group === "product-category") {
				loadCategories();
			}
		},
	});

	const { selectTab } = setupTabs(tabs, {
		"stab-products": () => products.load(true),
		"stab-aliases": () => aliases.load(true),
		"stab-mappings": () => mappings.load(true),
		"stab-rules": () => loadRules(),
		"stab-codes": () => codes.load(),
	});

	loadCategories().then(() => selectTab(tabs[0]));
}
