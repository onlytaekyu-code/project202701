/*
 * sub01 SCR-04 공지 추출 검토(DEV-02-01). 편집·비교 탭과 재수신 연결은 advisory-draft.js(DEV-02-02·03, D-052).
 * - 목록: GET /api/v1/advisory-reviews(reportMonth, source, status, q, batchId, page, size). 조건과 고른 공지(receipt)는 URL에 유지한다.
 * - 상세: GET /api/v1/advisory-reviews/{receiptId}. 원문(줄 번호·근거 줄 표시) / 추출 결과 / 같은 공지 후보 탭.
 * - 후보 추출: POST .../{receiptId}/extract {rerun:false}. 다시 추출은 초안만, 확인 후 {rerun:true, expectedRowVersion}.
 * - 일괄 추출: 업로드로 좁혀 볼 때 POST /api/v1/advisory-imports/{batchId}/extract. 남은 행이 있으면(more) 끝까지 이어서 부른다.
 *   추출과 함께 편집본을 만들고 이름이 하나로만 맞는 표준 제품을 연결한다(D-067).
 * - 판정 칩(D-067, D-068): 목록 행의 flags로 "입력 필요 N · 확인 M / 확인 N / 저장 가능"을 보인다.
 * - 일괄 처리: 초안을 골라 POST /api/v1/advisory-reviews/bulk {action, items, note}. 서버가 건마다 다시 검사하고 건별 결과를 준다.
 *   실패한 건은 선택한 채로 남긴다. 선택은 현재 페이지 범위이며 페이지·조건이 바뀌면 비운다.
 * - 조건 오류는 입력 영역과 분리한 오류 상자에 모은다. 서버 값은 textContent로만 넣는다.
 * - 같은 공지 후보로 옮겨 갈 때만 방문 기록을 쌓는다. 뒤로 가기로 원래 행과 보던 탭에 돌아온다.
 */

import { apiFetch } from "../../core/api.js";
import { confirmDialog } from "../../core/dialog.js";
import { clear, el, fitToViewport, setText } from "../../core/dom.js";
import { withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { createSelection } from "../../core/selection.js";
import { PAGE_SIZES, createUrlState } from "../../core/url-state.js";
import { FLAG_LABELS, STATUS_LABELS, createDraftEditor, describeCondition, describeLocated } from "./advisory-draft.js";

const FILTER_KEYS = ["reportMonth", "source", "status", "q", "row", "batchId"];
const STATE_KEYS = [...FILTER_KEYS, "receipt"];
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

const FIELD_LABELS = {
	reportMonth: "기준월",
	source: "출처",
	status: "추출 상태",
	q: "제목·CVE",
	row: "행",
	batchId: "업로드",
	page: "페이지",
	size: "페이지 크기",
};
const STATUS_BADGE = {
	NOT_EXTRACTED: "badge--neutral",
	DRAFT: "badge--info",
	REVIEW_REQUIRED: "badge--warning",
	APPROVED: "badge--success",
	DEFERRED: "badge--warning",
	SUPERSEDED: "badge--neutral",
	LINKED: "badge--neutral",
};

/** 목록 판정 칩(D-067). flags가 없으면(편집본 없음·진행 중이 아님) 칩을 보이지 않는다. */
export function verdictOf(flags) {
	if (!flags) {
		return null;
	}
	if (flags.blockers > 0) {
		const more = flags.warnings > 0 ? ` · 확인 ${flags.warnings}` : "";
		return { kind: "BLOCKED", label: `입력 필요 ${flags.blockers}${more}`, badge: "badge--danger" };
	}
	if (flags.warnings > 0) {
		return { kind: "WARN", label: `확인 ${flags.warnings}`, badge: "badge--warning" };
	}
	return { kind: "READY", label: "저장 가능", badge: "badge--success" };
}

/** 일괄 처리 실패 이유 코드의 안내. */
const BULK_FAILURES = {
	REVISION_CONFLICT: "다른 사용자가 먼저 바꿨습니다. 목록을 새로 불러왔으니 다시 확인하세요.",
	STATE_CONFLICT: "지금 상태에서는 처리할 수 없습니다(이미 저장·보류했거나 재수신으로 연결된 행).",
	NOT_FOUND: "공지를 찾을 수 없습니다.",
	INTERNAL_ERROR: "처리하지 못했습니다. 잠시 뒤 이 건만 다시 시도하세요.",
};

const page = document.getElementById("advisory-review-page");

if (page) {
	const urlState = createUrlState(STATE_KEYS);
	const form = document.getElementById("review-filter");
	const resetButton = document.getElementById("review-filter-reset");
	const queryError = document.getElementById("review-query-error");
	const alertBox = document.getElementById("review-alert");
	const batchBar = document.getElementById("review-batch-bar");
	const batchLabel = document.getElementById("review-batch-label");
	const batchClear = document.getElementById("review-batch-clear");
	const batchExtract = document.getElementById("review-batch-extract");
	const sizeSelect = document.getElementById("review-page-size");
	const table = document.getElementById("review-table");
	const tbody = document.getElementById("review-tbody");
	const stateBox = document.getElementById("review-state");
	const countText = document.getElementById("review-result-count");
	const asOfText = document.getElementById("review-result-asof");
	const prevButton = document.getElementById("review-prev");
	const nextButton = document.getElementById("review-next");
	const pageInfo = document.getElementById("review-page-info");
	const detailEmpty = document.getElementById("detail-empty");
	const detailBody = document.getElementById("detail-body");
	const detailMeta = document.getElementById("detail-meta");
	const detailSection = detailBody.closest(".review-layout__detail");
	fitToViewport(detailSection);
	const rerunDialog = document.getElementById("rerun-dialog");
	const batchDialog = document.getElementById("batch-dialog");
	const unsavedDialog = document.getElementById("unsaved-dialog");
	const tabs = [...page.querySelectorAll('[role="tab"]')];
	const editTab = document.getElementById("tab-edit");
	const bulkCount = document.getElementById("review-bulk-count");
	const bulkNote = document.getElementById("review-bulk-note");
	const bulkSubmit = document.getElementById("review-bulk-submit");
	const bulkDefer = document.getElementById("review-bulk-defer");
	const bulkResult = document.getElementById("review-bulk-result");
	const selectReady = document.getElementById("review-select-ready");
	const onlyIssues = document.getElementById("review-only-issues");
	const pageVerdicts = document.getElementById("review-page-verdicts");
	/** 현재 페이지의 목록 행(판 ID → 행). 일괄 처리의 row_version과 결과 표시 이름을 여기서 읽는다. */
	const pageItems = new Map();
	const selection = createSelection(updateBulkUi);

	let state = urlState.read();
	let totalPages = 1;
	let listSeq = 0;
	let detailSeq = 0;
	let detail = null;

	const editor = createDraftEditor({
		page,
		canApprove: page.getAttribute("data-can-approve") === "true",
		showAlert: (message, traceId, kind) => showAlert(message, traceId, kind),
		hideAlert: () => hideAlert(),
		onChanged: () => {
			loadList();
			if (state.receipt) {
				loadDetail(state.receipt, { tab: "tab-edit" });
			}
		},
		onView: (revisionState) => {
			if (detail) {
				// 편집본 저장·검토 요청 등으로 판 row_version이 올라가면 이 화면의 값도 맞춘다
				// (다시 추출이 옛 row_version을 보내 409가 나지 않게).
				if (revisionState && detail.revision && detail.revision.id === revisionState.revisionId) {
					detail.revision.rowVersion = revisionState.rowVersion;
				}
				renderSame(detail.sameAdvisories);
			}
		},
	});

	/** 저장하지 않은 편집이 있으면 버릴지 묻는다. */
	async function confirmLeave() {
		return !editor.isDirty() || confirmDialog(unsavedDialog);
	}

	// ------------------------------------------------------------ 목록

	function fillForm() {
		for (const key of FILTER_KEYS) {
			const input = form.elements.namedItem(key);
			if (input) {
				input.value = state[key] || "";
			}
		}
		sizeSelect.value = String(state.size);
		const batchId = state.batchId || "";
		batchBar.hidden = batchId === "";
		setText(batchLabel, batchId);
	}

	function readForm() {
		const changes = {};
		for (const key of FILTER_KEYS) {
			const input = form.elements.namedItem(key);
			if (input) {
				changes[key] = input.value.trim();
			}
		}
		return changes;
	}

	/** 주소에 직접 넣어 화면이 조용히 바꾸게 되는 값(페이지 크기)과 형식이 틀린 업로드 ID를 먼저 알린다. */
	function invalidUrlValues() {
		const errors = [];
		const raw = new URLSearchParams(window.location.search).get("size");
		if (raw !== null && raw !== "" && !PAGE_SIZES.includes(Number(raw))) {
			errors.push({ field: "size", message: "페이지 크기는 20, 50, 100 중 하나입니다." });
		}
		if (state.batchId && !UUID_PATTERN.test(state.batchId)) {
			errors.push({ field: "batchId", message: "업로드 ID 형식이 올바르지 않습니다." });
		}
		return errors;
	}

	async function loadList() {
		const seq = ++listSeq;
		const urlErrors = invalidUrlValues();
		if (urlErrors.length > 0) {
			showQueryErrors(urlErrors, null);
			return;
		}
		clear(tbody);
		table.setAttribute("aria-busy", "true");
		stateBox.hidden = false;
		clear(stateBox).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		prevButton.disabled = true;
		nextButton.disabled = true;
		const query = { page: state.page - 1, size: state.size };
		for (const key of FILTER_KEYS) {
			query[key] = state[key];
		}
		try {
			const data = await apiFetch("/api/v1/advisory-reviews", { query });
			if (seq !== listSeq) {
				return;
			}
			totalPages = Math.max(1, Math.ceil(data.total / data.size));
			if (data.items.length === 0 && data.total > 0 && state.page > totalPages) {
				state = urlState.goToPage(state, totalPages);
				loadList();
				return;
			}
			clearQueryErrors();
			renderList(data);
		} catch (error) {
			if (seq !== listSeq) {
				return;
			}
			if (error.status === 400) {
				showQueryErrors(error.fieldErrors.length > 0 ? error.fieldErrors : [{ field: null, message: describeApiError(error) }], error.traceId);
				return;
			}
			table.removeAttribute("aria-busy");
			clear(stateBox).append(
				el("p", { className: "state__title" }, "공지 목록을 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
			if (error.traceId) {
				stateBox.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
			}
			if (error.status !== 403) {
				stateBox.append(el("div", { className: "form-actions state__actions" },
					el("button", { type: "button", className: "button button--secondary", "data-action": "retry" }, "다시 시도")));
			}
		}
	}

	function renderList(data) {
		table.removeAttribute("aria-busy");
		clear(tbody);
		pageItems.clear();
		for (const item of data.items) {
			if (item.revisionId) {
				pageItems.set(item.revisionId, item);
			}
			tbody.append(renderRow(item));
		}
		selection.retainVisible([...pageItems.keys()].filter((id) => selectable(pageItems.get(id))));
		applyIssueFilter();
		renderPageVerdicts();
		setText(countText, `총 ${data.total.toLocaleString("ko-KR")}건`);
		setText(asOfText, "(기준 시각 " + formatDateTime(data.asOf, { seconds: true }) + ")");
		setText(pageInfo, `${state.page} / ${totalPages} 페이지`);
		prevButton.disabled = state.page <= 1;
		nextButton.disabled = state.page >= totalPages;
		if (data.items.length === 0) {
			const filtered = FILTER_KEYS.some((key) => state[key]);
			clear(stateBox).append(el("p", { className: "state__title" },
				filtered ? "조건에 맞는 공지가 없습니다." : "적재한 공지가 없습니다. 공지 업로드에서 파일을 적재하세요."));
			stateBox.hidden = false;
		} else {
			stateBox.hidden = true;
			clear(stateBox);
		}
		announce(`공지 ${data.total}건을 불러왔습니다.`);
	}

	/** 일괄 처리할 수 있는 행: 편집본이 있는 초안(재수신 연결 행 제외). 보류도 초안에서 한다. */
	function selectable(item) {
		return Boolean(item && item.revisionId && item.revisionStatus === "DRAFT" && !item.linked && item.flags);
	}

	function itemLabel(item) {
		return `${item.reportMonth} ${item.rowNumber}행`;
	}

	function renderRow(item) {
		const status = item.linked ? "LINKED" : (item.revisionStatus || "NOT_EXTRACTED");
		const verdict = item.revisionStatus === "DRAFT" && !item.linked ? verdictOf(item.flags) : null;
		const row = el("tr", { "data-receipt": item.receiptId, "data-verdict": verdict ? verdict.kind : "NONE",
			className: item.receiptId === state.receipt ? "is-selected" : null });
		const checkCell = el("td", { className: "col-check" });
		if (selectable(item)) {
			checkCell.append(el("input", { type: "checkbox", "data-select": item.revisionId,
				"aria-label": itemLabel(item) + " 선택", checked: selection.has(item.revisionId) }));
		}
		const verdictCell = el("td", {});
		if (verdict) {
			verdictCell.append(el("span", { className: "badge " + verdict.badge }, verdict.label));
		} else if (item.revisionStatus === "DRAFT" && !item.linked) {
			verdictCell.append(el("span", { className: "badge badge--neutral" }, "편집본 없음"));
		} else {
			verdictCell.append("-");
		}
		const titleButton = el("button", { type: "button", className: "link-button cell-wrap", "data-receipt": item.receiptId },
			item.title || "(제목 없음)");
		const statusCell = el("td", {}, el("span", { className: "badge " + (STATUS_BADGE[status] || "") }, STATUS_LABELS[status] || status));
		if (item.revNo && item.revNo > 1) {
			statusCell.append(" ", el("span", { className: "badge badge--info" }, `${item.revNo}판`));
		}
		if (item.attachmentOnly) {
			statusCell.append(" ", el("span", { className: "badge badge--warning" }, "첨부 참고"));
		}
		if (item.receiptStatus === "CANDIDATE") {
			statusCell.append(" ", el("span", { className: "badge badge--neutral" }, "제목·내용 일부 없음"));
		}
		row.append(
			checkCell,
			verdictCell,
			el("td", {}, `${item.reportMonth} · ${item.rowNumber}행`),
			el("td", { className: "cell-wrap" }, titleButton),
			el("td", { className: "cell-wrap" }, item.source || "-"),
			statusCell,
			el("td", { className: "num" }, item.cveCount === null || item.cveCount === undefined ? "-" : String(item.cveCount)),
			el("td", { className: "num" }, item.candidateCount === null || item.candidateCount === undefined ? "-" : String(item.candidateCount)));
		return row;
	}

	function showQueryErrors(items, traceId) {
		clearQueryErrors();
		table.removeAttribute("aria-busy");
		clear(tbody);
		stateBox.hidden = true;
		setText(countText, "");
		setText(asOfText, "");
		setText(pageInfo, "");
		prevButton.disabled = true;
		nextButton.disabled = true;
		const list = el("ul", {});
		for (const item of items) {
			const input = item.field === "size" ? sizeSelect : (item.field ? form.elements.namedItem(item.field) : null);
			if (input instanceof HTMLElement) {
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
		for (const input of [...form.querySelectorAll('[aria-invalid="true"]'), sizeSelect]) {
			input.removeAttribute("aria-invalid");
		}
		clear(queryError);
		queryError.hidden = true;
	}

	function resetFilters() {
		state = urlState.reset();
		clearQueryErrors();
		fillForm();
		loadList();
		showDetailEmpty();
	}

	// ------------------------------------------------------------ 상세

	function showDetailEmpty() {
		detail = null;
		detailBody.hidden = true;
		detailEmpty.hidden = false;
		clear(detailEmpty).append(el("p", { className: "state__title" }, "왼쪽 목록에서 공지를 고르세요."));
	}

	/**
	 * moved: 같은 공지 후보 탭에서 다른 수신 행으로 옮겨 온 경우(원문 탭으로 바꾸고 위치를 표시한다).
	 * 이때만 방문 기록을 쌓고, 지금 항목에는 보던 탭을 남겨 뒤로 가기로 원래 행·탭에 돌아오게 한다.
	 */
	async function selectReceipt(receiptId, { moved = false } = {}) {
		if (receiptId !== state.receipt && !(await confirmLeave())) {
			return;
		}
		state = { ...state, receipt: receiptId };
		if (moved) {
			window.history.replaceState({ tab: selectedTabId() }, "");
			urlState.write(state, { push: true });
			window.history.replaceState({ moved: true }, "");
		} else {
			urlState.write(state, { push: false });
		}
		for (const row of tbody.querySelectorAll("tr[data-receipt]")) {
			row.classList.toggle("is-selected", row.getAttribute("data-receipt") === receiptId);
		}
		loadDetail(receiptId, { moved });
	}

	/** tab: 상세를 그린 뒤 고를 탭 id(방문 기록에 남긴 값). moved가 있으면 원문 탭이 우선이다. */
	async function loadDetail(receiptId, { moved = false, tab = null } = {}) {
		const seq = ++detailSeq;
		hideAlert();
		detailBody.hidden = true;
		detailEmpty.hidden = false;
		clear(detailEmpty).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		try {
			const data = await apiFetch("/api/v1/advisory-reviews/" + encodeURIComponent(receiptId));
			if (seq !== detailSeq) {
				return;
			}
			renderDetail(data);
			if (moved) {
				showMovedPosition();
			} else if (tab) {
				const target = tabs.find((item) => item.id === tab);
				if (target) {
					selectTab(target);
				}
			}
		} catch (error) {
			if (seq !== detailSeq) {
				return;
			}
			clear(detailEmpty).append(
				el("p", { className: "state__title" }, error.status === 404 ? "공지를 찾을 수 없습니다." : "공지를 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
		}
	}

	function renderDetail(data) {
		detail = data;
		const receipt = data.receipt;
		const revision = data.revision;
		detailEmpty.hidden = true;
		detailBody.hidden = false;
		setText(document.getElementById("detail-title"), receipt.title || "(제목 없음)");
		detailMeta.classList.remove("is-moved");
		setText(detailMeta,
			`${receipt.reportMonth} · ${receipt.originalFilename || ""} · ${receipt.sheetName} ${receipt.rowNumber}행`
			+ (revision ? ` · 공지 ${revision.revNo}판 ${STATUS_LABELS[revision.status] || revision.status}` : " · 미추출"));

		const notices = document.getElementById("detail-notices");
		clear(notices);
		if (receipt.status === "CANDIDATE") {
			notices.append(el("p", { className: "alert alert--warning" }, "제목·내용 중 하나가 없는 행입니다. 검토는 할 수 있지만 승인할 수 없습니다."));
		}
		if (revision && revision.attachmentOnly) {
			notices.append(el("p", { className: "alert alert--info" }, "영향 제품이 첨부파일로만 안내되어 있습니다. 추가자료 필요로 처리할지 검토하세요(상태는 자동으로 바뀌지 않습니다)."));
		}
		if (revision && revision.truncated) {
			notices.append(el("p", { className: "alert alert--warning" }, "CVE 또는 영향 제품 줄이 상한을 넘어 일부만 추출했습니다. 원문을 확인하세요."));
		}
		if (revision && revision.status === "DRAFT" && !revision.linked && revision.rulesVersion !== data.currentRulesVersion) {
			notices.append(el("p", { className: "alert alert--info" },
				`추출 규칙이 바뀌었습니다(추출 당시 ${revision.rulesVersion}, 현재 ${data.currentRulesVersion}). 필요하면 다시 추출하세요.`));
		}

		const actions = document.getElementById("detail-actions");
		clear(actions);
		if (!revision) {
			const button = el("button", { type: "button", className: "button button--primary" }, "후보 추출");
			button.addEventListener("click", () => withBusyButton(button, () => extract(false)));
			actions.append(button);
		} else if (revision.status === "DRAFT" && !revision.linked) {
			// 재수신으로 연결된 행은 다시 추출하지 않는다(연결 해제 후 가능).
			const button = el("button", { type: "button", className: "button button--secondary" }, "다시 추출");
			button.addEventListener("click", () => withBusyButton(button, () => extract(true)));
			actions.append(button);
		}

		renderSource(receipt, data.candidates);
		renderExtract(data);
		renderSame(data.sameAdvisories);
		editor.load(data);
	}

	/** 제목이 같아 이동이 눈에 띄지 않으므로 원문 탭으로 바꾸고 위치 줄을 근거 줄과 같은 방식으로 표시한다. */
	function showMovedPosition() {
		selectTab(tabs[0]);
		detailMeta.classList.add("is-moved");
		detailSection.scrollTop = 0;
		announce(detailMeta.textContent + " 수신 행으로 이동했습니다.");
	}

	function renderSource(receipt, candidates) {
		const fields = document.getElementById("source-fields");
		clear(fields);
		const items = [
			["출처", receipt.source],
			["등록일", receipt.registered],
			["기관", receipt.tenantName],
			["조치 필요사항", receipt.requiredAction],
			["비고", receipt.remark],
			["조치 내용", receipt.actionDetail],
			["조치 예정일", receipt.actionDue],
			["조치일", receipt.completed],
		];
		for (const [label, value] of items) {
			if (value) {
				fields.append(el("dt", {}, label), el("dd", { className: "cell-wrap" }, value));
			}
		}
		if (receipt.warnings && receipt.warnings.length > 0) {
			fields.append(el("dt", {}, "적재 경고"), el("dd", {}, receipt.warnings.join(", ")));
		}
		const evidence = new Set((candidates || []).map((c) => c.lineNo));
		const lines = document.getElementById("source-lines");
		clear(lines);
		const text = receipt.content || "";
		if (text === "") {
			lines.append(el("li", { className: "source-lines__empty" }, "(내용 없음)"));
			return;
		}
		text.split(/\r?\n/).forEach((line, index) => {
			const number = index + 1;
			lines.append(el("li", { id: "source-line-" + number, className: evidence.has(number) ? "is-evidence" : null },
				line === "" ? " " : line));
		});
	}

	function renderExtract(data) {
		const empty = document.getElementById("extract-empty");
		const body = document.getElementById("extract-body");
		const revision = data.revision;
		if (!revision) {
			body.hidden = true;
			empty.hidden = false;
			clear(empty).append(el("p", { className: "state__title" }, "아직 추출하지 않았습니다. [후보 추출]을 누르세요."));
			return;
		}
		empty.hidden = true;
		body.hidden = false;
		const summary = document.getElementById("extract-summary");
		clear(summary);
		for (const [label, value] of [
			["추출", `${formatDateTime(revision.extractedAt)} ${revision.extractedBy || ""} (규칙 ${revision.rulesVersion})`],
			["CVE", `${revision.cveCount}개${revision.cveCount === 0 ? " (CVE 없음: 공지 단위 확인 항목)" : ""}`],
			["영향 제품 후보", `${revision.candidateCount}줄${revision.affectedSection ? "" : " (영향 제품 절을 찾지 못함)"}`],
		]) {
			summary.append(el("dt", {}, label), el("dd", {}, value));
		}

		const cveList = document.getElementById("cve-list");
		clear(cveList);
		if (data.cves.length === 0) {
			cveList.append("없음");
		}
		for (const cve of data.cves) {
			cveList.append(el("span", { className: "badge badge--neutral mono", title: `${cve.firstLine}줄에서 처음, ${cve.occurrences}회` }, cve.cveId), " ");
		}

		const tbodyCandidates = document.querySelector("#candidate-table tbody");
		clear(tbodyCandidates);
		document.getElementById("candidate-empty").hidden = data.candidates.length > 0;
		for (const candidate of data.candidates) {
			const lineLink = el("a", { href: "#source-line-" + candidate.lineNo, "data-line": String(candidate.lineNo) }, String(candidate.lineNo));
			const product = [candidate.vendor, candidate.product].filter(Boolean).join(" / ") || "-";
			const interpretation = el("td", { className: "cell-wrap" });
			for (const condition of candidate.conditions) {
				const line = el("div", { className: "condition" }, describeCondition(condition));
				for (const flag of condition.flags || []) {
					line.append(" ", el("span", { className: "badge " + (flag === "BRANCH_ESTIMATED" || flag === "REVIEW_REQUIRED" ? "badge--warning" : "badge--neutral") },
						FLAG_LABELS[flag] || flag));
				}
				interpretation.append(line);
			}
			tbodyCandidates.append(el("tr", {},
				el("td", { className: "num" }, lineLink),
				el("td", { className: "mono" }, candidate.cveId || "-"),
				el("td", { className: "cell-wrap" }, product),
				el("td", { className: "cell-wrap" }, candidate.affected || "-"),
				interpretation,
				el("td", { className: "cell-wrap" }, candidate.fixedVersion
					? candidate.fixedVersion
					: (candidate.fixed ? `${candidate.fixed} (원문)` : "-"))));
		}
	}

	function renderSame(items) {
		setText(document.getElementById("same-count"), items.length > 0 ? `(${items.length})` : "");
		const body = document.querySelector("#same-table tbody");
		clear(body);
		document.getElementById("same-empty").hidden = items.length > 0;
		document.querySelector("#same-table").closest(".table-wrap").hidden = items.length === 0;
		for (const item of items) {
			const status = item.linkedAdvisoryId ? "LINKED" : (item.revisionStatus || "NOT_EXTRACTED");
			const open = el("button", { type: "button", className: "link-button", "data-receipt": item.receiptId }, item.reportMonth);
			const link = editor.canLink(item)
				? el("button", { type: "button", className: "button button--secondary button--small", "data-link": item.receiptId }, "재수신으로 연결")
				: null;
			body.append(el("tr", {},
				el("td", {}, open),
				el("td", { className: "cell-wrap" }, item.originalFilename || "-"),
				el("td", { className: "num" }, `${item.sheetName} ${item.rowNumber}`),
				el("td", {}, STATUS_LABELS[status] || status),
				el("td", {}, link)));
		}
	}

	// ------------------------------------------------------------ 추출

	async function extract(rerun) {
		if (!detail) {
			return;
		}
		if (rerun && !(await confirmDialog(rerunDialog))) {
			return;
		}
		hideAlert();
		const receiptId = detail.receipt.id;
		try {
			const result = await apiFetch("/api/v1/advisory-reviews/" + encodeURIComponent(receiptId) + "/extract", {
				method: "POST",
				body: rerun ? { rerun: true, expectedRowVersion: detail.revision.rowVersion } : { rerun: false },
			});
			renderDetail(result.detail);
			toast(rerun ? "후보를 다시 추출했습니다." : (result.created ? "공지를 등록하고 후보를 추출했습니다." : "이미 추출한 공지입니다."));
			loadList();
		} catch (error) {
			let message = describeApiError(error);
			if (error.code === "REVISION_CONFLICT") {
				message = "다른 사용자가 먼저 이 공지를 바꿨습니다. 최신 내용을 다시 불러왔습니다.";
				loadDetail(receiptId);
			} else if (error.code === "STATE_CONFLICT") {
				message = "현재 상태에서는 다시 추출할 수 없습니다(초안이 아니거나, 재수신으로 연결된 행이거나, 적재되지 않은 행). 최신 상태를 다시 불러왔습니다.";
				loadDetail(receiptId);
			}
			showAlert(message, error.traceId);
		}
	}

	/** 일괄 추출: 서버가 한 번에 상한만큼 처리하므로 남은 행이 없을 때까지 이어서 부른다(진행 상황 표시). */
	async function extractBatch() {
		if (!state.batchId || !(await confirmDialog(batchDialog))) {
			return;
		}
		hideAlert();
		const total = { extracted: 0, drafts: 0, productRows: 0, productLinked: 0, attachmentOnly: 0, withoutCve: 0, reextracted: 0 };
		// 고친 편집본은 매 회차 다시 건너뛰므로 더하지 않고 가장 큰 값을 쓴다.
		let skippedEdited = 0;
		// 서버 상한이 200행이므로 50번이면 1만 행이다. 끝나지 않으면 멈추고 알린다(무한 반복 방지).
		const maxRounds = 50;
		let partial = false;
		try {
			for (let round = 1; round <= maxRounds; round++) {
				const result = await apiFetch("/api/v1/advisory-imports/" + encodeURIComponent(state.batchId) + "/extract", {
					method: "POST",
					timeoutMs: 120000,
				});
				for (const key of Object.keys(total)) {
					total[key] += result[key] || 0;
				}
				skippedEdited = Math.max(skippedEdited, result.skippedEdited || 0);
				if (!result.more) {
					break;
				}
				if (round === maxRounds) {
					partial = true;
					break;
				}
				showAlert(`처리 중입니다: 공지 ${total.extracted}건 등록, 편집본 ${total.drafts}건 생성. 창을 닫지 마세요.`, null, "alert--info");
			}
			if (partial) {
				showAlert("처리할 행이 많아 일부만 처리했습니다. 일괄 추출을 한 번 더 누르세요.", null, "alert--info");
			} else {
				hideAlert();
			}
			const rerun = total.reextracted > 0 ? `새 추출 규칙으로 ${total.reextracted}건을 다시 추출해 편집본을 새로 만들었습니다. ` : "";
			const skipped = skippedEdited > 0
				? `편집한 초안 ${skippedEdited}건은 덮어쓰지 않았습니다(건을 열어 [다시 추출]로 후보를 비교하세요). ` : "";
			toast(`공지 ${total.extracted}건을 등록하고 편집본 ${total.drafts}건을 만들었습니다. ${rerun}${skipped}`
				+ `영향 제품 ${total.productRows}행 중 ${total.productLinked}행은 표준 제품을 자동으로 연결했습니다. 판정 칩을 보고 문제 있는 건부터 확인하세요.`);
			loadList();
			if (state.receipt) {
				loadDetail(state.receipt);
			}
		} catch (error) {
			loadList();
			showAlert(error.code === "STATE_CONFLICT" ? "적재가 끝난 업로드만 일괄 추출할 수 있습니다."
				: `${describeApiError(error)} 지금까지 처리한 공지(${total.extracted}건)는 반영되었습니다. 다시 누르면 남은 행부터 처리합니다.`, error.traceId);
		}
	}

	// ------------------------------------------------------------ 일괄 처리(D-067)

	function updateBulkUi(count) {
		setText(bulkCount, `선택 ${count}건`);
		bulkSubmit.disabled = count === 0;
		bulkDefer.disabled = count === 0;
	}

	/** "문제 있는 건만 보기": 이 페이지에서 저장 가능·판정 없는 행을 숨긴다(서버 필터는 다음 단계). */
	function applyIssueFilter() {
		for (const row of tbody.querySelectorAll("tr[data-verdict]")) {
			const verdict = row.getAttribute("data-verdict");
			row.hidden = onlyIssues.checked && verdict !== "BLOCKED" && verdict !== "WARN";
		}
	}

	/** 이 페이지에서 일괄 처리할 수 있는 행의 판정별 ID. */
	function pageVerdictIds() {
		const ids = { READY: [], WARN: [], BLOCKED: [] };
		for (const [id, item] of pageItems) {
			if (selectable(item)) {
				ids[verdictOf(item.flags).kind].push(id);
			}
		}
		return ids;
	}

	/** 이 페이지 판정 수를 버튼 옆에 늘 보인다. 저장 가능 건이 없으면 버튼을 끄고 이유를 보인다. */
	function renderPageVerdicts() {
		const ids = pageVerdictIds();
		selectReady.textContent = `저장 가능 건 모두 선택(${ids.READY.length}건)`;
		selectReady.disabled = ids.READY.length === 0;
		const parts = [`저장 가능 ${ids.READY.length}`, `확인 필요 ${ids.WARN.length}`, `입력 필요 ${ids.BLOCKED.length}`];
		let text = "이 페이지 초안: " + parts.join(", ");
		if (ids.READY.length === 0 && ids.WARN.length + ids.BLOCKED.length > 0) {
			text += ". 저장 가능 건이 없습니다. 건을 열어 표시된 항목을 고치거나 [확인함]을 체크해 보관하면 저장 가능이 됩니다.";
		}
		setText(pageVerdicts, text);
	}

	function selectReadyItems() {
		const ready = pageVerdictIds().READY;
		for (const id of ready) {
			selection.toggle(id, true);
		}
		syncCheckboxes();
		announce(ready.length > 0 ? `저장 가능 ${ready.length}건을 선택했습니다.` : "이 페이지에 저장 가능 건이 없습니다.");
	}

	function syncCheckboxes() {
		for (const box of tbody.querySelectorAll("input[data-select]")) {
			box.checked = selection.has(box.getAttribute("data-select"));
		}
	}

	async function runBulk(action) {
		const note = bulkNote.value.trim();
		if (!note) {
			showAlert(action === "SUBMIT" ? "선택한 건에 함께 남길 검토 의견을 적어 주세요(의견이 이미 있는 건은 그 의견을 씁니다)."
				: "보류 사유를 적어 주세요.", null, "alert--warning");
			bulkNote.focus();
			return;
		}
		if (editor.isDirty() && !(await confirmLeave())) {
			return;
		}
		hideAlert();
		const ids = selection.ids();
		const items = ids.map((id) => ({ revisionId: id, expectedRowVersion: pageItems.get(id).rowVersion }));
		try {
			const result = await apiFetch("/api/v1/advisory-reviews/bulk", { method: "POST", body: { action, items, note } });
			showBulkResult(result);
			selection.clear();
			for (const item of result.results) {
				if (!item.ok) {
					selection.toggle(item.revisionId, true);
				}
			}
			if (result.succeeded > 0) {
				bulkNote.value = "";
			}
			await loadList();
			syncCheckboxes();
			if (state.receipt) {
				loadDetail(state.receipt);
			}
		} catch (error) {
			showAlert(describeApiError(error) + (error.fieldErrors.length > 0
				? " " + error.fieldErrors.map((item) => item.message).join(" ") : ""), error.traceId);
		}
	}

	function showBulkResult(result) {
		const word = result.action === "SUBMIT" ? "검토 완료 저장" : "보류";
		clear(bulkResult);
		bulkResult.className = "alert " + (result.failed > 0 ? "alert--warning" : "alert--info");
		bulkResult.append(el("p", {}, `${result.requested}건 중 ${result.succeeded}건을 ${word}했습니다.`
			+ (result.failed > 0 ? ` ${result.failed}건은 처리하지 않고 선택한 채로 두었습니다.` : "")));
		const failed = result.results.filter((item) => !item.ok);
		if (failed.length > 0) {
			const list = el("ul", {});
			for (const item of failed) {
				const source = pageItems.get(item.revisionId);
				const reasons = item.errors && item.errors.length > 0
					? item.errors.slice(0, 3).map((error) => describeLocated(error.field, error.message)).join(" / ")
					: (BULK_FAILURES[item.code] || item.code);
				const more = item.errors && item.errors.length > 3 ? ` 외 ${item.errors.length - 3}건` : "";
				const button = source ? el("button", { type: "button", className: "link-button", "data-receipt": source.receiptId },
					itemLabel(source)) : "공지";
				list.append(el("li", {}, button, ": " + reasons + more));
			}
			bulkResult.append(list);
		}
		bulkResult.hidden = false;
		bulkResult.focus();
		announce(`${result.succeeded}건 ${word}, ${result.failed}건 실패`);
	}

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

	// ------------------------------------------------------------ 탭

	function selectedTabId() {
		return tabs.find((item) => item.getAttribute("aria-selected") === "true")?.id || null;
	}

	/** 방문 기록에 남긴 화면 상태(탭, 옮겨 온 행 표시). 화면이 직접 넣은 값만 쓰고 형식이 다르면 무시한다. */
	function historyView(historyState) {
		return {
			moved: historyState?.moved === true,
			tab: typeof historyState?.tab === "string" ? historyState.tab : null,
		};
	}

	function selectTab(tab) {
		for (const item of tabs) {
			const selected = item === tab;
			item.setAttribute("aria-selected", String(selected));
			item.tabIndex = selected ? 0 : -1;
			document.getElementById(item.getAttribute("aria-controls")).hidden = !selected;
		}
		if (tab.id === "tab-compare") {
			editor.refreshCompare();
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

	// ------------------------------------------------------------ 이벤트

	form.addEventListener("submit", (event) => {
		event.preventDefault();
		state = urlState.applyFilters(state, { ...readForm(), batchId: state.batchId || "" });
		loadList();
	});
	resetButton.addEventListener("click", resetFilters);
	batchClear.addEventListener("click", () => {
		state = urlState.applyFilters(state, { batchId: "" });
		fillForm();
		loadList();
	});
	batchExtract.addEventListener("click", () => withBusyButton(batchExtract, extractBatch));
	sizeSelect.addEventListener("change", () => {
		state = urlState.applyFilters(state, { size: Number.parseInt(sizeSelect.value, 10) });
		loadList();
	});
	prevButton.addEventListener("click", () => {
		state = urlState.goToPage(state, state.page - 1);
		loadList();
	});
	nextButton.addEventListener("click", () => {
		state = urlState.goToPage(state, state.page + 1);
		loadList();
	});
	tbody.addEventListener("change", (event) => {
		const box = event.target.closest("input[data-select]");
		if (box) {
			selection.toggle(box.getAttribute("data-select"), box.checked);
		}
	});
	selectReady.addEventListener("click", selectReadyItems);
	onlyIssues.addEventListener("change", applyIssueFilter);
	bulkSubmit.addEventListener("click", () => withBusyButton(bulkSubmit, () => runBulk("SUBMIT")));
	bulkDefer.addEventListener("click", () => withBusyButton(bulkDefer, () => runBulk("DEFER")));
	bulkResult.addEventListener("click", (event) => {
		const target = event.target.closest("button[data-receipt]");
		if (target) {
			selectReceipt(target.getAttribute("data-receipt"));
		}
	});
	tbody.addEventListener("click", (event) => {
		if (event.target.closest("input[data-select], .col-check")) {
			return;
		}
		const target = event.target.closest("[data-receipt]");
		if (target) {
			selectReceipt(target.getAttribute("data-receipt"));
		}
	});
	document.getElementById("same-table").addEventListener("click", (event) => {
		const link = event.target.closest("button[data-link]");
		if (link) {
			withBusyButton(link, () => editor.linkTo(link.getAttribute("data-link")));
			return;
		}
		const target = event.target.closest("button[data-receipt]");
		if (target) {
			selectReceipt(target.getAttribute("data-receipt"), { moved: true });
		}
	});
	document.getElementById("candidate-table").addEventListener("click", (event) => {
		const link = event.target.closest("a[data-line]");
		if (link) {
			event.preventDefault();
			selectTab(tabs[0]);
			document.getElementById("source-line-" + link.getAttribute("data-line"))?.scrollIntoView({ block: "center" });
		}
	});
	function onAction(event) {
		const action = event.target.closest("[data-action]")?.getAttribute("data-action");
		if (action === "reset") {
			resetFilters();
		} else if (action === "retry") {
			loadList();
		}
	}
	stateBox.addEventListener("click", onAction);
	queryError.addEventListener("click", onAction);
	window.addEventListener("popstate", (event) => {
		state = urlState.read();
		fillForm();
		loadList();
		if (state.receipt && UUID_PATTERN.test(state.receipt)) {
			loadDetail(state.receipt, historyView(event.state));
		} else {
			showDetailEmpty();
		}
	});

	fillForm();
	loadList();
	if (state.receipt && UUID_PATTERN.test(state.receipt)) {
		loadDetail(state.receipt, historyView(window.history.state));
	}
}
