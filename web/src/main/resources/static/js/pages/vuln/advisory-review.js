/*
 * sub01 SCR-04 공지 추출 검토(DEV-02-01). 편집·비교 탭과 재수신 연결은 advisory-draft.js(DEV-02-02·03, D-052).
 * - 목록: GET /api/v1/advisory-reviews(reportMonth, source, status, q, batchId, page, size). 조건과 고른 공지(receipt)는 URL에 유지한다.
 * - 상세: GET /api/v1/advisory-reviews/{receiptId}. 원문(줄 번호·근거 줄 표시) / 추출 결과 / 같은 공지 후보 탭.
 * - 후보 추출: POST .../{receiptId}/extract {rerun:false}. 다시 추출은 초안만, 확인 후 {rerun:true, expectedRowVersion}.
 * - 일괄 추출: 업로드로 좁혀 볼 때 POST /api/v1/advisory-imports/{batchId}/extract.
 * - 조건 오류는 입력 영역과 분리한 오류 상자에 모은다. 서버 값은 textContent로만 넣는다.
 * - 같은 공지 후보로 옮겨 갈 때만 방문 기록을 쌓는다. 뒤로 가기로 원래 행과 보던 탭에 돌아온다.
 */

import { apiFetch } from "../../core/api.js";
import { confirmDialog } from "../../core/dialog.js";
import { clear, el, fitToViewport, setText } from "../../core/dom.js";
import { withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { PAGE_SIZES, createUrlState } from "../../core/url-state.js";
import { FLAG_LABELS, STATUS_LABELS, createDraftEditor, describeCondition } from "./advisory-draft.js";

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
		for (const item of data.items) {
			tbody.append(renderRow(item));
		}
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

	function renderRow(item) {
		const status = item.linked ? "LINKED" : (item.revisionStatus || "NOT_EXTRACTED");
		const row = el("tr", { "data-receipt": item.receiptId, className: item.receiptId === state.receipt ? "is-selected" : null });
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

	async function extractBatch() {
		if (!state.batchId || !(await confirmDialog(batchDialog))) {
			return;
		}
		hideAlert();
		try {
			const result = await apiFetch("/api/v1/advisory-imports/" + encodeURIComponent(state.batchId) + "/extract", {
				method: "POST",
				timeoutMs: 120000,
			});
			toast(`공지 ${result.extracted}건을 등록했습니다(제품 후보 있음 ${result.withCandidates}, 첨부 참고 ${result.attachmentOnly}, CVE 없음 ${result.withoutCve}).`);
			if (result.more) {
				showAlert("한 번에 처리하는 상한(1,000행)을 넘어 남은 행이 있습니다. 일괄 추출을 한 번 더 누르세요.", null, "alert--info");
			}
			loadList();
			if (state.receipt) {
				loadDetail(state.receipt);
			}
		} catch (error) {
			showAlert(error.code === "STATE_CONFLICT" ? "적재가 끝난 업로드만 일괄 추출할 수 있습니다." : describeApiError(error), error.traceId);
		}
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
	tbody.addEventListener("click", (event) => {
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
