/*
 * sub01 SCR-07 회사·팀·시스템 관리(DEV-03-01, D-063).
 * - 트리: GET /api/v1/org/tree. 회사·팀을 고르면 오른쪽 목록을 그 범위로 거르고 상세를 보인다.
 * - 목록: GET /api/v1/systems(허용 필드 정렬, 20/50/100). 행을 고르면 시스템 상세·이력.
 * - 변경: POST·PUT /api/v1/companies|teams|systems, PATCH .../status, DELETE(관리자). 동시 수정은 expectedRowVersion(409).
 * 서버 값은 textContent로만 넣는다. 버튼 표시는 편의이며 권한은 서버가 검사한다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { badge, createSortablePager, fillSelect, infoRow, labels, notifySaved, renderHistory, showSaveError, statusKind } from "./inventory-common.js";

const page = document.getElementById("systems-page");
const canOperate = page.getAttribute("data-can-operate") === "true";
const canAdmin = page.getAttribute("data-can-admin") === "true";

const treeBox = document.getElementById("org-tree");
const treeState = document.getElementById("org-tree-state");
const showInactive = document.getElementById("tree-show-inactive");
const filterForm = document.getElementById("system-filter");
const queryError = document.getElementById("system-query-error");
const table = document.getElementById("system-table");
const tbody = table.querySelector("tbody");
const listState = document.getElementById("system-state");
const detail = document.getElementById("detail");

let tree = { companies: [], teams: [], systems: [] };
/** 목록 범위: ALL | COMPANY | TEAM */
let scope = { type: "ALL", id: null };
/** 상세에 보이는 대상: {type, id} */
let selected = null;
let listSeq = 0;

const pager = createSortablePager({
	table,
	sizeSelect: document.getElementById("system-page-size"),
	prev: document.getElementById("system-prev"),
	next: document.getElementById("system-next"),
	info: document.getElementById("system-page-info"),
	onChange: () => loadSystems(),
});

// ------------------------------------------------------------------ 트리

async function loadTree() {
	treeState.hidden = false;
	clear(treeState).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
	try {
		tree = await apiFetch("/api/v1/org/tree");
		treeState.hidden = true;
		renderTree();
	} catch (error) {
		clear(treeState).append(el("p", { className: "state__title" }, "조직을 불러오지 못했습니다."), el("p", {}, describeApiError(error)));
	}
}

function treeButton(kind, id, text, meta) {
	const current = selected && selected.type === kind && selected.id === id;
	return el("button", { type: "button", "data-kind": kind, "data-id": id, "aria-current": current ? "true" : null },
		text, meta ? el("span", { className: "org-tree__meta" }, meta) : null);
}

function renderTree() {
	clear(treeBox);
	const all = showInactive.checked;
	document.getElementById("tree-all").setAttribute("aria-pressed", scope.type === "ALL" ? "true" : "false");
	const companies = tree.companies.filter((c) => all || c.status === "ACTIVE");
	if (tree.companies.length === 0) {
		treeBox.append(el("li", { className: "form-hint" }, canOperate ? "등록된 회사가 없습니다. [회사+]로 시작하세요." : "등록된 회사가 없습니다."));
		return;
	}
	for (const company of companies) {
		const teams = tree.teams.filter((t) => t.companyId === company.id && (all || t.status === "ACTIVE"));
		const teamList = el("ul", {});
		for (const team of teams) {
			const systems = tree.systems.filter((s) => s.teamId === team.id && (all || s.status !== "RETIRED"));
			const systemList = el("ul", {});
			for (const system of systems) {
				const meta = system.status === "OPERATING" ? null : labels.label("systemStatus", system.status);
				systemList.append(el("li", {}, treeButton("SYSTEM", system.id, `${system.systemCode} ${system.name}`, meta)));
			}
			// 팀 옆 숫자는 트리에 보이는 시스템 수다. 체크하지 않으면 폐기 시스템을 빼며 오른쪽 목록과 같은 기준이다(D-066).
			teamList.append(el("li", {}, treeButton("TEAM", team.id, team.name,
				team.status === "ACTIVE" ? `(${systems.length})` : `미사용 (${systems.length})`), systems.length ? systemList : null));
		}
		treeBox.append(el("li", {}, treeButton("COMPANY", company.id, company.name,
			company.status === "ACTIVE" ? null : "미사용"), teams.length ? teamList : null));
	}
}

treeBox.addEventListener("click", (event) => {
	const button = event.target.closest("button[data-kind]");
	if (!button) {
		return;
	}
	const kind = button.getAttribute("data-kind");
	const id = button.getAttribute("data-id");
	if (kind === "COMPANY" || kind === "TEAM") {
		scope = { type: kind, id };
		document.getElementById("tree-all").setAttribute("aria-pressed", "false");
		pager.reset();
		loadSystems();
	}
	showDetail(kind, id);
});

document.getElementById("tree-all").addEventListener("click", () => {
	scope = { type: "ALL", id: null };
	selected = null;
	detail.hidden = true;
	renderTree();
	pager.reset();
	loadSystems();
});

// 체크 여부를 트리와 오른쪽 목록에 함께 적용한다(목록은 운영 상태를 따로 고르지 않았을 때만 폐기 제외, D-066).
showInactive.addEventListener("change", () => {
	renderTree();
	pager.reset();
	loadSystems();
});

function scopeLabel() {
	if (scope.type === "COMPANY") {
		const company = tree.companies.find((c) => c.id === scope.id);
		return company ? `회사: ${company.name}` : "";
	}
	if (scope.type === "TEAM") {
		const team = tree.teams.find((t) => t.id === scope.id);
		return team ? `팀: ${team.companyName} / ${team.name}` : "";
	}
	return "전체";
}

// ------------------------------------------------------------------ 목록

function filterValues() {
	const data = new FormData(filterForm);
	return {
		q: String(data.get("q") || "").trim(),
		environment: String(data.get("environment") || ""),
		status: String(data.get("status") || ""),
	};
}

async function loadSystems() {
	const current = ++listSeq;
	clear(tbody);
	queryError.hidden = true;
	listState.hidden = false;
	clear(listState).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
	pager.loading();
	setText(document.getElementById("system-scope"), scopeLabel());
	try {
		const data = await apiFetch("/api/v1/systems", {
			query: {
				...filterValues(),
				companyId: scope.type === "COMPANY" ? scope.id : null,
				teamId: scope.type === "TEAM" ? scope.id : null,
				includeRetired: showInactive.checked,
				...pager.query(),
			},
		});
		if (current !== listSeq) {
			return;
		}
		for (const item of data.items) {
			tbody.append(systemRow(item));
		}
		listState.hidden = data.items.length > 0;
		clear(listState);
		if (data.items.length === 0) {
			listState.append(el("p", { className: "state__title" }, "조건에 맞는 시스템이 없습니다."));
		}
		setText(document.getElementById("system-count"), `${data.total.toLocaleString("ko-KR")}건`);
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

function systemRow(item) {
	const row = el("tr", { className: selected && selected.type === "SYSTEM" && selected.id === item.id ? "is-selected" : null },
		el("td", { className: "mono" }, el("button", { type: "button", className: "link-button", "data-system": item.id }, item.systemCode)),
		el("td", {}, item.name),
		el("td", {}, `${item.companyName} / ${item.teamName}`),
		el("td", {}, labels.label("environment", item.environment)),
		el("td", {}, badge(labels.label("systemStatus", item.status), statusKind(item.status))),
		el("td", { className: "num" }, String(item.assetCount)),
		el("td", { className: "num" }, String(item.softwareCount)),
		el("td", { className: "nowrap" }, formatDateTime(item.updatedAt)));
	row.setAttribute("data-row-id", item.id);
	return row;
}

tbody.addEventListener("click", (event) => {
	const button = event.target.closest("[data-system]");
	if (button) {
		showDetail("SYSTEM", button.getAttribute("data-system"));
	}
});

filterForm.addEventListener("submit", (event) => {
	event.preventDefault();
	pager.reset();
	loadSystems();
});

document.getElementById("filter-reset").addEventListener("click", () => {
	filterForm.reset();
	pager.reset();
	loadSystems();
});

// ------------------------------------------------------------------ 상세

async function showDetail(kind, id) {
	selected = { type: kind, id };
	renderTree();
	for (const row of tbody.querySelectorAll("tr[data-row-id]")) {
		row.classList.toggle("is-selected", kind === "SYSTEM" && row.getAttribute("data-row-id") === id);
	}
	detail.hidden = false;
	const info = document.getElementById("detail-info");
	const actions = document.getElementById("detail-actions");
	const history = document.getElementById("detail-history");
	clear(info);
	clear(actions);
	clear(history);
	setText(document.getElementById("detail-hint"), "");
	setText(document.getElementById("detail-title"), "불러오는 중입니다.");
	try {
		if (kind === "COMPANY") {
			const data = await apiFetch(`/api/v1/companies/${encodeURIComponent(id)}`);
			renderCompany(data.company);
			renderHistory(history, data.history);
		} else if (kind === "TEAM") {
			const data = await apiFetch(`/api/v1/teams/${encodeURIComponent(id)}`);
			renderTeam(data.team);
			renderHistory(history, data.history);
		} else {
			const data = await apiFetch(`/api/v1/systems/${encodeURIComponent(id)}`);
			renderSystem(data.system);
			renderHistory(history, data.history);
		}
	} catch (error) {
		setText(document.getElementById("detail-title"), "상세를 불러오지 못했습니다.");
		setText(document.getElementById("detail-hint"), describeApiError(error));
	}
}

function actionButton(label, handler, kind = "secondary") {
	const button = el("button", { type: "button", className: `button button--${kind} button--small` }, label);
	button.addEventListener("click", () => handler(button));
	return button;
}

function renderCompany(company) {
	const title = document.getElementById("detail-title");
	clear(title).append(`회사: ${company.name} `, badge(labels.label("orgStatus", company.status), statusKind(company.status)));
	document.getElementById("detail-info").append(
		...infoRow("팀 수", String(company.teamCount)),
		...infoRow("비고", company.note),
		...infoRow("변경", `${formatDateTime(company.updatedAt)} ${company.updatedBy || ""}`.trim()));
	const actions = document.getElementById("detail-actions");
	if (canOperate) {
		actions.append(
			actionButton("수정", () => openOrgDialog("COMPANY", company)),
			actionButton(company.status === "ACTIVE" ? "미사용으로" : "사용으로", () => openOrgStatus("COMPANY", company)));
	}
	if (canAdmin) {
		actions.append(actionButton("삭제", () => deleteItem("COMPANY", company, `회사 '${company.name}'`), "danger"));
	}
	if (company.status !== "ACTIVE") {
		setText(document.getElementById("detail-hint"), "미사용 회사에는 팀을 새로 등록할 수 없습니다.");
	}
}

/** 팀 상세의 시스템 수: 전체와 그중 폐기 수를 함께 보인다. */
function teamSystemCountText(team) {
	const retired = tree.systems.filter((s) => s.teamId === team.id && s.status === "RETIRED").length;
	return retired > 0 ? `${team.systemCount} (폐기 ${retired} 포함)` : String(team.systemCount);
}

function renderTeam(team) {
	const title = document.getElementById("detail-title");
	clear(title).append(`팀: ${team.name} `, badge(labels.label("orgStatus", team.status), statusKind(team.status)));
	document.getElementById("detail-info").append(
		...infoRow("회사", team.companyName),
		...infoRow("시스템 수", teamSystemCountText(team)),
		...infoRow("비고", team.note),
		...infoRow("변경", `${formatDateTime(team.updatedAt)} ${team.updatedBy || ""}`.trim()));
	const actions = document.getElementById("detail-actions");
	if (canOperate) {
		actions.append(
			actionButton("수정", () => openOrgDialog("TEAM", team)),
			actionButton(team.status === "ACTIVE" ? "미사용으로" : "사용으로", () => openOrgStatus("TEAM", team)));
	}
	if (canAdmin) {
		actions.append(actionButton("삭제", () => deleteItem("TEAM", team, `팀 '${team.name}'`), "danger"));
	}
	if (team.status !== "ACTIVE") {
		setText(document.getElementById("detail-hint"), "미사용 팀에는 시스템을 새로 등록하거나 이관할 수 없습니다.");
	}
}

function renderSystem(system) {
	const title = document.getElementById("detail-title");
	clear(title).append(`${system.systemCode} ${system.name} `, badge(labels.label("systemStatus", system.status), statusKind(system.status)));
	const inventoryLink = el("a", { href: `${contextPath()}/vuln/inventory?systemId=${encodeURIComponent(system.id)}` },
		`자산 ${system.assetCount}건 · 제품 ${system.softwareCount}건 보기`);
	document.getElementById("detail-info").append(
		...infoRow("시스템 코드", system.systemCode),
		...infoRow("회사 / 팀", `${system.companyName} / ${system.teamName}`),
		...infoRow("환경", labels.label("environment", system.environment)),
		...infoRow("운영 상태", system.statusReason
			? `${labels.label("systemStatus", system.status)} (사유: ${system.statusReason})`
			: labels.label("systemStatus", system.status)),
		...infoRow("중요도", labels.label("criticality", system.criticality)),
		...infoRow("담당자", system.manager),
		...infoRow("비고", system.note),
		...infoRow("소속 자산·제품", inventoryLink),
		...infoRow("등록", formatDateTime(system.createdAt)),
		...infoRow("변경", `${formatDateTime(system.updatedAt)} ${system.updatedBy || ""}`.trim()));
	const actions = document.getElementById("detail-actions");
	if (canOperate) {
		actions.append(
			actionButton("수정·이관", () => openSystemDialog(system)),
			actionButton("상태 변경", () => openSystemStatus(system)));
	}
	if (canAdmin) {
		actions.append(actionButton("삭제", () => deleteItem("SYSTEM", system, `시스템 ${system.systemCode} '${system.name}'`), "danger"));
	}
	if (system.status === "RETIRED") {
		setText(document.getElementById("detail-hint"), "폐기한 시스템은 새 점검에서 빠지며 과거 결과는 그대로 조회됩니다. 새 자산을 등록할 수 없습니다.");
	}
}

async function refreshAll() {
	await loadTree();
	await loadSystems();
	if (selected) {
		await showDetail(selected.type, selected.id);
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

/**
 * 기호만 다른 비슷한 이름이 있으면 서버가 409 CONFIRMATION_REQUIRED로 확인을 요구한다(D-065).
 * 확인을 받으면 confirmSimilar=true로 다시 보낸다. 취소하면 null.
 * @param {(confirmSimilar: boolean) => Promise<any>} send
 */
async function sendConfirmingSimilar(send) {
	try {
		return await send(false);
	} catch (error) {
		if (error.code !== "CONFIRMATION_REQUIRED") {
			throw error;
		}
		setText(document.getElementById("similar-message"), error.fieldErrors?.[0]?.message || "비슷한 이름이 있습니다.");
		if (!(await confirmDialog(document.getElementById("similar-dialog")))) {
			return null;
		}
		return send(true);
	}
}

const orgDialog = document.getElementById("org-dialog");
const orgForm = document.getElementById("org-form");
const org = bindDialog(orgDialog, orgForm);
const systemDialog = document.getElementById("system-dialog");
const systemForm = document.getElementById("system-form");
const sys = bindDialog(systemDialog, systemForm);
const statusDialog = document.getElementById("status-dialog");
const statusForm = document.getElementById("status-form");
const status = bindDialog(statusDialog, statusForm);

// ------------------------------------------------------------------ 회사·팀

function openOrgDialog(kind, item) {
	const isTeam = kind === "TEAM";
	const creating = !item;
	setText(document.getElementById("org-dialog-title"), `${isTeam ? "팀" : "회사"} ${creating ? "등록" : "수정"}`);
	const companyField = document.getElementById("org-company-field");
	const companySelect = document.getElementById("org-companyId");
	companyField.hidden = !(isTeam && creating);
	if (isTeam && creating) {
		const active = tree.companies.filter((c) => c.status === "ACTIVE");
		fillSelect(companySelect, active.map((c) => ({ value: c.id, label: c.name })), "선택");
		const preset = scope.type === "COMPANY" ? scope.id : scope.type === "TEAM" ? tree.teams.find((t) => t.id === scope.id)?.companyId : null;
		if (preset && active.some((c) => c.id === preset)) {
			companySelect.value = preset;
		}
	}
	orgForm.elements.namedItem("name").value = item ? item.name : "";
	orgForm.elements.namedItem("note").value = item && item.note ? item.note : "";
	const base = isTeam ? "/api/v1/teams" : "/api/v1/companies";
	org.open(async () => {
		const body = {
			companyId: isTeam && creating ? companySelect.value || null : null,
			name: orgForm.elements.namedItem("name").value,
			note: orgForm.elements.namedItem("note").value,
			expectedRowVersion: item ? item.rowVersion : null,
		};
		try {
			const saved = await sendConfirmingSimilar((confirmSimilar) => apiFetch(creating ? base : `${base}/${encodeURIComponent(item.id)}`,
				{ method: creating ? "POST" : "PUT", body: { ...body, confirmSimilar } }));
			if (!saved) {
				return;
			}
			org.close();
			notifySaved(`${isTeam ? "팀" : "회사"}을(를) 저장했습니다.`, saved.warnings);
			if (creating) {
				selected = { type: kind, id: saved.item.id };
			}
			await refreshAll();
		} catch (error) {
			showSaveError(orgForm, error);
		}
	}, orgForm.elements.namedItem(isTeam && creating ? "companyId" : "name"));
}

function openOrgStatus(kind, item) {
	const next = item.status === "ACTIVE" ? "INACTIVE" : "ACTIVE";
	openStatusDialog({
		target: `${kind === "TEAM" ? "팀" : "회사"} '${item.name}'`,
		impact: next === "INACTIVE"
			? "미사용으로 바꾸면 아래에 새로 등록·이관할 수 없습니다. 기존 하위 항목과 과거 점검 결과는 그대로입니다."
			: "",
		options: [{ value: next, label: labels.label("orgStatus", next) }],
		requiresReason: () => false,
		submit: (body) => apiFetch(`/api/v1/${kind === "TEAM" ? "teams" : "companies"}/${encodeURIComponent(item.id)}/status`,
			{ method: "PATCH", body: { ...body, expectedRowVersion: item.rowVersion } }),
	});
}

document.getElementById("add-company")?.addEventListener("click", () => openOrgDialog("COMPANY", null));
document.getElementById("add-team")?.addEventListener("click", () => {
	if (!tree.companies.some((c) => c.status === "ACTIVE")) {
		toast("사용 중인 회사가 없습니다. 회사를 먼저 등록하세요.", "warning");
		return;
	}
	openOrgDialog("TEAM", null);
});

// ------------------------------------------------------------------ 시스템

function fillTeamSelect(select, currentTeamId) {
	clear(select);
	select.append(el("option", { value: "" }, "선택"));
	for (const company of tree.companies) {
		const teams = tree.teams.filter((t) => t.companyId === company.id
			&& ((t.status === "ACTIVE" && company.status === "ACTIVE") || t.id === currentTeamId));
		if (teams.length === 0) {
			continue;
		}
		const group = el("optgroup", { label: company.name });
		for (const team of teams) {
			group.append(el("option", { value: team.id }, team.status === "ACTIVE" ? team.name : `${team.name} (미사용)`));
		}
		select.append(group);
	}
}

function openSystemDialog(item) {
	const creating = !item;
	setText(document.getElementById("system-dialog-title"), creating ? "시스템 등록" : "시스템 수정·이관");
	setText(document.getElementById("system-code-view"), creating ? "시스템 코드는 저장할 때 자동으로 정해지며 바꿀 수 없습니다." : `시스템 코드 ${item.systemCode} (변경 불가)`);
	document.getElementById("system-reason-field").hidden = creating;
	const teamSelect = document.getElementById("system-teamId");
	fillTeamSelect(teamSelect, item ? item.teamId : null);
	const values = item || {
		teamId: scope.type === "TEAM" ? scope.id : "",
		name: "", environment: "", criticality: "UNDECIDED", manager: "", note: "",
	};
	teamSelect.value = values.teamId || "";
	for (const key of ["name", "environment", "criticality", "manager", "note"]) {
		systemForm.elements.namedItem(key).value = values[key] || "";
	}
	systemForm.elements.namedItem("reason").value = "";
	sys.open(async () => {
		const body = {
			teamId: teamSelect.value || null,
			name: systemForm.elements.namedItem("name").value,
			environment: systemForm.elements.namedItem("environment").value,
			criticality: systemForm.elements.namedItem("criticality").value,
			manager: systemForm.elements.namedItem("manager").value,
			note: systemForm.elements.namedItem("note").value,
			reason: creating ? null : systemForm.elements.namedItem("reason").value,
			expectedRowVersion: item ? item.rowVersion : null,
		};
		try {
			const saved = await sendConfirmingSimilar((confirmSimilar) => apiFetch(creating ? "/api/v1/systems" : `/api/v1/systems/${encodeURIComponent(item.id)}`,
				{ method: creating ? "POST" : "PUT", body: { ...body, confirmSimilar } }));
			if (!saved) {
				return;
			}
			sys.close();
			notifySaved(`시스템 ${saved.item.systemCode}을(를) 저장했습니다.`, saved.warnings);
			selected = { type: "SYSTEM", id: saved.item.id };
			await refreshAll();
		} catch (error) {
			showSaveError(systemForm, error);
		}
	}, creating ? teamSelect : systemForm.elements.namedItem("name"));
}

function openSystemStatus(system) {
	const options = ["OPERATING", "SUSPENDED", "RETIRED"].filter((s) => s !== system.status)
		.map((s) => ({ value: s, label: labels.label("systemStatus", s) }));
	openStatusDialog({
		target: `시스템 ${system.systemCode} '${system.name}' (현재: ${labels.label("systemStatus", system.status)})`,
		impact: `소속 자산 ${system.assetCount}건, 설치 제품 ${system.softwareCount}건이 있습니다. 시스템 상태만 바뀌고 자산 상태는 그대로입니다. 폐기·중지한 시스템은 새 점검에서 빠지며 과거 결과는 그대로 조회됩니다.`,
		options,
		requiresReason: (value) => value === "SUSPENDED" || value === "RETIRED",
		submit: (body) => apiFetch(`/api/v1/systems/${encodeURIComponent(system.id)}/status`,
			{ method: "PATCH", body: { ...body, expectedRowVersion: system.rowVersion } }),
	});
}

document.getElementById("add-system")?.addEventListener("click", () => {
	if (!tree.teams.some((t) => t.status === "ACTIVE")) {
		toast("사용 중인 팀이 없습니다. 회사와 팀을 먼저 등록하세요.", "warning");
		return;
	}
	openSystemDialog(null);
});

// ------------------------------------------------------------------ 상태·삭제

function openStatusDialog({ target, impact, options, requiresReason, submit }) {
	setText(document.getElementById("status-target"), target);
	setText(document.getElementById("status-impact"), impact || "");
	const select = statusForm.elements.namedItem("status");
	fillSelect(select, options);
	const reason = statusForm.elements.namedItem("reason");
	reason.value = "";
	const mark = document.getElementById("status-reason-mark");
	const syncMark = () => {
		mark.hidden = !requiresReason(select.value);
	};
	select.onchange = syncMark;
	syncMark();
	status.open(async () => {
		if (requiresReason(select.value) && reason.value.trim() === "") {
			showFieldErrors(statusForm, [{ field: "reason", message: "사유를 입력해 주세요." }]);
			return;
		}
		try {
			await submit({ status: select.value, reason: reason.value });
			status.close();
			toast("상태를 바꿨습니다.");
			announce("상태를 바꿨습니다.");
			await refreshAll();
		} catch (error) {
			showSaveError(statusForm, error);
		}
	}, select);
}

async function deleteItem(kind, item, label) {
	setText(document.getElementById("delete-target"), `${label}을(를) 삭제합니다.`);
	if (!(await confirmDialog(document.getElementById("delete-dialog")))) {
		return;
	}
	const base = kind === "COMPANY" ? "companies" : kind === "TEAM" ? "teams" : "systems";
	try {
		await apiFetch(`/api/v1/${base}/${encodeURIComponent(item.id)}`, { method: "DELETE", query: { expectedRowVersion: item.rowVersion } });
		toast("삭제했습니다.");
		announce("삭제했습니다.");
		selected = null;
		detail.hidden = true;
		if (scope.id === item.id) {
			scope = { type: "ALL", id: null };
		}
		await refreshAll();
	} catch (error) {
		const message = error.fieldErrors && error.fieldErrors[0] ? error.fieldErrors[0].message : describeApiError(error);
		toast(message, "danger", error.traceId);
	}
}

// ------------------------------------------------------------------ 시작

loadTree().then(loadSystems);
