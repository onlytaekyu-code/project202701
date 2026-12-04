/*
 * sub01 SCR-04 편집·비교 탭과 재수신 연결(DEV-02-02·03, D-047, D-049, D-052). advisory-review.js가 만든다.
 * - 조회: GET /api/v1/advisory-revisions/{id}/draft (상태, 편집본, 표준 제품 이름, 이름 일치, 상충, 재수신 연결 행, 이전 승인판)
 * - 편집 시작 POST .../draft, 작업 내용 보관 PUT .../draft, 검토 완료 저장(검토 요청) .../submit,
 *   추가자료 필요 .../defer, 다시 열기 .../reopen, 재수신 연결 .../link·unlink,
 *   제품 등록 요청 .../product-requests(등록할 표준 제품 정보 포함, D-062)
 * - 관리자 승인·반려는 관리 > 요청 목록(vuln-requests.js)에서 한다(D-061). 이 탭은 위치만 안내한다.
 * - 모든 상태 변경은 expectedRowVersion을 보낸다. 409면 최신 상태를 다시 읽는다.
 * - 서버 오류 경로(products[0].conditions[1].upper 등)는 data-path가 같은 입력란에 표시하고 오류 요약에 모은다.
 * - 서버 값은 textContent로만 넣는다(dom.js el/setText). 화면은 판정하지 않는다. 승인 조건 검사는 서버가 한다.
 * - 판정(D-067, D-068): 서버가 준 flags를 "이 건에서 확인할 것"으로 보이고 해당 입력란으로 이동시킨다. 입력 필요·확인하지 않은
 *   확인 필요가 남으면 [검토 완료 저장]을 끈다(고친 뒤 보관하지 않은 편집이 있으면 켜 두고, 서버가 다시 검사한다).
 *   [확인함]은 편집본 acks에 넣고 보관할 때 서버가 반영한다. 판정은 저장한 편집본 기준이다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";

export const STATUS_LABELS = {
	NOT_EXTRACTED: "미추출",
	DRAFT: "초안",
	REVIEW_REQUIRED: "검토 요청",
	APPROVED: "승인",
	DEFERRED: "추가자료 필요",
	SUPERSEDED: "이전 승인판",
	LINKED: "재수신",
};

export const FLAG_LABELS = {
	BRANCH_ESTIMATED: "계열 추정",
	REVIEW_REQUIRED: "확인 필요",
	VENDOR_SPECIFIC: "제조사 고유 표기",
	WILDCARD: "자리표시(x)",
	UNPARSED: "해석 불가",
};

const CONFIRM_FLAGS = new Set(["BRANCH_ESTIMATED", "REVIEW_REQUIRED"]);
const KIND_LABELS = { RANGE: "범위", EXACT: "정확히", BRANCH_ALL: "계열 전체", RAW_ONLY: "원문만" };
const ORIGIN_LABELS = { EXTRACTED: "본문 추출", MANUAL: "직접 추가" };
const SCHEME_LABELS = { NUMERIC_DOTTED: "숫자 점", VENDOR_DEFINED: "제조사 고유", UNSUPPORTED: "비교 불가" };
const FIELD_LABELS = {
	receipt: "수신 행",
	sourceInput: "출처 입력",
	reviewNote: "근거·검토 의견",
	candidateChanged: "자동 후보",
	conflicts: "상충",
	content: "편집본",
	cves: "CVE",
	products: "영향 제품",
	cveId: "CVE 번호",
	origin: "CVE 출처",
	reason: "사유",
	productId: "표준 제품",
	vendorRaw: "제조사(원문)",
	productRaw: "제품(원문)",
	cveIds: "적용 CVE",
	qualifiers: "부가 조건",
	fixedVersion: "해결 버전",
	fixedRaw: "해결 원문",
	evidenceLine: "근거 줄",
	evidenceText: "근거 문구",
	candidateSeq: "후보 순번",
	conditions: "버전 조건",
	kind: "종류",
	lower: "하한",
	upper: "상한",
	exact: "정확한 버전",
	branch: "계열",
	raw: "원문",
	flags: "표시",
	confirmed: "확인",
};

/** 조건을 읽을 수 있는 문장으로 바꾼다(서버 ExtractionModels.ConditionKind, DraftCondition). */
export function describeCondition(condition) {
	const prefix = condition.branch && condition.kind === "RANGE" ? `${condition.branch} 계열 중 ` : "";
	switch (condition.kind) {
		case "RANGE": {
			const parts = [];
			if (condition.lower) {
				parts.push(`${condition.lower} ${condition.lowerInclusive ? "이상" : "초과"}`);
			}
			if (condition.upper) {
				parts.push(`${condition.upper} ${condition.upperInclusive ? "이하" : "미만"}`);
			}
			return prefix + (parts.join(" ") || "(범위 없음)");
		}
		case "EXACT":
			return `정확히 ${condition.exact || "(값 없음)"}`;
		case "BRANCH_ALL":
			return `${condition.branch || "(계열 없음)"} 계열 전체`;
		default:
			return "자동 조건 없음(원문 확인)";
	}
}

/** "products[2].conditions[0].upper" -> "영향 제품 3행 조건 1 상한" */
function describePath(path) {
	if (!path) {
		return "";
	}
	const parts = [];
	for (const segment of path.split(".")) {
		const match = /^([A-Za-z]+)(?:\[(\d+)\])?$/.exec(segment);
		if (!match) {
			parts.push(segment);
			continue;
		}
		const [, name, index] = match;
		if (index === undefined) {
			parts.push(FIELD_LABELS[name] || name);
		} else if (name === "products") {
			parts.push(`영향 제품 ${Number(index) + 1}행`);
		} else if (name === "conditions") {
			parts.push(`조건 ${Number(index) + 1}`);
		} else if (name === "cves") {
			parts.push(`CVE ${Number(index) + 1}행`);
		} else {
			parts.push(`${FIELD_LABELS[name] || name} ${Number(index) + 1}`);
		}
	}
	return parts.join(" ");
}

/** 오류 문구 앞에 행 위치를 붙인다("영향 제품 2행 표준 제품: ..."). 행 위치가 없는 오류는 문구만 돌려준다. */
export function describeLocated(path, message) {
	return path && path.includes("[") ? `${describePath(path)}: ${message}` : message;
}

/** "products[2].conditions[0].upper" -> ["products", 2, "conditions", 0, "upper"] */
function parsePath(path) {
	const keys = [];
	for (const segment of path.split(".")) {
		const match = /^([A-Za-z]+)(?:\[(\d+)\])?$/.exec(segment);
		if (!match) {
			return null;
		}
		keys.push(match[1]);
		if (match[2] !== undefined) {
			keys.push(Number(match[2]));
		}
	}
	return keys;
}

function emptyCondition() {
	return { kind: "RANGE", lower: null, lowerInclusive: true, upper: null, upperInclusive: false, exact: null, branch: null, raw: null, flags: [], confirmed: false };
}

function emptyProduct(cveIds) {
	return {
		candidateSeq: null, productId: null, vendorRaw: null, productRaw: null, cveIds: [...cveIds], qualifiers: null,
		configCheckRequired: false, fixedVersion: null, fixedRaw: null, evidenceLine: null, evidenceText: null,
		conditions: [emptyCondition()],
	};
}

function nameKey(vendor, product) {
	return `${(vendor || "").trim().toLowerCase()}|${(product || "").trim().toLowerCase()}`;
}

/** 출처 입력 최대 길이(서버 DraftRules.MAX_SOURCE와 같음). 이보다 긴 원문 출처는 자동으로 채우지 않는다. */
const SOURCE_MAX = 200;

/** 화면 표시용 "제조사 / 제품". 둘 다 없으면 "-". */
function nameText(vendor, product) {
	return [vendor, product].map((v) => (v || "").trim()).filter(Boolean).join(" / ") || "-";
}

/**
 * @param {{
 *   page: HTMLElement,
 *   canApprove: boolean,
 *   showAlert: (message: string, traceId?: string|null, kind?: string) => void,
 *   hideAlert: () => void,
 *   onChanged: () => void,
 *   onView: () => void,
 * }} options
 */
export function createDraftEditor(options) {
	const { canApprove, showAlert, hideAlert, onChanged, onView } = options;
	const stateBox = document.getElementById("draft-state");
	const body = document.getElementById("draft-body");
	const statusList = document.getElementById("draft-status");
	const notices = document.getElementById("draft-notices");
	const errorBox = document.getElementById("draft-errors");
	const form = document.getElementById("draft-form");
	const sourceInput = document.getElementById("draft-sourceInput");
	const sourceHint = document.getElementById("draft-source-hint");
	const reviewNote = document.getElementById("draft-reviewNote");
	const cveBody = document.querySelector("#draft-cve-table tbody");
	const productsBox = document.getElementById("draft-products");
	const conflictsBox = document.getElementById("draft-conflicts");
	const linkedBox = document.getElementById("draft-linked");
	const actions = document.getElementById("draft-actions");
	const compareState = document.getElementById("compare-state");
	const compareBody = document.getElementById("compare-body");
	const reasonDialog = document.getElementById("reason-dialog");
	const requestDialog = document.getElementById("request-dialog");
	const linkDialog = document.getElementById("link-dialog");
	const flagsBox = document.getElementById("draft-flags");
	const flagsTitle = document.getElementById("draft-flags-title");
	const flagsList = flagsBox.querySelector(".flag-list");
	const flagsStale = document.getElementById("draft-flags-stale");
	const saveHint = document.getElementById("draft-save-hint");

	let detail = null;
	let view = null;
	let content = null;
	let editable = false;
	let dirty = false;
	let loadSeq = 0;
	/** 표준 제품 ID -> {label, versionScheme, status} */
	let labels = new Map();
	/** 원문 이름 키 -> 이름 일치 표준 제품 목록 */
	let matches = new Map();

	// ------------------------------------------------------------ 불러오기

	async function load(nextDetail) {
		detail = nextDetail;
		const seq = ++loadSeq;
		view = null;
		content = null;
		dirty = false;
		clearErrors();
		clear(actions);
		body.hidden = true;
		const revision = detail && detail.revision;
		if (!revision) {
			showState("후보를 추출한 뒤 편집할 수 있습니다.");
			renderCompare();
			onView();
			return;
		}
		showState("불러오는 중입니다.");
		try {
			const data = await apiFetch(`/api/v1/advisory-revisions/${encodeURIComponent(revision.id)}/draft`);
			if (seq !== loadSeq) {
				return;
			}
			render(data);
		} catch (error) {
			if (seq !== loadSeq) {
				return;
			}
			showState("편집 정보를 불러오지 못했습니다. " + describeApiError(error));
		}
		onView(view ? view.state : null);
	}

	function reload() {
		if (detail) {
			load(detail);
		}
	}

	function showState(message) {
		body.hidden = true;
		stateBox.hidden = false;
		clear(stateBox).append(el("p", { className: "state__title" }, message));
	}

	function render(data) {
		view = data;
		content = data.content ? structuredClone(data.content) : null;
		labels = new Map((data.products || []).map((p) => [p.id, p]));
		matches = new Map();
		if (content) {
			for (const rowMatch of data.rowMatches || []) {
				const product = content.products[rowMatch.index];
				if (product) {
					matches.set(nameKey(product.vendorRaw, product.productRaw), rowMatch.matches);
				}
			}
		}
		const state = data.state;
		editable = Boolean(content) && state.status === "DRAFT" && !state.linkedAdvisoryId;
		renderStatus(state);
		renderActions(state);
		renderLinked(data.linkedReceipts || []);
		renderConflicts(data.conflicts || []);
		if (state.linkedAdvisoryId) {
			stateBox.hidden = true;
			body.hidden = false;
			form.hidden = true;
		} else if (!content) {
			showState(state.status === "DRAFT"
				? "아직 편집본이 없습니다. [편집 시작]을 누르면 자동 후보를 복사해 편집본을 만듭니다."
				: "편집본이 없습니다.");
			body.hidden = false;
			stateBox.hidden = false;
			form.hidden = true;
		} else {
			stateBox.hidden = true;
			body.hidden = false;
			form.hidden = false;
			// 바꿔 적은 출처가 없으면 원문 출처를 채워 둔다. 원문과 같은 값은 서버가 따로 저장하지 않는다.
			const origin = state.originSource && state.originSource.length <= SOURCE_MAX ? state.originSource : "";
			sourceInput.value = state.sourceInput || origin;
			reviewNote.value = state.reviewNote || "";
			sourceHint.textContent = state.sourceMissing
				? "원문에 출처가 없습니다. 승인 전에 입력해야 합니다."
				: state.sourceInput
					? "원문 출처와 다르게 적은 출처입니다. 지우면 원문 출처를 씁니다."
					: "원문 출처를 자동으로 채웠습니다. 다르게 적을 때만 고칩니다.";
			renderCves();
			renderProducts();
			applyEditable();
		}
		renderFlags();
		renderCompare();
	}

	// ------------------------------------------------------------ 판정(D-067)

	const SEVERITY = {
		BLOCKER: { label: "입력 필요", badge: "badge--danger" },
		WARNING: { label: "확인 필요", badge: "badge--warning" },
		INFO: { label: "참고", badge: "badge--info" },
	};

	/** 서버 판정 목록. 진행 중인 판이 아니거나 편집본이 없으면 숨긴다. */
	function renderFlags() {
		clear(flagsList);
		for (const node of form.querySelectorAll(".is-flagged")) {
			node.classList.remove("is-flagged");
		}
		const flags = view && view.content && !view.state.linkedAdvisoryId ? view.flags : null;
		if (!flags) {
			flagsBox.hidden = true;
			renderSaveHint();
			return;
		}
		const summary = view.summary || { blockers: 0, warnings: 0, infos: 0 };
		const open = summary.blockers + summary.warnings;
		flagsTitle.textContent = flags.length === 0
			? "문제가 없습니다. 내용을 원문과 대조한 뒤 저장하세요."
			: open > 0
				? `이 건에서 확인할 것 ${flags.length}개 (해결해야 저장할 수 있는 것 ${open}개)`
				: `이 건에서 확인할 것 ${flags.length}개 (모두 참고)`;
		flagsBox.classList.toggle("flag-panel--blocked", open > 0);
		for (const flag of flags) {
			const severity = SEVERITY[flag.severity] || SEVERITY.INFO;
			const text = (flag.path && flagPrefix(flag.path)) + flag.message;
			const target = flag.path ? form.querySelector(`[data-path="${CSS.escape(flag.path)}"]`) : null;
			if (target && flag.severity !== "INFO" && !flag.acknowledged) {
				target.classList.add("is-flagged");
			}
			const item = el("li", {},
				el("span", { className: "badge " + severity.badge }, severity.label),
				target ? el("button", { type: "button", className: "link-button", "data-focus": flag.path }, text) : el("span", {}, text));
			if (flag.ackable) {
				const acked = Boolean(content && content.acks && content.acks.includes(flag.code));
				item.append(el("label", { className: "checkbox-field" },
					el("input", { type: "checkbox", "data-ack": flag.code, checked: acked, disabled: !editable }), " 확인함"));
			}
			flagsList.append(item);
		}
		flagsStale.hidden = !dirty;
		flagsBox.hidden = false;
		renderSaveHint();
	}

	/** 화면 판정 문구 앞에 붙일 위치(입력란이 없는 위치는 붙이지 않는다). */
	function flagPrefix(path) {
		return path === "receipt" || path === "products" || path === "conflicts" || path === "cves" ? "" : describePath(path) + ": ";
	}

	/** [검토 완료 저장] 상태와 이유. 서버 판정(저장한 편집본 기준)으로 정하고, 보관하지 않은 편집이 있으면 서버가 다시 검사한다. */
	function renderSaveHint() {
		const button = actions.querySelector("[data-save='submit']");
		if (!button || !view || !view.summary) {
			saveHint.hidden = true;
			return;
		}
		const summary = view.summary;
		let message;
		let kind = "save-hint--blocked";
		let blocked = false;
		if (dirty) {
			message = "보관하지 않은 편집이 있습니다. [검토 완료 저장]을 누르면 보관한 뒤 서버가 다시 검사합니다.";
			kind = "";
		} else if (summary.blockers > 0) {
			const todo = summary.warnings > 0
				? `입력 필요 ${summary.blockers}개를 고치고, 확인 필요 ${summary.warnings}개를 확인해야`
				: `입력 필요 ${summary.blockers}개를 고쳐야`;
			message = `${todo} 저장할 수 있습니다. 지금 해결할 수 없으면 보류하세요.`;
			blocked = true;
		} else if (summary.warnings > 0) {
			message = `확인 필요 ${summary.warnings}개를 확인해야 저장할 수 있습니다(조건은 [확인], 그 밖은 [확인함]).`;
			blocked = true;
		} else if (!reviewNote.value.trim()) {
			message = "근거·검토 의견을 적으면 저장할 수 있습니다.";
			kind = "";
		} else {
			message = "저장하면 관리자 승인 대기로 넘어가고, 승인되면 취약점 목록에 반영됩니다.";
			kind = "save-hint--ready";
		}
		button.disabled = blocked;
		saveHint.className = "save-hint " + kind;
		saveHint.textContent = message;
		saveHint.hidden = false;
	}

	flagsBox.addEventListener("click", (event) => {
		const path = event.target.closest("[data-focus]")?.getAttribute("data-focus");
		if (path) {
			focusPath(form.querySelector(`[data-path="${CSS.escape(path)}"]`));
		}
	});
	flagsBox.addEventListener("change", (event) => {
		const box = event.target.closest("input[data-ack]");
		if (!box || !content || !editable) {
			return;
		}
		const code = box.getAttribute("data-ack");
		const acks = new Set(content.acks || []);
		if (box.checked) {
			acks.add(code);
		} else {
			acks.delete(code);
		}
		content.acks = [...acks];
		markDirty();
	});

	function renderStatus(state) {
		clear(statusList);
		clear(notices);
		const items = [
			["상태", `${state.revNo}판 ${state.linkedAdvisoryId ? "재수신(연결됨)" : (STATUS_LABELS[state.status] || state.status)}`],
		];
		if (view.draftUpdatedAt) {
			items.push(["편집본 저장", `${formatDateTime(view.draftUpdatedAt)} ${view.draftUpdatedBy || ""}`]);
		}
		if (state.submittedAt) {
			items.push(["검토 요청", `${formatDateTime(state.submittedAt)} ${state.submittedBy || ""}`]);
		}
		if (state.decidedAt) {
			items.push(["관리자 결정", `${formatDateTime(state.decidedAt)} ${state.decidedBy || ""}`]);
		}
		if (state.decisionNote) {
			items.push([state.status === "DRAFT" ? "반려 사유" : "결정 메모", state.decisionNote]);
		}
		if (state.status === "DEFERRED" && state.deferReason) {
			items.push(["추가자료 필요 사유", state.deferReason]);
		}
		if (state.internalIdentifier) {
			items.push(["내부 ID", state.internalIdentifier]);
		}
		for (const [label, value] of items) {
			statusList.append(el("dt", {}, label), el("dd", { className: "cell-wrap" }, value));
		}
		if (state.candidateChanged) {
			notices.append(el("p", { className: "alert alert--warning" },
				"다시 추출로 자동 후보가 바뀌었습니다. 비교 탭에서 후보를 확인하고 편집본을 저장해야 검토 요청할 수 있습니다."));
		}
		if (state.receiptIncomplete) {
			notices.append(el("p", { className: "alert alert--warning" }, "제목·내용 중 하나가 없는 행이라 승인할 수 없습니다."));
		}
		if (state.linkedAdvisoryId) {
			notices.append(el("p", { className: "alert alert--info" },
				`이 수신 행은 다른 공지의 재수신으로 연결되어 있습니다(${formatDateTime(state.linkedAt)} ${state.linkedBy || ""}). 따로 편집·승인하지 않습니다.`));
		}
		if (state.status === "REVIEW_REQUIRED") {
			const notice = el("p", { className: "alert alert--info" }, "관리자 승인을 기다리는 중입니다. 승인·반려는 관리 > 요청 목록의 [검토 요청] 탭에서 합니다.");
			if (canApprove) {
				notice.append(" ", el("a", { href: `${contextPath()}/vuln/requests?revision=${encodeURIComponent(state.revisionId)}` }, "요청 목록에서 열기"));
			}
			notices.append(notice);
		}
		if (state.status === "APPROVED") {
			notices.append(el("p", { className: "alert alert--info" },
				"승인한 판입니다. 고칠 때는 취약점 목록의 상세에서 [수정 후보 생성]으로 정정판을 만듭니다."));
		}
		if (state.basedOnRevisionId) {
			notices.append(el("p", { className: "alert alert--info" },
				"정정판입니다. 승인하면 이전 승인판은 이전 승인판(효력 종료)이 되고, 과거 점검 결과는 바뀌지 않습니다. 비교 탭에서 이전 승인판과 차이를 볼 수 있습니다."));
		}
	}

	function renderLinked(items) {
		clear(linkedBox);
		if (items.length === 0) {
			return;
		}
		linkedBox.append(el("h3", { className: "card__subtitle" }, `재수신으로 연결된 행 ${items.length}건`));
		const list = el("ul", {});
		for (const item of items) {
			list.append(el("li", {}, `${item.reportMonth} · ${item.originalFilename || ""} · ${item.sheetName} ${item.rowNumber}행 (${formatDateTime(item.linkedAt)} ${item.linkedBy || ""})`));
		}
		linkedBox.append(list);
	}

	function renderConflicts(items) {
		clear(conflictsBox);
		if (items.length === 0) {
			return;
		}
		conflictsBox.append(el("h3", { className: "card__subtitle" }, `상충 ${items.length}건`),
			el("p", { className: "alert alert--warning" },
				"같은 CVE·표준 제품에 다른 공지의 승인 규칙이 있고 조건이 다릅니다. 승인은 할 수 있지만 관리자가 확인하고 사유를 적어야 하며, 두 규칙 모두 유지되어 점검에서는 확인 필요로 처리됩니다."));
		const rows = items.map((c) => el("tr", {},
			el("td", { className: "mono" }, c.cveId),
			el("td", { className: "cell-wrap" }, c.productLabel),
			el("td", { className: "cell-wrap" }, `${c.otherReportMonth} ${c.otherTitle || ""} (${c.otherRevNo}판)`),
			el("td", { className: "cell-wrap mono" }, c.otherSignature || "(조건 없음)"),
			el("td", { className: "cell-wrap mono" }, c.draftSignature || "(조건 없음)")));
		conflictsBox.append(el("div", { className: "table-wrap table-wrap--auto" },
			el("table", { className: "table" },
				el("thead", {}, el("tr", {},
					el("th", { scope: "col" }, "CVE"),
					el("th", { scope: "col" }, "표준 제품"),
					el("th", { scope: "col" }, "다른 공지"),
					el("th", { scope: "col" }, "다른 공지 조건"),
					el("th", { scope: "col" }, "이 편집본 조건"))),
				el("tbody", {}, ...rows))));
	}

	// ------------------------------------------------------------ 편집 영역

	function activeCves() {
		return content.cves.filter((cve) => !cve.excluded && cve.cveId).map((cve) => cve.cveId);
	}

	function renderCves() {
		clear(cveBody);
		content.cves.forEach((cve, index) => {
			const path = `cves[${index}]`;
			const idCell = cve.origin === "MANUAL"
				? el("input", { type: "text", className: "input mono", value: cve.cveId || "", maxlength: "30", "data-path": `${path}.cveId`, "aria-label": `CVE ${index + 1} 번호`, placeholder: "CVE-YYYY-NNNN" })
				: el("span", { className: "mono", "data-path": `${path}.cveId`, tabindex: "-1" }, cve.cveId);
			const excluded = el("input", { type: "checkbox", "data-path": `${path}.excluded`, "aria-label": `${cve.cveId || "CVE"} 제외` });
			excluded.checked = Boolean(cve.excluded);
			const reason = el("input", { type: "text", className: "input", value: cve.reason || "", maxlength: "1000", "data-path": `${path}.reason`, "aria-label": `${cve.cveId || "CVE"} 사유` });
			const remove = cve.origin === "MANUAL"
				? el("button", { type: "button", className: "button button--secondary button--small draft-edit-only", "data-draft": "remove-cve", "data-index": String(index) }, "삭제")
				: null;
			cveBody.append(el("tr", {},
				el("td", {}, idCell),
				el("td", {}, ORIGIN_LABELS[cve.origin] || cve.origin),
				el("td", {}, cve.origin === "MANUAL" ? "-" : excluded),
				el("td", {}, reason),
				el("td", {}, remove)));
		});
		if (content.cves.length === 0) {
			cveBody.append(el("tr", {}, el("td", { colspan: "5", className: "cell-muted" }, "CVE 없음(승인하면 내부 ID를 부여합니다)")));
		}
	}

	function renderProducts() {
		clear(productsBox);
		if (content.products.length === 0) {
			productsBox.append(el("p", { className: "form-hint" }, "영향 제품 행이 없습니다. 제품 없이도 승인할 수 있으며, 이 경우 점검에서 규칙 없음(확인 필요)으로 처리됩니다."));
		}
		const cveIds = activeCves();
		content.products.forEach((product, index) => productsBox.append(renderProduct(product, index, cveIds)));
	}

	function textField(path, label, value, { wide = false, maxlength = "500", type = "text", inputmode = null } = {}) {
		const id = "draft-" + path.replace(/[^A-Za-z0-9]/g, "-");
		return el("div", { className: "form-field" + (wide ? " form-field--wide" : "") },
			el("label", { className: "form-label", for: id }, label),
			el("input", { id, type, className: "input", value: value ?? "", maxlength, inputmode, autocomplete: "off", "data-path": path }));
	}

	function renderProduct(product, index, cveIds) {
		const path = `products[${index}]`;
		const box = el("fieldset", { className: "draft-product", "data-index": String(index) });
		const origin = product.candidateSeq ? `자동 후보 ${product.candidateSeq}번` : "직접 추가";
		box.append(el("legend", { className: "draft-product__legend" }, `영향 제품 ${index + 1}행 · ${origin}`
			+ (product.evidenceLine ? ` · 원문 ${product.evidenceLine}줄` : "")));
		box.append(el("div", { className: "form-actions draft-edit-only draft-product__tools" },
			el("button", { type: "button", className: "button button--secondary button--small", "data-draft": "remove-product", "data-index": String(index) }, "행 삭제")));

		box.append(renderPicker(product, index));

		const grid = el("div", { className: "form-grid" },
			textField(`${path}.vendorRaw`, "제조사(원문)", product.vendorRaw),
			textField(`${path}.productRaw`, "제품(원문)", product.productRaw),
			textField(`${path}.qualifiers`, "부가 조건(OS·에디션·설정)", product.qualifiers, { maxlength: "1000" }),
			textField(`${path}.fixedVersion`, "해결 버전(근거 있을 때만)", product.fixedVersion, { maxlength: "100" }),
			textField(`${path}.fixedRaw`, "해결·조치 원문", product.fixedRaw),
			textField(`${path}.evidenceLine`, "근거 줄 번호", product.evidenceLine, { maxlength: "6", inputmode: "numeric" }),
			textField(`${path}.evidenceText`, "근거 문구", product.evidenceText, { wide: true }));
		box.append(grid);

		const config = el("input", { type: "checkbox", id: `draft-${index}-config`, "data-path": `${path}.configCheckRequired` });
		config.checked = Boolean(product.configCheckRequired);
		box.append(el("div", { className: "checkbox-field" }, config,
			el("label", { for: `draft-${index}-config` }, "설정 확인 필요(버전으로 판단할 수 없음·원문에 버전 없음)")));

		const cveGroup = el("fieldset", { className: "draft-cves", "data-path": `${path}.cveIds`, tabindex: "-1" },
			el("legend", { className: "form-label" }, "적용 CVE"));
		if (cveIds.length === 0) {
			cveGroup.append(el("span", { className: "form-hint" }, "적용할 CVE가 없습니다(내부 ID로 승인)."));
		}
		for (const cveId of cveIds) {
			const id = `draft-${index}-cve-${cveId}`;
			const box2 = el("input", { type: "checkbox", id, value: cveId, "data-cve-of": String(index) });
			box2.checked = product.cveIds.includes(cveId);
			cveGroup.append(el("span", { className: "checkbox-field" }, box2, el("label", { for: id, className: "mono" }, cveId)));
		}
		box.append(cveGroup);

		box.append(renderConditions(product, index));
		return box;
	}

	function renderPicker(product, index) {
		const path = `products[${index}].productId`;
		const picker = el("div", { className: "picker" });
		const current = product.productId ? labels.get(product.productId) : null;
		const head = el("div", { className: "picker__current", "data-path": path, tabindex: "-1" },
			el("span", { className: "form-label" }, "표준 제품 "));
		if (product.productId) {
			head.append(el("strong", {}, current ? current.label : "(알 수 없는 표준 제품)"));
			if (current) {
				head.append(" ", el("span", { className: "badge badge--neutral" }, SCHEME_LABELS[current.versionScheme] || current.versionScheme));
				if (current.status !== "ACTIVE") {
					head.append(" ", el("span", { className: "badge badge--danger" }, "사용 중지"));
				}
			}
			head.append(" ", el("button", { type: "button", className: "button button--secondary button--small draft-edit-only", "data-draft": "unpick", "data-index": String(index) }, "연결 해제"));
		} else {
			head.append(el("span", { className: "badge badge--warning" }, "미연결"));
		}
		picker.append(head);

		const found = !product.productId ? (matches.get(nameKey(product.vendorRaw, product.productRaw)) || []) : [];
		if (found.length > 0) {
			const hint = el("p", { className: "form-hint draft-edit-only" },
				found.length > 1 ? "이름이 맞는 표준 제품이 여럿입니다. 확인하고 고르세요: " : "이름이 맞는 표준 제품: ");
			for (const match of found) {
				if (match.status !== "ACTIVE") {
					continue;
				}
				hint.append(el("button", {
					type: "button", className: "button button--secondary button--small", "data-draft": "pick",
					"data-index": String(index), "data-product": match.id, "data-label": `${match.vendorName} ${match.productName}`,
				}, `${match.vendorName} ${match.productName}`), " ");
			}
			picker.append(hint);
		}

		const searchId = `draft-${index}-search`;
		picker.append(el("div", { className: "picker__search draft-edit-only" },
			el("label", { className: "visually-hidden", for: searchId }, `영향 제품 ${index + 1}행 표준 제품 검색`),
			el("input", { id: searchId, type: "search", className: "input", maxlength: "100", autocomplete: "off", placeholder: "표준 제품 이름·별칭 검색", "data-search": String(index) }),
			el("button", { type: "button", className: "button button--secondary button--small", "data-draft": "search", "data-index": String(index) }, "검색"),
			el("button", { type: "button", className: "button button--secondary button--small", "data-draft": "request", "data-index": String(index) }, "등록 요청")),
		el("ul", { className: "picker__results", "data-results": String(index), hidden: true }));
		return picker;
	}

	function renderConditions(product, index) {
		const path = `products[${index}].conditions`;
		const wrap = el("div", { className: "draft-conditions", "data-path": path, tabindex: "-1" },
			el("p", { className: "form-label" }, "영향 버전 조건(OR)"));
		const rows = product.conditions.map((condition, j) => {
			const cpath = `${path}[${j}]`;
			const kind = el("select", { className: "select", "data-path": `${cpath}.kind`, "aria-label": `조건 ${j + 1} 종류` },
				...Object.entries(KIND_LABELS).map(([value, label]) => el("option", { value, selected: value === condition.kind }, label)));
			const lowerInclusive = el("input", { type: "checkbox", "data-path": `${cpath}.lowerInclusive`, "aria-label": `조건 ${j + 1} 하한 포함` });
			lowerInclusive.checked = Boolean(condition.lowerInclusive);
			const upperInclusive = el("input", { type: "checkbox", "data-path": `${cpath}.upperInclusive`, "aria-label": `조건 ${j + 1} 상한 포함` });
			upperInclusive.checked = Boolean(condition.upperInclusive);
			const flagCell = el("td", { "data-path": `${cpath}.flags`, tabindex: "-1" });
			for (const flag of condition.flags || []) {
				flagCell.append(el("span", { className: "badge " + (CONFIRM_FLAGS.has(flag) ? "badge--warning" : "badge--neutral") }, FLAG_LABELS[flag] || flag), " ");
			}
			if ((condition.flags || []).some((flag) => CONFIRM_FLAGS.has(flag))) {
				const confirm = el("input", { type: "checkbox", id: `draft-${index}-${j}-confirm`, "data-path": `${cpath}.confirmed` });
				confirm.checked = Boolean(condition.confirmed);
				flagCell.append(el("span", { className: "checkbox-field" }, confirm, el("label", { for: `draft-${index}-${j}-confirm` }, "확인함")));
			}
			const small = (field, value, label) => el("input", {
				type: "text", className: "input input--small mono", value: value ?? "", maxlength: "100",
				"data-path": `${cpath}.${field}`, "aria-label": `조건 ${j + 1} ${label}`,
			});
			return el("tr", {},
				el("td", {}, kind),
				el("td", {}, small("lower", condition.lower, "하한"), " ", el("label", { className: "checkbox-field" }, lowerInclusive, "포함")),
				el("td", {}, small("upper", condition.upper, "상한"), " ", el("label", { className: "checkbox-field" }, upperInclusive, "포함")),
				el("td", {}, small("exact", condition.exact, "정확한 버전")),
				el("td", {}, small("branch", condition.branch, "계열")),
				el("td", { className: "cell-wrap" }, condition.raw || "-"),
				flagCell,
				el("td", {}, el("button", { type: "button", className: "button button--secondary button--small draft-edit-only", "data-draft": "remove-condition", "data-index": String(index), "data-condition": String(j) }, "삭제")));
		});
		if (rows.length > 0) {
			wrap.append(el("div", { className: "table-wrap table-wrap--auto" },
				el("table", { className: "table draft-table" },
					el("thead", {}, el("tr", {},
						el("th", { scope: "col" }, "종류"),
						el("th", { scope: "col" }, "하한"),
						el("th", { scope: "col" }, "상한"),
						el("th", { scope: "col" }, "정확한 버전"),
						el("th", { scope: "col" }, "계열"),
						el("th", { scope: "col" }, "원문"),
						el("th", { scope: "col" }, "표시"),
						el("th", { scope: "col" }, el("span", { className: "visually-hidden" }, "삭제")))),
					el("tbody", {}, ...rows))));
		} else {
			wrap.append(el("p", { className: "form-hint" }, "조건 없음. 조건을 추가하거나 설정 확인 필요를 지정하세요."));
		}
		wrap.append(el("div", { className: "form-actions draft-edit-only" },
			el("button", { type: "button", className: "button button--secondary button--small", "data-draft": "add-condition", "data-index": String(index) }, "조건 추가")));
		return wrap;
	}

	function applyEditable() {
		for (const node of form.querySelectorAll("input, select, textarea, button")) {
			node.disabled = !editable;
		}
		for (const node of form.querySelectorAll(".draft-edit-only")) {
			node.hidden = !editable;
		}
	}

	/** 입력란 값을 편집본에 반영한다(구조 변경 없이). */
	function bind(target) {
		if (!content) {
			return;
		}
		const cveOf = target.getAttribute("data-cve-of");
		if (cveOf !== null) {
			const product = content.products[Number(cveOf)];
			const boxes = form.querySelectorAll(`[data-cve-of="${CSS.escape(cveOf)}"]`);
			product.cveIds = [...boxes].filter((box) => box.checked).map((box) => box.value);
			markDirty();
			return;
		}
		const path = target.getAttribute("data-path");
		if (!path || path === "sourceInput" || path === "reviewNote") {
			if (path) {
				markDirty();
			}
			return;
		}
		const keys = parsePath(path);
		if (!keys) {
			return;
		}
		let node = content;
		for (const key of keys.slice(0, -1)) {
			node = node[key];
			if (node === undefined || node === null) {
				return;
			}
		}
		const last = keys[keys.length - 1];
		let value;
		if (target.type === "checkbox") {
			value = target.checked;
		} else if (last === "evidenceLine") {
			const text = target.value.trim();
			value = /^\d{1,6}$/.test(text) ? Number(text) : (text === "" ? null : text);
		} else {
			value = target.value.trim() === "" ? null : target.value;
		}
		node[last] = value;
		if (path.endsWith(".excluded") || path.endsWith(".cveId")) {
			// 적용 CVE 선택지가 바뀐다. 제외한 CVE는 적용 CVE에서 뺀다.
			const active = new Set(activeCves());
			for (const product of content.products) {
				product.cveIds = product.cveIds.filter((id) => active.has(id) || !content.cves.some((c) => c.cveId === id));
			}
			renderProducts();
			applyEditable();
		}
		markDirty();
	}

	function markDirty() {
		dirty = true;
		flagsStale.hidden = flagsBox.hidden;
		renderSaveHint();
	}

	function rerender() {
		renderCves();
		renderProducts();
		applyEditable();
		markDirty();
	}

	async function search(index) {
		const input = form.querySelector(`[data-search="${index}"]`);
		const results = form.querySelector(`[data-results="${index}"]`);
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
				results.append(el("li", { className: "form-hint" }, "맞는 표준 제품이 없습니다. [등록 요청]으로 관리자에게 요청하세요."));
			}
			for (const item of items) {
				const label = `${item.vendorName} ${item.productName}`;
				labels.set(item.id, { id: item.id, label, versionScheme: item.versionScheme, status: "ACTIVE" });
				results.append(el("li", {}, el("button", {
					type: "button", className: "link-button", "data-draft": "pick", "data-index": String(index),
					"data-product": item.id, "data-label": label,
				}, label), " ", el("span", { className: "badge badge--neutral" }, item.matchedBy === "ALIAS" ? "별칭 일치" : "이름 일치")));
			}
			announce(`표준 제품 ${items.length}건을 찾았습니다.`);
		} catch (error) {
			results.hidden = false;
			results.append(el("li", { className: "form-error" }, describeApiError(error)));
		}
	}

	function onFormClick(event) {
		const button = event.target.closest("[data-draft]");
		if (!button || !editable) {
			return;
		}
		const action = button.getAttribute("data-draft");
		const index = Number(button.getAttribute("data-index"));
		switch (action) {
			case "add-cve":
				content.cves.push({ cveId: null, origin: "MANUAL", excluded: false, reason: null });
				rerender();
				break;
			case "remove-cve": {
				const removed = content.cves.splice(index, 1)[0];
				for (const product of content.products) {
					product.cveIds = product.cveIds.filter((id) => id !== removed.cveId);
				}
				rerender();
				break;
			}
			case "add-product":
				content.products.push(emptyProduct(activeCves()));
				rerender();
				productsBox.lastElementChild?.scrollIntoView({ block: "nearest" });
				break;
			case "remove-product":
				content.products.splice(index, 1);
				rerender();
				break;
			case "add-condition":
				content.products[index].conditions.push(emptyCondition());
				rerender();
				break;
			case "remove-condition":
				content.products[index].conditions.splice(Number(button.getAttribute("data-condition")), 1);
				rerender();
				break;
			case "pick": {
				const id = button.getAttribute("data-product");
				if (!labels.has(id)) {
					labels.set(id, { id, label: button.getAttribute("data-label"), versionScheme: null, status: "ACTIVE" });
				}
				content.products[index].productId = id;
				rerender();
				announce(`영향 제품 ${index + 1}행에 ${button.getAttribute("data-label")}을(를) 연결했습니다.`);
				break;
			}
			case "unpick":
				content.products[index].productId = null;
				rerender();
				break;
			case "search":
				withBusyButton(button, () => search(index));
				break;
			case "request":
				requestProduct(content.products[index]);
				break;
			default:
				break;
		}
	}

	// ------------------------------------------------------------ 오류 표시

	function clearErrors() {
		for (const node of document.querySelectorAll("#panel-edit [aria-invalid='true']")) {
			node.removeAttribute("aria-invalid");
		}
		clear(errorBox);
		errorBox.hidden = true;
	}

	function showErrors(fieldErrors, title) {
		clearErrors();
		const list = el("ul", {});
		for (const error of fieldErrors) {
			const target = error.field ? document.querySelector(`#panel-edit [data-path="${CSS.escape(error.field)}"]`) : null;
			if (target) {
				target.setAttribute("aria-invalid", "true");
			}
			const text = (error.field ? describePath(error.field) + ": " : "") + error.message;
			if (target) {
				const link = el("button", { type: "button", className: "link-button", "data-focus": error.field }, text);
				list.append(el("li", {}, link));
			} else {
				list.append(el("li", {}, text));
			}
		}
		errorBox.append(el("p", { className: "error-summary__title" }, title), list);
		errorBox.hidden = false;
		errorBox.focus();
		announce(title);
	}

	errorBox.addEventListener("click", (event) => {
		const path = event.target.closest("[data-focus]")?.getAttribute("data-focus");
		if (path) {
			focusPath(document.querySelector(`#panel-edit [data-path="${CSS.escape(path)}"]`));
		}
	});

	/**
	 * 판정·오류 항목을 누르면 해당 입력란으로 이동한다. 표준 제품 칸은 표시 영역 대신 바로 고를 수 있는
	 * 이름 맞는 후보 버튼이나 검색 입력란에 초점을 둔다(편집할 수 있을 때).
	 */
	function focusPath(target) {
		if (!target) {
			return;
		}
		target.scrollIntoView({ block: "center" });
		const picker = target.classList.contains("picker__current") ? target.closest(".picker") : null;
		const inner = picker
			? [...picker.querySelectorAll("button[data-draft='pick'], input[data-search]")].find((node) => node.offsetParent !== null && !node.disabled)
			: null;
		(inner || target).focus();
	}

	/** 공통 실패 처리. 400은 입력 오류, 409는 최신 상태 다시 읽기. */
	function handleError(error, title) {
		if (error.status === 400 && error.fieldErrors && error.fieldErrors.length > 0) {
			showErrors(error.fieldErrors, title);
			return;
		}
		if (error.code === "REVISION_CONFLICT") {
			showAlert("다른 사용자가 먼저 이 공지를 바꿨습니다. 최신 내용을 다시 불러왔습니다. 저장하지 않은 편집은 다시 입력해야 합니다.", error.traceId);
			reload();
			return;
		}
		if (error.code === "STATE_CONFLICT") {
			showAlert("현재 상태에서는 할 수 없는 작업입니다. 최신 상태를 다시 불러왔습니다.", error.traceId);
			reload();
			return;
		}
		if (error.code === "CONFIRMATION_REQUIRED") {
			showErrors(error.fieldErrors || [], "확인이 필요합니다.");
			return;
		}
		showAlert(describeApiError(error), error.traceId);
	}

	// ------------------------------------------------------------ 작업

	function revisionPath(suffix) {
		return `/api/v1/advisory-revisions/${encodeURIComponent(view.state.revisionId)}/${suffix}`;
	}

	function payload() {
		return {
			content,
			sourceInput: sourceInput.value,
			reviewNote: reviewNote.value,
			expectedRowVersion: view.state.rowVersion,
		};
	}

	async function createDraft() {
		hideAlert();
		try {
			await apiFetch(revisionPath("draft"), { method: "POST", body: { expectedRowVersion: view.state.rowVersion } });
			toast("자동 후보로 편집본을 만들었습니다.");
			onChanged();
		} catch (error) {
			handleError(error, "편집본을 만들 수 없습니다.");
		}
	}

	/** @returns {Promise<object|null>} 저장한 화면 정보, 실패면 null */
	async function save({ quiet = false } = {}) {
		hideAlert();
		clearErrors();
		try {
			const data = await apiFetch(revisionPath("draft"), { method: "PUT", body: payload() });
			dirty = false;
			if (quiet) {
				// 화면은 그대로 두고 판 상태(row_version)만 최신으로 맞춘다. 이어지는 작업이 실패해도
				// 다음 저장이 옛 row_version을 보내 "다른 사용자가 바꿨다"는 409가 나지 않게 한다.
				view.state = data.state;
				view.draftUpdatedAt = data.draftUpdatedAt;
				view.draftUpdatedBy = data.draftUpdatedBy;
			} else {
				toast("작업 내용을 보관했습니다. 판정을 다시 계산했습니다.");
				render(data);
			}
			onView(data.state);
			return data;
		} catch (error) {
			handleError(error, "저장할 수 없습니다. 입력값을 확인해 주세요.");
			return null;
		}
	}

	async function submit() {
		let rowVersion = view.state.rowVersion;
		if (dirty) {
			const saved = await save({ quiet: true });
			if (!saved) {
				return;
			}
			rowVersion = saved.state.rowVersion;
		}
		try {
			await apiFetch(revisionPath("submit"), { method: "POST", body: { expectedRowVersion: rowVersion } });
			toast("검토 완료로 저장했습니다. 관리자가 승인하면 취약점 목록에 반영됩니다.");
			onChanged();
		} catch (error) {
			handleError(error, "아직 저장할 수 없습니다. 아래 문제를 해결해 주세요.");
			if (dirty === false) {
				// 보관은 됐으므로 판정을 최신으로 다시 그린다(오류 요약은 남긴다).
				refreshFlags();
			}
		}
	}

	/** 오류 요약은 그대로 두고 판정 목록만 최신으로 다시 읽는다. */
	async function refreshFlags() {
		try {
			const data = await apiFetch(revisionPath("draft"));
			if (view && data.state.revisionId === view.state.revisionId && !dirty) {
				view.flags = data.flags;
				view.summary = data.summary;
				view.state = data.state;
				renderFlags();
			}
		} catch {
			// 판정을 다시 읽지 못하면 오류 요약을 기준으로 저장 버튼을 꺼 둔다(서버도 다시 거부한다).
			const button = actions.querySelector("[data-save='submit']");
			if (button && !dirty) {
				button.disabled = true;
				saveHint.className = "save-hint save-hint--blocked";
				saveHint.textContent = "판정을 다시 불러오지 못했습니다. 오류 요약의 문제를 고친 뒤 보관하세요.";
				saveHint.hidden = false;
			}
		}
	}

	async function decide(suffix, { title, description, okLabel, done, required = true }) {
		const reason = await askReason(title, description, okLabel, required);
		if (reason === null) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(revisionPath(suffix), { method: "POST", body: { expectedRowVersion: view.state.rowVersion, reason } });
			toast(done);
			onChanged();
		} catch (error) {
			handleError(error, `${title}할 수 없습니다.`);
		}
	}

	async function unlink() {
		hideAlert();
		try {
			await apiFetch(revisionPath("unlink"), { method: "POST", body: { expectedRowVersion: view.state.rowVersion } });
			toast("재수신 연결을 해제했습니다.");
			onChanged();
		} catch (error) {
			handleError(error, "연결을 해제할 수 없습니다.");
		}
	}

	/** 같은 공지 후보 탭에서 고른 수신 행의 공지에 지금 행을 재수신으로 연결한다. */
	async function linkTo(targetReceiptId) {
		if (!view || !(await confirmDialog(linkDialog))) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(revisionPath("link"), { method: "POST", body: { expectedRowVersion: view.state.rowVersion, targetReceiptId } });
			toast("재수신으로 연결했습니다.");
			onChanged();
		} catch (error) {
			if (error.status === 400 && error.fieldErrors && error.fieldErrors.length > 0) {
				showAlert(error.fieldErrors.map((item) => item.message).join(" "), error.traceId);
				return;
			}
			handleError(error, "연결할 수 없습니다.");
		}
	}

	/** 같은 공지 후보 행에 [재수신으로 연결]을 보일지(최종 확인은 서버). */
	function canLink(item) {
		if (!view) {
			return false;
		}
		const state = view.state;
		return state.revNo === 1 && !state.linkedAdvisoryId && state.linkedCount === 0
			&& (state.status === "DRAFT" || state.status === "DEFERRED")
			&& Boolean(item.advisoryId) && item.advisoryId !== state.advisoryId && !item.linkedAdvisoryId;
	}

	function renderActions(state) {
		clear(actions);
		const add = (label, kind, handler, key = null) => {
			const button = el("button", { type: "button", className: `button button--${kind}`, "data-save": key }, label);
			button.addEventListener("click", () => withBusyButton(button, handler));
			actions.append(button);
		};
		if (state.linkedAdvisoryId) {
			add("재수신 연결 해제", "secondary", unlink);
			return;
		}
		if (!view.content) {
			if (state.status === "DRAFT" && state.revNo === 1) {
				add("편집 시작", "primary", createDraft);
			}
		} else if (state.status === "DRAFT") {
			add("작업 내용 보관", "secondary", () => save());
			add("검토 완료 저장", "primary", submit, "submit");
		}
		if (state.status === "DRAFT" || state.status === "REVIEW_REQUIRED") {
			add("보류(추가자료 필요)", "secondary", () => decide("defer", {
				title: "추가자료 필요",
				description: "원문만으로 판단할 수 없어 보류합니다. 필요한 자료나 확인할 내용을 적어 주세요. 다시 열면 초안으로 돌아갑니다.",
				okLabel: "추가자료 필요로 표시",
				done: "추가자료 필요로 표시했습니다.",
			}));
		}
		if (state.status === "DEFERRED") {
			add("다시 열기", "primary", () => decide("reopen", {
				title: "다시 열기",
				description: "추가자료 필요를 해제하고 초안으로 되돌립니다.",
				okLabel: "다시 열기",
				done: "초안으로 다시 열었습니다.",
				required: false,
			}));
		}
	}

	// ------------------------------------------------------------ 대화상자

	/** 사유 입력. 취소면 null. required가 아니면 빈 값도 허용한다. */
	function askReason(title, description, okLabel, required) {
		const input = document.getElementById("reason-input");
		const error = document.getElementById("reason-input-error");
		setText(document.getElementById("reason-title"), title);
		setText(document.getElementById("reason-desc"), description);
		setText(document.getElementById("reason-ok"), okLabel);
		input.closest(".form-field").hidden = !required;
		input.value = "";
		input.removeAttribute("aria-invalid");
		error.hidden = true;
		return new Promise((resolve) => {
			let result = null;
			const onClick = (event) => {
				const action = event.target.closest("[data-reason]")?.getAttribute("data-reason");
				if (action === "cancel") {
					closeDialog(reasonDialog);
				} else if (action === "ok") {
					const value = input.value.trim();
					if (required && value === "") {
						input.setAttribute("aria-invalid", "true");
						setText(error, "사유를 입력해 주세요.");
						error.hidden = false;
						input.focus();
						return;
					}
					result = value;
					closeDialog(reasonDialog, "ok");
				}
			};
			reasonDialog.addEventListener("click", onClick);
			openDialog(reasonDialog, {
				initialFocus: required ? input : undefined,
				onClose: () => {
					reasonDialog.removeEventListener("click", onClick);
					resolve(result);
				},
			});
		});
	}

	let categoriesPromise = null;

	/** 제품 분류(사용 중만). 한 번만 읽는다. */
	function loadCategories() {
		if (!categoriesPromise) {
			categoriesPromise = apiFetch("/api/v1/product-categories").catch((error) => {
				categoriesPromise = null;
				throw error;
			});
		}
		return categoriesPromise;
	}

	/** 표준 제품 등록 요청(D-062): 등록할 표준 제품 필수 정보와 메모를 적는다. 원문 이름은 행의 값을 그대로 보낸다. */
	async function requestProduct(product) {
		const form = document.getElementById("request-form");
		const field = (name) => form.elements.namedItem(name);
		clearFieldErrors(form);
		setText(document.getElementById("request-raw"),
			`원문: ${[product.vendorRaw, product.productRaw].filter(Boolean).join(" / ") || "(이름 없음)"}`);
		const select = field("categoryCode");
		clear(select).append(el("option", { value: "" }, "선택"));
		try {
			for (const category of await loadCategories()) {
				if (category.active) {
					select.append(el("option", { value: category.code }, category.label));
				}
			}
		} catch (error) {
			showFieldErrors(form, [{ field: null, message: "제품 분류를 불러오지 못했습니다. " + describeApiError(error) }]);
		}
		field("vendorName").value = product.vendorRaw || "";
		field("productName").value = product.productRaw || "";
		field("versionScheme").value = "NUMERIC_DOTTED";
		field("omittedComponent").value = "ZERO_FILL";
		field("cpe").value = "";
		field("purl").value = "";
		field("note").value = "";
		const syncOmitted = () => {
			const numeric = field("versionScheme").value === "NUMERIC_DOTTED";
			field("omittedComponent").disabled = !numeric;
			field("omittedComponent").closest(".form-field").hidden = !numeric;
		};
		syncOmitted();
		const onChange = (event) => {
			if (event.target === field("versionScheme")) {
				syncOmitted();
			}
		};
		const onClick = async (event) => {
			const button = event.target.closest("[data-request]");
			const action = button?.getAttribute("data-request");
			if (action === "cancel") {
				closeDialog(requestDialog);
			} else if (action === "ok") {
				await withBusyButton(button, async () => {
					const scheme = field("versionScheme").value;
					try {
						const result = await apiFetch(revisionPath("product-requests"), {
							method: "POST",
							body: {
								vendorRaw: product.vendorRaw || null,
								// 원문 제품명이 빈 행은 등록할 제품명을 요청 이름으로 쓴다.
								productRaw: product.productRaw || field("productName").value,
								vendorName: field("vendorName").value,
								productName: field("productName").value,
								categoryCode: field("categoryCode").value || null,
								versionScheme: scheme,
								omittedComponent: scheme === "NUMERIC_DOTTED" ? field("omittedComponent").value : null,
								cpe: field("cpe").value || null,
								purl: field("purl").value || null,
								note: field("note").value,
							},
						});
						closeDialog(requestDialog, "ok");
						toast(result.created ? "등록을 요청했습니다. 관리자가 승인하면 표준 제품 검색으로 이 행에 연결하세요." : "같은 요청이 이미 처리 대기 중입니다.");
					} catch (error) {
						const items = error.fieldErrors?.length > 0 ? error.fieldErrors : [{ field: null, message: describeApiError(error) }];
						showFieldErrors(form, items.map((item) => item.field === "productRaw" || item.field === "vendorRaw"
							? { ...item, field: null, message: "원문 이름: " + item.message } : item));
					}
				});
			}
		};
		requestDialog.addEventListener("click", onClick);
		requestDialog.addEventListener("change", onChange);
		openDialog(requestDialog, {
			initialFocus: field("categoryCode"),
			onClose: () => {
				requestDialog.removeEventListener("click", onClick);
				requestDialog.removeEventListener("change", onChange);
			},
		});
	}

	// ------------------------------------------------------------ 비교 탭

	function conditionsText(product) {
		const parts = (product.conditions || []).map(describeCondition);
		if (product.configCheckRequired) {
			parts.push("설정 확인 필요");
		}
		return parts.join(" / ") || "-";
	}

	function renderCompare() {
		const tbody = document.querySelector("#compare-candidate-table tbody");
		const previousBox = document.getElementById("compare-previous");
		const previousBody = document.querySelector("#compare-previous-table tbody");
		clear(tbody);
		clear(previousBody);
		if (!detail || !detail.revision || !content) {
			compareBody.hidden = true;
			compareState.hidden = false;
			clear(compareState).append(el("p", { className: "state__title" }, "편집본이 있어야 비교할 수 있습니다."));
			return;
		}
		compareState.hidden = true;
		compareBody.hidden = false;
		const candidates = new Map((detail.candidates || []).map((c) => [c.seq, c]));
		const used = new Set();
		content.products.forEach((product, index) => {
			const candidate = product.candidateSeq ? candidates.get(product.candidateSeq) : null;
			if (candidate) {
				used.add(candidate.seq);
			}
			const candidateText = candidate ? conditionsText(candidate) : "(직접 추가한 행)";
			const draftText = conditionsText(product);
			const candidateFixed = candidate ? (candidate.fixedVersion || candidate.fixed || "-") : "-";
			const draftFixed = product.fixedVersion || product.fixedRaw || "-";
			const candidateName = candidate ? nameText(candidate.vendor, candidate.product) : null;
			const draftName = nameText(product.vendorRaw, product.productRaw);
			const nameChanged = candidate && nameKey(candidate.vendor, candidate.product) !== nameKey(product.vendorRaw, product.productRaw);
			const nameCell = el("td", { className: "cell-wrap" + (nameChanged ? " diff-changed" : "") });
			if (nameChanged) {
				nameCell.append(el("div", {}, `후보: ${candidateName}`), el("div", {}, `편집본: ${draftName}`));
			} else {
				nameCell.append(el("div", {}, draftName));
			}
			if (product.productId) {
				nameCell.append(el("div", { className: "form-hint" },
					`표준 제품: ${labels.get(product.productId)?.label || "(연결됨)"}`));
			}
			tbody.append(el("tr", {},
				el("td", { className: "num" }, String(index + 1)),
				nameCell,
				el("td", { className: "cell-wrap" }, candidateText),
				el("td", { className: "cell-wrap" + (candidate && candidateText !== draftText ? " diff-changed" : "") }, draftText),
				el("td", { className: "cell-wrap" + (candidate && candidateFixed !== draftFixed ? " diff-changed" : "") }, `${candidateFixed} / ${draftFixed}`)));
		});
		for (const candidate of detail.candidates || []) {
			if (!used.has(candidate.seq)) {
				tbody.append(el("tr", {},
					el("td", { className: "num" }, "-"),
					el("td", { className: "cell-wrap" }, [candidate.vendor, candidate.product].filter(Boolean).join(" / ") || "-"),
					el("td", { className: "cell-wrap" }, conditionsText(candidate)),
					el("td", { className: "cell-wrap diff-removed" }, "편집본에 없음"),
					el("td", { className: "cell-wrap" }, candidate.fixedVersion || candidate.fixed || "-")));
			}
		}
		const previous = view && view.previousApproved;
		previousBox.hidden = !previous;
		if (previous) {
			const key = (p) => p.productId || nameKey(p.vendorRaw, p.productRaw);
			// 점검 규칙에 들어가는 값을 모두 비교한다: 조건(표시 포함)·설정 확인·해결 버전(원문)·부가 조건·연결 CVE.
			const describe = (p) => [
				(p.conditions || []).map((c) => describeCondition(c)
					+ ((c.flags || []).length ? ` [${c.flags.map((f) => FLAG_LABELS[f] || f).join(", ")}]` : "")).join(" / ") || "-",
				p.configCheckRequired ? "설정 확인 필요" : null,
				p.fixedVersion ? `해결 ${p.fixedVersion}` : (p.fixedRaw ? `해결(원문) ${p.fixedRaw}` : null),
				p.qualifiers ? `부가 조건 ${p.qualifiers}` : null,
				(p.cveIds || []).length ? `CVE ${[...p.cveIds].sort().join(", ")}` : null,
			].filter(Boolean).join(" · ");
			const before = new Map(previous.products.map((p) => [key(p), p]));
			const after = new Map(content.products.map((p) => [key(p), p]));
			const label = (p) => (p.productId && labels.get(p.productId)?.label) || [p.vendorRaw, p.productRaw].filter(Boolean).join(" / ") || "-";
			let same = 0;
			for (const [k, p] of after) {
				const old = before.get(k);
				if (!old) {
					previousBody.append(el("tr", {}, el("td", {}, "추가"), el("td", { className: "cell-wrap" }, label(p)), el("td", {}, "-"), el("td", { className: "cell-wrap diff-changed" }, describe(p))));
				} else if (describe(old) !== describe(p)
					|| nameKey(old.vendorRaw, old.productRaw) !== nameKey(p.vendorRaw, p.productRaw)) {
					// 표준 제품이 같아도 원문 제조사·제품 이름을 바꿨으면 변경으로 보인다.
					const renamed = nameKey(old.vendorRaw, old.productRaw) !== nameKey(p.vendorRaw, p.productRaw);
					const nameCell = el("td", { className: "cell-wrap" + (renamed ? " diff-changed" : "") }, label(p));
					if (renamed) {
						nameCell.append(el("div", { className: "form-hint" },
							`원문 이름: ${nameText(old.vendorRaw, old.productRaw)} → ${nameText(p.vendorRaw, p.productRaw)}`));
					}
					const changed = describe(old) !== describe(p);
					previousBody.append(el("tr", {}, el("td", {}, "변경"), nameCell, el("td", { className: "cell-wrap" }, describe(old)), el("td", { className: "cell-wrap" + (changed ? " diff-changed" : "") }, describe(p))));
				} else {
					same++;
				}
			}
			for (const [k, p] of before) {
				if (!after.has(k)) {
					previousBody.append(el("tr", {}, el("td", {}, "삭제"), el("td", { className: "cell-wrap" }, label(p)), el("td", { className: "cell-wrap" }, describe(p)), el("td", { className: "cell-wrap diff-removed" }, "-")));
				}
			}
			const beforeCves = previous.cves.filter((c) => !c.excluded).map((c) => c.cveId).join(", ") || "없음";
			const afterCves = activeCves().join(", ") || "없음";
			if (beforeCves !== afterCves) {
				previousBody.append(el("tr", {}, el("td", {}, "CVE"), el("td", {}, "-"), el("td", { className: "cell-wrap mono" }, beforeCves), el("td", { className: "cell-wrap mono diff-changed" }, afterCves)));
			}
			const changed = previousBody.childElementCount;
			previousBody.append(el("tr", {}, el("td", { colspan: "4", className: "cell-muted" },
				changed === 0
					? `이전 승인판과 규칙 차이가 없습니다(바뀌지 않은 제품 행 ${same}건). 근거 줄·메모만 바꾼 경우도 여기에 해당합니다.`
					: `위에 보인 차이 외에 바뀌지 않은 제품 행 ${same}건`)));
		}
	}

	// ------------------------------------------------------------ 이벤트

	form.addEventListener("input", (event) => {
		if (event.target.matches("input[type='text'], input:not([type]), textarea")) {
			bind(event.target);
		}
	});
	form.addEventListener("change", (event) => {
		if (event.target.matches("input[type='checkbox'], select")) {
			bind(event.target);
		} else if (event.target.matches("input[type='text'], input:not([type])") && event.target.getAttribute("data-path")?.endsWith(".cveId")) {
			bind(event.target);
		}
	});
	form.addEventListener("click", onFormClick);
	form.addEventListener("keydown", (event) => {
		if (event.key === "Enter" && event.target.matches("[data-search]")) {
			event.preventDefault();
			search(event.target.getAttribute("data-search"));
		}
	});
	form.addEventListener("submit", (event) => event.preventDefault());
	window.addEventListener("beforeunload", (event) => {
		if (dirty && editable) {
			event.preventDefault();
		}
	});

	return {
		load,
		linkTo,
		canLink,
		/** 저장하지 않은 편집이 있는지(다른 행으로 옮길 때 확인용). */
		isDirty: () => dirty && editable,
		/** 비교 탭을 열 때 저장 전 편집 내용까지 반영해 다시 그린다. */
		refreshCompare: () => renderCompare(),
	};
}
