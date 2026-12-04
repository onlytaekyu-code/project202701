/*
 * sub01 SCR-08 자산·운영 제품 관리 및 수동 입력(DEV-03-02, D-063).
 * - 검색: 회사/팀/시스템(GET /api/v1/org/tree), 자산·제품 검색어, 유형(GET /api/v1/codes/asset-type), 상태, 확인 필요.
 * - 목록: GET /api/v1/inventory/assets(허용 필드 정렬, 20/50/100). 자산을 고르면 상세·설치 제품·이력.
 * - 변경: 자산 POST·PUT·PATCH status·DELETE(관리자), 설치 제품 POST /manual, PATCH /software/{id}/status, POST /software/{id}/move.
 * 서버 값은 textContent로만 넣는다. 버튼 표시는 편의이며 권한은 서버가 검사한다.
 */

import { apiFetch } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDate, formatDateTime, todayDate } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { createPicker, setupTabs } from "./admin-common.js";
import { badge, createSortablePager, fillSelect, infoRow, labels, notifySaved, renderHistory, showSaveError, statusKind } from "./inventory-common.js";

const page = document.getElementById("inventory-page");
const canOperate = page.getAttribute("data-can-operate") === "true";
const canAdmin = page.getAttribute("data-can-admin") === "true";

const filterForm = document.getElementById("asset-filter");
const queryError = document.getElementById("asset-query-error");
const table = document.getElementById("asset-table");
const tbody = table.querySelector("tbody");
const listState = document.getElementById("asset-state");
const detail = document.getElementById("asset-detail");
const softwareBody = document.querySelector("#software-table tbody");

let tree = { companies: [], teams: [], systems: [] };
let assetTypes = [];
let categories = [];
let selectedAssetId = null;
let listSeq = 0;

const pager = createSortablePager({
	table,
	sizeSelect: document.getElementById("asset-page-size"),
	prev: document.getElementById("asset-prev"),
	next: document.getElementById("asset-next"),
	info: document.getElementById("asset-page-info"),
	onChange: () => loadAssets(),
});

const tabs = setupTabs([document.getElementById("atab-software"), document.getElementById("atab-history")], {});

// ------------------------------------------------------------------ 기준 정보

async function loadReference() {
	const [orgTree, types, cats] = await Promise.all([
		apiFetch("/api/v1/org/tree"),
		apiFetch("/api/v1/codes/asset-type"),
		apiFetch("/api/v1/codes/product-category"),
	]);
	tree = orgTree;
	assetTypes = types;
	categories = cats;
	fillSelect(document.getElementById("filter-companyId"), tree.companies.map((c) => ({ value: c.id, label: c.name })), "전체");
	fillSelect(document.getElementById("filter-assetType"), assetTypes.map((t) => ({ value: t.code, label: t.active ? t.label : `${t.label} (사용 중지)` })), "전체");
	syncTeamFilter();
}

function syncTeamFilter() {
	const companyId = document.getElementById("filter-companyId").value;
	const teamSelect = document.getElementById("filter-teamId");
	const keepTeam = teamSelect.value;
	const teams = tree.teams.filter((t) => !companyId || t.companyId === companyId);
	fillSelect(teamSelect, teams.map((t) => ({ value: t.id, label: companyId ? t.name : `${t.companyName} / ${t.name}` })), "전체");
	if (teams.some((t) => t.id === keepTeam)) {
		teamSelect.value = keepTeam;
	}
	syncSystemFilter();
}

function syncSystemFilter() {
	const companyId = document.getElementById("filter-companyId").value;
	const teamId = document.getElementById("filter-teamId").value;
	const systemSelect = document.getElementById("filter-systemId");
	const keep = systemSelect.value;
	const teamIds = new Set(tree.teams.filter((t) => (!companyId || t.companyId === companyId) && (!teamId || t.id === teamId)).map((t) => t.id));
	const systems = tree.systems.filter((s) => teamIds.has(s.teamId));
	fillSelect(systemSelect, systems.map((s) => ({ value: s.id, label: `${s.systemCode} ${s.name}${s.status === "OPERATING" ? "" : " (" + labels.label("systemStatus", s.status) + ")"}` })), "전체");
	if (systems.some((s) => s.id === keep)) {
		systemSelect.value = keep;
	}
}

document.getElementById("filter-companyId").addEventListener("change", syncTeamFilter);
document.getElementById("filter-teamId").addEventListener("change", syncSystemFilter);

/** 시스템 이동 링크(SCR-07 > 소속 자산·제품 보기)의 systemId로 필터를 맞춘다. */
function applySystemParam() {
	const systemId = new URLSearchParams(window.location.search).get("systemId");
	const system = systemId ? tree.systems.find((s) => s.id === systemId) : null;
	if (!system) {
		return;
	}
	const team = tree.teams.find((t) => t.id === system.teamId);
	if (team) {
		document.getElementById("filter-companyId").value = team.companyId;
		syncTeamFilter();
		document.getElementById("filter-teamId").value = team.id;
		syncSystemFilter();
	}
	document.getElementById("filter-systemId").value = system.id;
}

// ------------------------------------------------------------------ 자산 목록

function filterValues() {
	const data = new FormData(filterForm);
	const values = {};
	for (const key of ["companyId", "teamId", "systemId", "q", "product", "assetType", "status", "attention"]) {
		values[key] = String(data.get(key) || "").trim();
	}
	return values;
}

async function loadAssets() {
	const current = ++listSeq;
	clear(tbody);
	queryError.hidden = true;
	listState.hidden = false;
	clear(listState).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
	pager.loading();
	try {
		const data = await apiFetch("/api/v1/inventory/assets", { query: { ...filterValues(), ...pager.query() } });
		if (current !== listSeq) {
			return;
		}
		for (const item of data.items) {
			tbody.append(assetRow(item));
		}
		listState.hidden = data.items.length > 0;
		clear(listState);
		if (data.items.length === 0) {
			listState.append(el("p", { className: "state__title" }, "조건에 맞는 자산이 없습니다."));
		}
		setText(document.getElementById("asset-count"), `${data.total.toLocaleString("ko-KR")}건 (${formatDateTime(data.asOf)} 기준)`);
		pager.loaded(data);
	} catch (error) {
		if (current !== listSeq) {
			return;
		}
		clear(listState).append(el("p", { className: "state__title" }, "목록을 불러오지 못했습니다."), el("p", {}, describeApiError(error)));
		if (error.fieldErrors && error.fieldErrors.length > 0) {
			clear(queryError).append(el("p", { className: "error-summary__title" }, "검색 조건을 확인해 주세요."),
				el("ul", {}, ...error.fieldErrors.map((f) => el("li", {}, f.message))));
			queryError.hidden = false;
		}
	}
}

function assetRow(item) {
	const row = el("tr", { className: item.id === selectedAssetId ? "is-selected" : null },
		el("td", { className: "mono" }, el("button", { type: "button", className: "link-button", "data-asset": item.id }, item.assetCode)),
		el("td", {}, item.hostname),
		el("td", { className: "cell-stack" }, el("div", {}, `${item.systemCode} ${item.systemName}`), el("div", { className: "form-hint" }, `${item.companyName} / ${item.teamName}`)),
		el("td", {}, item.assetTypeLabel || item.assetType),
		el("td", {}, item.osLabel || "-"),
		el("td", { className: "num" }, String(item.softwareCount)),
		el("td", { className: "nowrap" }, item.lastVerifiedOn ? formatDate(item.lastVerifiedOn) : "-"),
		el("td", { className: "num" }, item.attentionCount > 0 ? badge(String(item.attentionCount), "warning") : "0"),
		el("td", {}, badge(labels.label("assetStatus", item.status), statusKind(item.status))));
	row.setAttribute("data-row-id", item.id);
	return row;
}

tbody.addEventListener("click", (event) => {
	const button = event.target.closest("[data-asset]");
	if (button) {
		showAsset(button.getAttribute("data-asset"));
	}
});

filterForm.addEventListener("submit", (event) => {
	event.preventDefault();
	pager.reset();
	loadAssets();
});

document.getElementById("filter-reset").addEventListener("click", () => {
	filterForm.reset();
	syncTeamFilter();
	pager.reset();
	loadAssets();
});

// ------------------------------------------------------------------ 자산 상세

function actionButton(label, handler, kind = "secondary") {
	const button = el("button", { type: "button", className: `button button--${kind} button--small` }, label);
	button.addEventListener("click", () => handler(button));
	return button;
}

async function showAsset(id) {
	selectedAssetId = id;
	for (const row of tbody.querySelectorAll("tr[data-row-id]")) {
		row.classList.toggle("is-selected", row.getAttribute("data-row-id") === id);
	}
	detail.hidden = false;
	const info = document.getElementById("asset-info");
	const actions = document.getElementById("asset-actions");
	clear(info);
	clear(actions);
	clear(softwareBody);
	setText(document.getElementById("asset-hint"), "");
	setText(document.getElementById("asset-title"), "불러오는 중입니다.");
	try {
		const data = await apiFetch(`/api/v1/inventory/assets/${encodeURIComponent(id)}`);
		if (selectedAssetId !== id) {
			return;
		}
		renderAsset(data.asset);
		renderSoftware(data.asset, data.software);
		renderHistory(document.getElementById("asset-history"), data.history);
	} catch (error) {
		setText(document.getElementById("asset-title"), "자산을 불러오지 못했습니다.");
		setText(document.getElementById("asset-hint"), describeApiError(error));
	}
}

function renderAsset(asset) {
	const title = document.getElementById("asset-title");
	clear(title).append(`${asset.assetCode} ${asset.hostname} `, badge(labels.label("assetStatus", asset.status), statusKind(asset.status)));
	document.getElementById("asset-info").append(
		...infoRow("시스템", `${asset.systemCode} ${asset.systemName} (${asset.companyName} / ${asset.teamName})`),
		...infoRow("자산 유형", asset.assetTypeLabel || asset.assetType),
		...infoRow("역할", asset.role),
		...infoRow("IP", asset.ipAddresses.join(", ")),
		...infoRow("OS", asset.osLabel),
		...infoRow("상태", asset.statusReason ? `${labels.label("assetStatus", asset.status)} (사유: ${asset.statusReason})` : labels.label("assetStatus", asset.status)),
		...infoRow("비고", asset.note),
		...infoRow("변경", `${formatDateTime(asset.updatedAt)} ${asset.updatedBy || ""}`.trim()));
	const actions = document.getElementById("asset-actions");
	if (canOperate) {
		if (asset.status === "ACTIVE") {
			actions.append(actionButton("제품 등록", () => openSoftwareDialog(asset, null), "primary"));
		}
		actions.append(
			actionButton("수정·이관", () => openAssetDialog(asset)),
			actionButton(asset.status === "ACTIVE" ? "폐기" : "사용으로", () => openAssetStatus(asset)));
	}
	if (canAdmin) {
		actions.append(actionButton("삭제", () => deleteAsset(asset), "danger"));
	}
	const hints = [];
	if (asset.assetType === "LOGICAL") {
		hints.push("임시 논리 자산입니다. 실제 서버를 알게 되면 설치 제품을 [이동]으로 같은 시스템의 실제 자산에 옮기세요.");
	}
	if (asset.systemStatus === "RETIRED") {
		hints.push("폐기한 시스템의 자산입니다.");
	}
	setText(document.getElementById("asset-hint"), hints.join(" "));
}

function renderSoftware(asset, items) {
	clear(softwareBody);
	document.getElementById("software-empty").hidden = items.length > 0;
	for (const item of items) {
		const product = el("td", { className: "cell-stack" },
			el("div", {}, `${item.vendorRaw} / ${item.productRaw}`),
			el("div", {}, item.productLabel
				? badge(`표준: ${item.productLabel}${item.productStatus === "ACTIVE" ? "" : " (사용 중지)"}`, "success")
				: badge(labels.label("mapping", item.mappingStatus), statusKind(item.mappingStatus))));
		const version = el("td", { className: "cell-stack" });
		if (item.versionStatus === "UNKNOWN") {
			version.append(badge("미확인", "warning"));
		} else {
			version.append(el("div", { className: "mono" }, item.versionRaw));
			if (item.versionMismatch) {
				version.append(el("div", {}, badge("비교 불가", "warning")));
			}
		}
		const extra = [item.edition, item.build, item.patch].filter(Boolean).join(" · ");
		if (extra) {
			version.append(el("div", { className: "form-hint" }, extra));
		}
		const where = el("td", { className: "cell-stack" });
		for (const text of [item.installPath, item.packageName, item.ports.length ? `포트 ${item.ports.join(", ")}` : null]) {
			if (text) {
				where.append(el("div", {}, text));
			}
		}
		if (!where.firstChild) {
			where.append("-");
		}
		const check = el("td", {}, item.checkEnabled ? "포함" : el("span", { title: item.excludeReason || "" }, badge("제외", "neutral")));
		const ops = el("td", { className: "nowrap" });
		ops.append(actionButton("이력", () => openSoftwareHistory(item)));
		if (canOperate && asset.status === "ACTIVE") {
			ops.append(" ", actionButton("수정", () => openSoftwareDialog(asset, item)), " ",
				actionButton("상태", () => openSoftwareStatus(item)));
			if (asset.assetType === "LOGICAL") {
				ops.append(" ", actionButton("이동", () => openMoveDialog(asset, item)));
			}
		}
		softwareBody.append(el("tr", {},
			product,
			el("td", {}, item.categoryLabel || item.categoryCode),
			version,
			where,
			el("td", {}, badge(labels.label("softwareStatus", item.status), statusKind(item.status))),
			check,
			el("td", { className: "nowrap" }, item.verifiedUnknown ? "미상" : formatDate(item.verifiedOn)),
			el("td", {}, labels.label("source", item.effectiveSource)),
			ops));
	}
}

async function refresh() {
	await loadAssets();
	if (selectedAssetId) {
		await showAsset(selectedAssetId);
	}
}

// ------------------------------------------------------------------ 대화상자 공통

function bindDialog(dialog, form) {
	let handler = null;
	dialog.addEventListener("click", (event) => {
		if (event.target.closest("[data-close]")) {
			closeDialog(dialog);
		}
	});
	form.addEventListener("submit", (event) => {
		event.preventDefault();
		const submit = form.querySelector('button[type="submit"]');
		withBusyButton(submit, async () => {
			if (handler) {
				await handler();
			}
		});
	});
	return {
		open(onSubmit, initialFocus) {
			handler = onSubmit;
			clearFieldErrors(form);
			openDialog(dialog, { initialFocus });
		},
		close() {
			closeDialog(dialog);
		},
	};
}

function value(form, name) {
	const field = form.elements.namedItem(name);
	return field ? String(field.value || "").trim() : "";
}

function nullable(text) {
	return text === "" ? null : text;
}

/** 쉼표·공백으로 나눈 포트. 숫자가 아닌 값이 있으면 null. */
function parsePorts(text) {
	if (text === "") {
		return [];
	}
	const parts = text.split(/[\s,]+/).filter(Boolean);
	const ports = parts.map((p) => (/^[0-9]{1,5}$/.test(p) ? Number.parseInt(p, 10) : Number.NaN));
	return ports.some((p) => Number.isNaN(p)) ? null : ports;
}

function bindUnknown(checkbox, input) {
	const sync = () => {
		input.disabled = checkbox.checked;
		if (checkbox.checked) {
			input.value = "";
		}
	};
	checkbox.addEventListener("change", sync);
	return sync;
}

// ------------------------------------------------------------------ 자산 등록·수정

const assetForm = document.getElementById("asset-form");
const assetDlg = bindDialog(document.getElementById("asset-dialog"), assetForm);
const osEnabled = document.getElementById("asset-os-enabled");
const osFields = document.getElementById("asset-os-fields");
const osVersionUnknown = document.getElementById("os-versionUnknown");
const osVerifiedUnknown = document.getElementById("os-verifiedUnknown");
const syncOsVersion = bindUnknown(osVersionUnknown, document.getElementById("os-versionRaw"));
const syncOsVerified = bindUnknown(osVerifiedUnknown, document.getElementById("os-verifiedOn"));
osEnabled.addEventListener("change", () => {
	osFields.hidden = !osEnabled.checked;
});

function fillSystemSelect(select, currentSystemId) {
	clear(select);
	select.append(el("option", { value: "" }, "선택"));
	for (const company of tree.companies) {
		for (const team of tree.teams.filter((t) => t.companyId === company.id)) {
			const systems = tree.systems.filter((s) => s.teamId === team.id && (s.status !== "RETIRED" || s.id === currentSystemId));
			if (systems.length === 0) {
				continue;
			}
			const group = el("optgroup", { label: `${company.name} / ${team.name}` });
			for (const system of systems) {
				group.append(el("option", { value: system.id }, `${system.systemCode} ${system.name}`));
			}
			select.append(group);
		}
	}
}

function openAssetDialog(asset) {
	const creating = !asset;
	setText(document.getElementById("asset-dialog-title"), creating ? "자산 등록" : "자산 수정·이관");
	setText(document.getElementById("asset-code-view"), creating ? "자산 코드는 저장할 때 자동으로 정해지며 바꿀 수 없습니다." : `자산 코드 ${asset.assetCode} (변경 불가)`);
	document.getElementById("asset-reason-field").hidden = creating;
	document.getElementById("asset-os").hidden = !creating;
	const systemSelect = assetForm.elements.namedItem("systemId");
	fillSystemSelect(systemSelect, asset ? asset.systemId : null);
	const typeSelect = assetForm.elements.namedItem("assetType");
	fillSelect(typeSelect, assetTypes.filter((t) => t.active || (asset && t.code === asset.assetType))
		.map((t) => ({ value: t.code, label: t.code === "LOGICAL" ? `${t.label}(시스템 단위로만 아는 제품)` : t.label })), "선택");
	systemSelect.value = asset ? asset.systemId : filterValues().systemId;
	typeSelect.value = asset ? asset.assetType : "";
	assetForm.elements.namedItem("hostname").value = asset ? asset.hostname : "";
	assetForm.elements.namedItem("role").value = asset && asset.role ? asset.role : "";
	assetForm.elements.namedItem("ipAddresses").value = asset ? asset.ipAddresses.join("\n") : "";
	assetForm.elements.namedItem("note").value = asset && asset.note ? asset.note : "";
	assetForm.elements.namedItem("reason").value = "";
	osEnabled.checked = false;
	osFields.hidden = true;
	for (const name of ["os.vendorRaw", "os.productRaw", "os.versionRaw", "os.build", "os.architecture"]) {
		assetForm.elements.namedItem(name).value = "";
	}
	assetForm.elements.namedItem("os.verifiedOn").value = todayDate();
	osVersionUnknown.checked = false;
	osVerifiedUnknown.checked = false;
	syncOsVersion();
	syncOsVerified();
	assetDlg.open(async () => {
		const ips = value(assetForm, "ipAddresses").split(/[\s,]+/).filter(Boolean);
		const body = {
			systemId: nullable(value(assetForm, "systemId")),
			hostname: value(assetForm, "hostname"),
			assetType: nullable(value(assetForm, "assetType")),
			role: value(assetForm, "role"),
			ipAddresses: ips,
			note: value(assetForm, "note"),
			reason: creating ? null : value(assetForm, "reason"),
			expectedRowVersion: asset ? asset.rowVersion : null,
			os: creating && osEnabled.checked ? {
				vendorRaw: value(assetForm, "os.vendorRaw"),
				productRaw: value(assetForm, "os.productRaw"),
				versionRaw: nullable(value(assetForm, "os.versionRaw")),
				versionUnknown: osVersionUnknown.checked,
				build: value(assetForm, "os.build"),
				architecture: value(assetForm, "os.architecture"),
				verifiedOn: nullable(value(assetForm, "os.verifiedOn")),
				verifiedUnknown: osVerifiedUnknown.checked,
			} : null,
		};
		try {
			const saved = await apiFetch(creating ? "/api/v1/inventory/assets" : `/api/v1/inventory/assets/${encodeURIComponent(asset.id)}`,
				{ method: creating ? "POST" : "PUT", body });
			assetDlg.close();
			notifySaved(`자산 ${saved.item.assetCode}을(를) 저장했습니다.`, saved.warnings);
			selectedAssetId = saved.item.id;
			await refresh();
		} catch (error) {
			showSaveError(assetForm, error);
		}
	}, creating ? systemSelect : assetForm.elements.namedItem("hostname"));
}

document.getElementById("add-asset")?.addEventListener("click", () => {
	if (!tree.systems.some((s) => s.status !== "RETIRED")) {
		toast("자산을 등록할 시스템이 없습니다. 회사·팀·시스템 화면에서 먼저 등록하세요.", "warning");
		return;
	}
	openAssetDialog(null);
});

// ------------------------------------------------------------------ 상태 변경(자산·설치 제품 공통 대화상자)

const statusForm = document.getElementById("status-form");
const statusDlg = bindDialog(document.getElementById("status-dialog"), statusForm);
const softwareStatusFields = document.getElementById("status-software-fields");

function openAssetStatus(asset) {
	const next = asset.status === "ACTIVE" ? "RETIRED" : "ACTIVE";
	setText(document.getElementById("status-target"), `자산 ${asset.assetCode} ${asset.hostname}`);
	setText(document.getElementById("status-impact"), next === "RETIRED"
		? `설치 제품 ${asset.softwareCount}건의 상태는 바뀌지 않습니다. 폐기한 자산은 새 점검에서 빠지며 과거 결과는 그대로입니다.` : "");
	softwareStatusFields.hidden = true;
	const select = statusForm.elements.namedItem("status");
	fillSelect(select, [{ value: next, label: labels.label("assetStatus", next) }]);
	statusForm.elements.namedItem("reason").value = "";
	document.getElementById("status-reason-mark").hidden = next !== "RETIRED";
	statusDlg.open(async () => {
		const reason = value(statusForm, "reason");
		if (next === "RETIRED" && reason === "") {
			showFieldErrors(statusForm, [{ field: "reason", message: "폐기 사유를 입력해 주세요." }]);
			return;
		}
		try {
			await apiFetch(`/api/v1/inventory/assets/${encodeURIComponent(asset.id)}/status`,
				{ method: "PATCH", body: { status: next, reason, expectedRowVersion: asset.rowVersion } });
			statusDlg.close();
			toast("자산 상태를 바꿨습니다.");
			announce("자산 상태를 바꿨습니다.");
			await refresh();
		} catch (error) {
			showSaveError(statusForm, error);
		}
	}, select);
}

function openSoftwareStatus(item) {
	setText(document.getElementById("status-target"), `${item.vendorRaw} / ${item.productRaw} ${item.versionRaw || "(버전 미확인)"}`);
	setText(document.getElementById("status-impact"), "미사용은 부재를 확인한 근거가, 점검 제외는 사유가 필요합니다. 설치 제품은 삭제하지 않습니다.");
	softwareStatusFields.hidden = false;
	const select = statusForm.elements.namedItem("status");
	fillSelect(select, ["IN_USE", "NOT_USED", "RETIRED"].map((s) => ({ value: s, label: labels.label("softwareStatus", s) })));
	select.value = item.status;
	const checkEnabled = document.getElementById("status-checkEnabled");
	checkEnabled.checked = item.checkEnabled;
	statusForm.elements.namedItem("excludeReason").value = item.excludeReason || "";
	statusForm.elements.namedItem("evidence").value = item.evidence || "";
	statusForm.elements.namedItem("reason").value = "";
	document.getElementById("status-reason-mark").hidden = true;
	statusDlg.open(async () => {
		try {
			await apiFetch(`/api/v1/inventory/software/${encodeURIComponent(item.id)}/status`, {
				method: "PATCH",
				body: {
					status: select.value,
					checkEnabled: checkEnabled.checked,
					excludeReason: checkEnabled.checked ? null : value(statusForm, "excludeReason"),
					evidence: value(statusForm, "evidence"),
					reason: value(statusForm, "reason"),
					expectedRowVersion: item.rowVersion,
				},
			});
			statusDlg.close();
			toast("설치 제품 상태를 바꿨습니다.");
			announce("설치 제품 상태를 바꿨습니다.");
			await refresh();
		} catch (error) {
			showSaveError(statusForm, error);
		}
	}, select);
}

// ------------------------------------------------------------------ 설치 제품 등록·수정(공통 입력)

const softwareForm = document.getElementById("software-form");
const softwareDlg = bindDialog(document.getElementById("software-dialog"), softwareForm);
const productHidden = document.getElementById("software-productId");
const productCurrent = document.getElementById("software-product-current");
const picker = canOperate ? createPicker({
	input: document.getElementById("software-product-q"),
	button: document.getElementById("software-product-search"),
	results: document.getElementById("software-product-results"),
	current: productCurrent,
	hidden: productHidden,
}) : null;
document.getElementById("software-product-clear").addEventListener("click", () => {
	picker?.reset("고르지 않음(원문 이름으로 자동 확인)");
});
const versionUnknown = document.getElementById("software-versionUnknown");
const verifiedUnknown = document.getElementById("software-verifiedUnknown");
const checkEnabledBox = document.getElementById("software-checkEnabled");
const syncVersion = bindUnknown(versionUnknown, document.getElementById("software-versionRaw"));
const syncVerified = bindUnknown(verifiedUnknown, document.getElementById("software-verifiedOn"));
const excludeInput = document.getElementById("software-excludeReason");
const syncExclude = () => {
	excludeInput.disabled = checkEnabledBox.checked;
	if (checkEnabledBox.checked) {
		excludeInput.value = "";
	}
};
checkEnabledBox.addEventListener("change", syncExclude);

const SOFTWARE_TEXT_FIELDS = ["vendorRaw", "productRaw", "versionRaw", "edition", "build", "patch", "architecture",
	"packageName", "installPath", "cpe", "purl", "excludeReason", "evidence", "verifiedOn", "note"];

function openSoftwareDialog(asset, item) {
	const creating = !item;
	setText(document.getElementById("software-dialog-title"), creating ? "설치 제품 등록" : "설치 제품 수정");
	setText(document.getElementById("software-asset-view"), `자산 ${asset.assetCode} ${asset.hostname} (${asset.systemCode} ${asset.systemName})`);
	document.getElementById("software-reason-field").hidden = creating;
	const categorySelect = softwareForm.elements.namedItem("categoryCode");
	fillSelect(categorySelect, categories.filter((c) => c.active || (item && c.code === item.categoryCode))
		.map((c) => ({ value: c.code, label: c.label })), "선택");
	for (const name of SOFTWARE_TEXT_FIELDS) {
		softwareForm.elements.namedItem(name).value = item && item[name] ? item[name] : "";
	}
	softwareForm.elements.namedItem("ports").value = item ? item.ports.join(", ") : "";
	categorySelect.value = item ? item.categoryCode : "";
	softwareForm.elements.namedItem("status").value = item ? item.status : "IN_USE";
	softwareForm.elements.namedItem("reason").value = "";
	versionUnknown.checked = item ? item.versionStatus === "UNKNOWN" : false;
	verifiedUnknown.checked = item ? item.verifiedUnknown : false;
	checkEnabledBox.checked = item ? item.checkEnabled : true;
	if (!item) {
		softwareForm.elements.namedItem("verifiedOn").value = todayDate();
	}
	syncVersion();
	syncVerified();
	syncExclude();
	picker?.reset("고르지 않음(원문 이름으로 자동 확인)");
	if (item && item.productId) {
		productHidden.value = item.productId;
		setText(productCurrent, `선택: ${item.productLabel}`);
	}
	softwareDlg.open(async () => {
		const ports = parsePorts(value(softwareForm, "ports"));
		if (ports === null) {
			showFieldErrors(softwareForm, [{ field: "ports", message: "포트는 1~65535 숫자를 쉼표로 나눠 적습니다." }]);
			return;
		}
		const input = { productId: nullable(productHidden.value), ports, versionUnknown: versionUnknown.checked,
			verifiedUnknown: verifiedUnknown.checked, checkEnabled: checkEnabledBox.checked,
			categoryCode: nullable(value(softwareForm, "categoryCode")), status: value(softwareForm, "status") };
		for (const name of SOFTWARE_TEXT_FIELDS) {
			input[name] = nullable(value(softwareForm, name));
		}
		const body = {
			softwareId: item ? item.id : null,
			assetId: asset.id,
			software: input,
			reason: creating ? null : value(softwareForm, "reason"),
			expectedRowVersion: item ? item.rowVersion : null,
		};
		try {
			const saved = await apiFetch("/api/v1/inventory/manual", { method: "POST", body });
			softwareDlg.close();
			notifySaved("설치 제품을 저장했습니다.", saved.warnings);
			await refresh();
		} catch (error) {
			showSaveError(softwareForm, error);
		}
	}, softwareForm.elements.namedItem("vendorRaw"));
}

// ------------------------------------------------------------------ 논리 자산 -> 실제 자산 이동

const moveForm = document.getElementById("move-form");
const moveDlg = bindDialog(document.getElementById("move-dialog"), moveForm);

async function openMoveDialog(asset, item) {
	setText(document.getElementById("move-target"), `${item.vendorRaw} / ${item.productRaw} (${asset.assetCode} ${asset.hostname})`);
	const select = moveForm.elements.namedItem("targetAssetId");
	fillSelect(select, [], "불러오는 중");
	moveForm.elements.namedItem("reason").value = "";
	moveDlg.open(async () => {
		try {
			await apiFetch(`/api/v1/inventory/software/${encodeURIComponent(item.id)}/move`, {
				method: "POST",
				body: { targetAssetId: nullable(select.value), reason: value(moveForm, "reason"), expectedRowVersion: item.rowVersion },
			});
			moveDlg.close();
			toast("설치 제품을 옮겼습니다.");
			announce("설치 제품을 옮겼습니다.");
			await refresh();
		} catch (error) {
			showSaveError(moveForm, error);
		}
	}, select);
	try {
		const data = await apiFetch("/api/v1/inventory/assets", { query: { systemId: asset.systemId, status: "ACTIVE", sort: "hostname,asc", size: 100 } });
		const targets = data.items.filter((a) => a.id !== asset.id && a.assetType !== "LOGICAL");
		fillSelect(select, targets.map((a) => ({ value: a.id, label: `${a.assetCode} ${a.hostname}` })), targets.length ? "선택" : "옮길 실제 자산이 없습니다");
	} catch (error) {
		fillSelect(select, [], "자산 목록을 불러오지 못했습니다");
		toast(describeApiError(error), "danger", error.traceId);
	}
}

// ------------------------------------------------------------------ 설치 제품 이력·자산 삭제

const historyDialog = document.getElementById("history-dialog");
historyDialog.addEventListener("click", (event) => {
	if (event.target.closest("[data-close]")) {
		closeDialog(historyDialog);
	}
});

async function openSoftwareHistory(item) {
	setText(document.getElementById("history-target"), `${item.vendorRaw} / ${item.productRaw}`);
	const box = document.getElementById("software-history");
	clear(box).append(el("p", { className: "form-hint" }, "불러오는 중입니다."));
	openDialog(historyDialog);
	try {
		const data = await apiFetch(`/api/v1/inventory/software/${encodeURIComponent(item.id)}`);
		renderHistory(box, data.history);
	} catch (error) {
		clear(box).append(el("p", { className: "form-error" }, describeApiError(error)));
	}
}

async function deleteAsset(asset) {
	// 설치 제품이 있으면 폐기 자산만 삭제되며 설치 제품도 함께 지운다(D-066). 사용 중이면 서버가 409로 먼저 폐기하라고 안내한다.
	const withSoftware = asset.softwareCount > 0 && asset.status === "RETIRED" ? ` 설치 제품 ${asset.softwareCount}건도 함께 삭제됩니다.` : "";
	setText(document.getElementById("delete-target"), `자산 ${asset.assetCode} ${asset.hostname}을(를) 삭제합니다.${withSoftware}`);
	if (!(await confirmDialog(document.getElementById("delete-dialog")))) {
		return;
	}
	try {
		await apiFetch(`/api/v1/inventory/assets/${encodeURIComponent(asset.id)}`, { method: "DELETE", query: { expectedRowVersion: asset.rowVersion } });
		toast("자산을 삭제했습니다.");
		announce("자산을 삭제했습니다.");
		selectedAssetId = null;
		detail.hidden = true;
		await loadAssets();
	} catch (error) {
		const message = error.fieldErrors && error.fieldErrors[0] ? error.fieldErrors[0].message : describeApiError(error);
		toast(message, "danger", error.traceId);
	}
}

// ------------------------------------------------------------------ 시작

(async () => {
	try {
		await loadReference();
		applySystemParam();
	} catch (error) {
		toast("검색 조건 목록을 불러오지 못했습니다. " + describeApiError(error), "danger", error.traceId);
	}
	await loadAssets();
	tabs.selectTab(document.getElementById("atab-software"));
})();
