/*
 * sub01 SCR-05 취약점 목록 및 규칙 상세(DEV-02-03, D-052).
 * - 목록: GET /api/v1/vulnerabilities(q, reportMonth, source, state, identifierType, page, size). 조건과 고른 취약점(vuln)은 URL에 유지.
 * - 상세: GET /api/v1/vulnerabilities/{id} (현재 규칙·출처), 규칙 이력: GET .../{id}/revisions(탭을 열 때 읽음).
 * - 수정 후보 생성(작업자): POST /api/v1/advisories/{advisoryId}/corrections {expectedRowVersion} 후 추출 검토 화면으로 이동.
 * - 효력 종료(관리자): POST /api/v1/affected-products/{id}/retire {reason}.
 * - 버튼 표시는 data-can-operate·data-can-retire를 따르고 실제 권한은 API가 검사한다. 서버 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { closeDialog, confirmDialog, openDialog } from "../../core/dialog.js";
import { clear, el, setText } from "../../core/dom.js";
import { withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { announce, describeApiError, toast } from "../../core/notify.js";
import { PAGE_SIZES, createUrlState } from "../../core/url-state.js";
import { FLAG_LABELS, STATUS_LABELS, describeCondition } from "./advisory-draft.js";

const FILTER_KEYS = ["q", "reportMonth", "source", "state", "identifierType"];
const STATE_KEYS = [...FILTER_KEYS, "vuln"];
const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const FIELD_LABELS = {
	q: "검색어",
	reportMonth: "기준월",
	source: "출처",
	state: "상태",
	identifierType: "구분",
	page: "페이지",
	size: "페이지 크기",
};
const ORIGIN_LABELS = { EXTRACTED: "본문 추출", MANUAL: "직접 추가", INTERNAL: "내부 ID" };

const page = document.getElementById("vulnerability-page");

if (page) {
	const canOperate = page.getAttribute("data-can-operate") === "true";
	const canRetire = page.getAttribute("data-can-retire") === "true";
	const urlState = createUrlState(STATE_KEYS);
	const form = document.getElementById("vuln-filter");
	const resetButton = document.getElementById("vuln-filter-reset");
	const queryError = document.getElementById("vuln-query-error");
	const alertBox = document.getElementById("vuln-alert");
	const sizeSelect = document.getElementById("vuln-page-size");
	const table = document.getElementById("vuln-table");
	const tbody = document.getElementById("vuln-tbody");
	const stateBox = document.getElementById("vuln-state");
	const countText = document.getElementById("vuln-result-count");
	const asOfText = document.getElementById("vuln-result-asof");
	const prevButton = document.getElementById("vuln-prev");
	const nextButton = document.getElementById("vuln-next");
	const pageInfo = document.getElementById("vuln-page-info");
	const detailSection = document.getElementById("vuln-detail");
	const detailClose = document.getElementById("vuln-detail-close");
	/** 상세를 열기 전 목록의 스크롤 위치(닫을 때 되돌린다) */
	let listScrollY = 0;
	const detailEmpty = document.getElementById("vuln-detail-empty");
	const detailBody = document.getElementById("vuln-detail-body");
	const retireDialog = document.getElementById("retire-dialog");
	const correctionDialog = document.getElementById("correction-dialog");
	const tabs = [...page.querySelectorAll('[role="tab"]')];
	const historyTab = document.getElementById("vtab-history");

	let state = urlState.read();
	let totalPages = 1;
	let listSeq = 0;
	let detailSeq = 0;
	let historySeq = 0;
	let detail = null;
	let historyLoadedFor = null;

	// ------------------------------------------------------------ 목록

	function fillForm() {
		for (const key of FILTER_KEYS) {
			const input = form.elements.namedItem(key);
			if (input) {
				input.value = state[key] || "";
			}
		}
		sizeSelect.value = String(state.size);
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

	async function loadList() {
		const seq = ++listSeq;
		const raw = new URLSearchParams(window.location.search).get("size");
		if (raw !== null && raw !== "" && !PAGE_SIZES.includes(Number(raw))) {
			showQueryErrors([{ field: "size", message: "페이지 크기는 20, 50, 100 중 하나입니다." }], null);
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
			const data = await apiFetch("/api/v1/vulnerabilities", { query });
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
				el("p", { className: "state__title" }, "취약점 목록을 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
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
				filtered ? "조건에 맞는 취약점이 없습니다." : "승인한 취약점이 없습니다. 추출 검토 화면에서 공지를 승인하세요."));
			stateBox.hidden = false;
		} else {
			stateBox.hidden = true;
			clear(stateBox);
		}
		announce(`취약점 ${data.total}건을 불러왔습니다.`);
	}

	function stateBadges(item) {
		const cell = el("td", {});
		if (item.ended) {
			cell.append(el("span", { className: "badge badge--neutral" }, "효력 종료"), " ");
		} else {
			cell.append(el("span", { className: "badge badge--success" }, "효력 있음"), " ");
		}
		if (item.conflict) {
			cell.append(el("span", { className: "badge badge--warning" }, "상충"), " ");
		}
		if (item.rereview) {
			cell.append(el("span", { className: "badge badge--warning" }, "재검토 필요"), " ");
		}
		return cell;
	}

	/** 영향 범위 요약(효력 있는 승인 조건 최대 3개). 제품이 여럿이면 줄마다 제품 이름을 붙인다. */
	function rangeSummary(item) {
		const preview = item.conditionPreview || [];
		const cell = el("td", { className: "cell-wrap" });
		if (preview.length === 0) {
			cell.append("-");
			return cell;
		}
		const withProduct = item.productCount > 1;
		for (const condition of preview) {
			const text = condition.kind === "CONFIG_CHECK" ? "설정 확인 필요" : describeCondition(condition);
			cell.append(el("div", { className: "condition" },
				withProduct && condition.productLabel ? `${condition.productLabel}: ${text}` : text));
		}
		if (item.conditionCount > preview.length) {
			cell.append(el("div", { className: "form-hint" }, `외 ${item.conditionCount - preview.length}건`));
		}
		return cell;
	}

	function renderRow(item) {
		const row = el("tr", { "data-vuln": item.id, className: item.id === state.vuln ? "is-selected" : null });
		const idButton = el("button", { type: "button", className: "link-button mono", "data-vuln": item.id }, item.identifier);
		const products = item.productCount === 0
			? "-"
			: item.productSummary + (item.productCount > 3 ? ` 외 ${item.productCount - 3}` : "");
		row.append(
			el("td", {}, idButton, item.identifierType === "INTERNAL" ? el("span", { className: "badge badge--info" }, "내부") : null),
			el("td", { className: "cell-wrap" }, products),
			rangeSummary(item),
			el("td", { className: "cell-wrap" }, item.fixedSummary || "-"),
			el("td", { className: "num" }, String(item.sourceCount)),
			stateBadges(item));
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

	/** 상세를 닫고 검색 조건·목록을 다시 보인다. */
	function showDetailEmpty() {
		detail = null;
		++detailSeq;
		detailBody.hidden = true;
		detailSection.hidden = true;
		page.classList.remove("is-detail-open");
	}

	/** 상세가 검색 조건·목록 자리를 채운다. */
	function openDetail() {
		if (!page.classList.contains("is-detail-open")) {
			listScrollY = window.scrollY;
			page.classList.add("is-detail-open");
			window.scrollTo(0, 0);
		}
		detailSection.hidden = false;
	}

	function markSelected(id) {
		for (const row of tbody.querySelectorAll("tr[data-vuln]")) {
			row.classList.toggle("is-selected", row.getAttribute("data-vuln") === id);
		}
	}

	function selectVulnerability(id) {
		state = { ...state, vuln: id };
		urlState.write(state, { push: false });
		markSelected(id);
		loadDetail(id);
	}

	/** 목록으로 돌아간다. 마지막으로 본 행은 선택 표시를 남기고, 보던 위치로 스크롤한다. */
	function closeDetail() {
		state = { ...state, vuln: null };
		urlState.write(state, { push: false });
		showDetailEmpty();
		window.scrollTo(0, listScrollY);
	}

	async function loadDetail(id) {
		const seq = ++detailSeq;
		hideAlert();
		historyLoadedFor = null;
		openDetail();
		detailBody.hidden = true;
		detailEmpty.hidden = false;
		clear(detailEmpty).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		try {
			const data = await apiFetch("/api/v1/vulnerabilities/" + encodeURIComponent(id));
			if (seq !== detailSeq) {
				return;
			}
			renderDetail(data);
			if (historyTab.getAttribute("aria-selected") === "true") {
				loadHistory();
			}
		} catch (error) {
			if (seq !== detailSeq) {
				return;
			}
			clear(detailEmpty).append(
				el("p", { className: "state__title" }, error.status === 404 ? "취약점을 찾을 수 없습니다." : "취약점을 불러오지 못했습니다."),
				el("p", {}, describeApiError(error)));
		}
	}

	function renderDetail(data) {
		detail = data;
		detailEmpty.hidden = true;
		detailBody.hidden = false;
		setText(document.getElementById("vuln-title"), data.identifier);
		const products = new Set(data.rules.map((r) => r.productId));
		setText(document.getElementById("vuln-meta"),
			`${data.identifierType === "INTERNAL" ? "내부 ID(CVE 없는 공지)" : "CVE"} · 출처 ${new Set(data.sources.map((s) => s.advisoryId)).size}개 공지 · 효력 있는 제품 ${products.size}개`);
		renderRules(document.querySelector("#rule-table tbody"), data.rules, { current: true });
		setText(document.getElementById("retire-hint"), canRetire
			? "규칙을 끝내려면 해당 제품 행의 [효력 종료]를 누르세요(관리자)."
			: "효력 종료는 관리자만 할 수 있습니다.");
		document.getElementById("rule-empty").hidden = data.rules.length > 0;
		renderSources(data.sources);
	}

	function conditionList(rule) {
		const cell = el("td", { className: "cell-wrap" });
		for (const condition of rule.conditions) {
			const line = el("div", { className: "condition" }, describeCondition(condition));
			for (const flag of condition.flags || []) {
				line.append(" ", el("span", { className: "badge badge--neutral" }, FLAG_LABELS[flag] || flag));
			}
			cell.append(line);
		}
		if (rule.configCheckRequired) {
			cell.append(el("div", { className: "condition" }, el("span", { className: "badge badge--warning" }, "설정 확인 필요")));
		}
		if (rule.conditions.length === 0 && !rule.configCheckRequired) {
			cell.append("-");
		}
		return cell;
	}

	function renderRules(body, rules, { current }) {
		clear(body);
		for (const rule of rules) {
			const marks = el("td", {});
			if (rule.conflict) {
				marks.append(el("span", { className: "badge badge--warning" }, "상충"), " ");
			}
			if (rule.rereviewRequired) {
				marks.append(el("span", { className: "badge badge--warning" }, "재검토 필요"), " ");
			}
			if (rule.productStatus !== "ACTIVE") {
				marks.append(el("span", { className: "badge badge--neutral" }, "제품 사용 중지"), " ");
			}
			if (rule.retiredAt) {
				marks.append(el("span", { className: "badge badge--neutral", title: `${formatDateTime(rule.retiredAt)} ${rule.retiredBy || ""}: ${rule.retiredReason || ""}` }, "효력 종료"), " ");
			}
			const evidence = [rule.qualifiers, rule.evidenceLine ? `원문 ${rule.evidenceLine}줄` : null, rule.evidenceText]
				.filter(Boolean).join(" · ") || "-";
			const advisoryLink = el("a", { href: reviewUrl(rule.originReceiptId) },
				`${rule.reportMonth} ${rule.title || "(제목 없음)"} (${rule.revNo}판)`);
			// 효력 종료 버튼은 현재 규칙 표의 맨 오른쪽 칸에 둔다(이력 표에는 작업 칸이 없다).
			const action = current ? el("td", {}) : null;
			if (action && canRetire && !rule.retiredAt) {
				action.append(el("button", {
					type: "button", className: "button button--danger button--small", "data-retire": rule.id,
					"data-label": `${rule.productLabel} (${rule.reportMonth} 공지 ${rule.seq}행)`,
				}, "효력 종료"));
			}
			body.append(el("tr", {},
				el("td", { className: "cell-wrap" }, rule.productLabel,
					rule.vendorRaw || rule.productRaw ? el("div", { className: "form-hint" }, `원문: ${[rule.vendorRaw, rule.productRaw].filter(Boolean).join(" / ")}`) : null),
				conditionList(rule),
				el("td", { className: "cell-wrap" }, rule.fixedVersion || (rule.fixedRaw ? `${rule.fixedRaw} (원문)` : "-")),
				el("td", { className: "cell-wrap" }, evidence),
				el("td", { className: "cell-wrap" }, advisoryLink),
				marks,
				action));
		}
	}

	function reviewUrl(receiptId) {
		return contextPath() + "/vuln/advisories/review?receipt=" + encodeURIComponent(receiptId);
	}

	function renderSources(sources) {
		const body = document.querySelector("#source-table tbody");
		clear(body);
		for (const source of sources) {
			const action = el("td", {});
			if (source.openRevisionId) {
				action.append(el("a", { href: reviewUrl(source.originReceiptId) }, `진행 중인 ${source.openRevNo}판 열기`));
			} else if (canOperate && source.status === "APPROVED") {
				action.append(el("button", {
					type: "button", className: "button button--secondary button--small",
					"data-correction": source.advisoryId, "data-row-version": String(source.rowVersion),
					"data-receipt": source.originReceiptId,
				}, "수정 후보 생성"));
			}
			const decided = `${formatDateTime(source.decidedAt)} ${source.decidedBy || ""}`;
			body.append(el("tr", {},
				el("td", {}, source.reportMonth),
				el("td", { className: "cell-wrap" }, el("a", { href: reviewUrl(source.originReceiptId) }, source.title || "(제목 없음)"),
					source.linkedCount > 0 ? el("span", { className: "badge badge--neutral" }, `재수신 ${source.linkedCount}`) : null),
				el("td", { className: "cell-wrap" }, source.source || "-"),
				el("td", {}, `${source.revNo}판 ${STATUS_LABELS[source.status] || source.status}`,
					el("div", { className: "form-hint" }, ORIGIN_LABELS[source.origin] || source.origin)),
				el("td", { className: "cell-wrap" }, decided, source.reason ? el("div", { className: "form-hint" }, source.reason) : null),
				action));
		}
	}

	async function loadHistory() {
		if (!detail || historyLoadedFor === detail.id) {
			return;
		}
		const seq = ++historySeq;
		const id = detail.id;
		const box = document.getElementById("history-body");
		const historyState = document.getElementById("history-state");
		clear(box);
		historyState.hidden = false;
		clear(historyState).append(el("p", { className: "state__title" }, "불러오는 중입니다."));
		try {
			const entries = await apiFetch(`/api/v1/vulnerabilities/${encodeURIComponent(id)}/revisions`);
			if (seq !== historySeq) {
				return;
			}
			historyLoadedFor = id;
			historyState.hidden = true;
			if (entries.length === 0) {
				historyState.hidden = false;
				clear(historyState).append(el("p", { className: "state__title" }, "제품 규칙 이력이 없습니다."));
				return;
			}
			for (const entry of entries) {
				box.append(el("h3", { className: "card__subtitle" },
					`${entry.reportMonth} ${entry.title || "(제목 없음)"} · ${entry.revNo}판 ${STATUS_LABELS[entry.status] || entry.status}`),
				el("p", { className: "form-hint" }, `결정 ${formatDateTime(entry.decidedAt)} ${entry.decidedBy || ""}${entry.decisionNote ? " · " + entry.decisionNote : ""}`));
				const body = el("tbody", {});
				renderRules(body, entry.rules, { current: false });
				box.append(el("div", { className: "table-wrap table-wrap--auto" },
					el("table", { className: "table" },
						el("thead", {}, el("tr", {},
							el("th", { scope: "col" }, "표준 제품"),
							el("th", { scope: "col" }, "영향 조건"),
							el("th", { scope: "col" }, "해결 버전"),
							el("th", { scope: "col" }, "부가 조건·근거"),
							el("th", { scope: "col" }, "공지"),
							el("th", { scope: "col" }, "표시"))),
						body)));
			}
		} catch (error) {
			if (seq !== historySeq) {
				return;
			}
			clear(historyState).append(el("p", { className: "state__title" }, "규칙 이력을 불러오지 못했습니다."), el("p", {}, describeApiError(error)));
		}
	}

	// ------------------------------------------------------------ 작업

	function askRetireReason(label) {
		const input = document.getElementById("retire-reason");
		const error = document.getElementById("retire-reason-error");
		setText(document.getElementById("retire-target"), `대상: ${label}`);
		input.value = "";
		input.removeAttribute("aria-invalid");
		error.hidden = true;
		return new Promise((resolve) => {
			let result = null;
			const onClick = (event) => {
				const action = event.target.closest("[data-retire]")?.getAttribute("data-retire");
				if (action === "cancel") {
					closeDialog(retireDialog);
				} else if (action === "ok") {
					if (input.value.trim() === "") {
						input.setAttribute("aria-invalid", "true");
						setText(error, "사유를 입력해 주세요.");
						error.hidden = false;
						input.focus();
						return;
					}
					result = input.value.trim();
					closeDialog(retireDialog, "ok");
				}
			};
			retireDialog.addEventListener("click", onClick);
			openDialog(retireDialog, {
				initialFocus: input,
				onClose: () => {
					retireDialog.removeEventListener("click", onClick);
					resolve(result);
				},
			});
		});
	}

	async function retire(button) {
		const reason = await askRetireReason(button.getAttribute("data-label"));
		if (reason === null) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(`/api/v1/affected-products/${encodeURIComponent(button.getAttribute("data-retire"))}/retire`, {
				method: "POST",
				body: { reason },
			});
			toast("규칙 효력을 종료했습니다.");
			loadList();
			loadDetail(detail.id);
		} catch (error) {
			showAlert(error.code === "STATE_CONFLICT" ? "이미 효력이 끝났거나 승인판이 아닌 규칙입니다. 최신 상태를 다시 불러왔습니다." : describeApiError(error), error.traceId);
			if (error.code === "STATE_CONFLICT") {
				loadDetail(detail.id);
			}
		}
	}

	async function createCorrection(button) {
		if (!(await confirmDialog(correctionDialog))) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(`/api/v1/advisories/${encodeURIComponent(button.getAttribute("data-correction"))}/corrections`, {
				method: "POST",
				body: { expectedRowVersion: Number(button.getAttribute("data-row-version")) },
			});
			toast("정정판을 만들었습니다. 추출 검토 화면으로 이동합니다.");
			window.location.assign(reviewUrl(button.getAttribute("data-receipt")));
		} catch (error) {
			let message = describeApiError(error);
			if (error.code === "STATE_CONFLICT" || error.code === "REVISION_CONFLICT") {
				message = "이미 진행 중인 판이 있거나 승인판이 바뀌었습니다. 최신 상태를 다시 불러왔습니다.";
				loadDetail(detail.id);
			}
			showAlert(message, error.traceId);
		}
	}

	function showAlert(message, traceId) {
		clear(alertBox).append(el("p", {}, message));
		if (traceId) {
			alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
		}
		alertBox.className = "alert alert--danger";
		alertBox.hidden = false;
		announce(message);
	}

	function hideAlert() {
		alertBox.hidden = true;
		clear(alertBox);
	}

	// ------------------------------------------------------------ 탭·이벤트

	function selectTab(tab) {
		for (const item of tabs) {
			const selected = item === tab;
			item.setAttribute("aria-selected", String(selected));
			item.tabIndex = selected ? 0 : -1;
			document.getElementById(item.getAttribute("aria-controls")).hidden = !selected;
		}
		if (tab === historyTab) {
			loadHistory();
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

	form.addEventListener("submit", (event) => {
		event.preventDefault();
		state = urlState.applyFilters(state, readForm());
		loadList();
	});
	resetButton.addEventListener("click", resetFilters);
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
		const target = event.target.closest("[data-vuln]");
		if (target) {
			selectVulnerability(target.getAttribute("data-vuln"));
		}
	});
	detailClose.addEventListener("click", closeDetail);
	detailBody.addEventListener("click", (event) => {
		const retireButton = event.target.closest("button[data-retire]");
		if (retireButton) {
			withBusyButton(retireButton, () => retire(retireButton));
			return;
		}
		const correctionButton = event.target.closest("button[data-correction]");
		if (correctionButton) {
			withBusyButton(correctionButton, () => createCorrection(correctionButton));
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
	window.addEventListener("popstate", () => {
		state = urlState.read();
		fillForm();
		loadList();
		if (state.vuln && UUID_PATTERN.test(state.vuln)) {
			loadDetail(state.vuln);
		} else {
			showDetailEmpty();
		}
	});

	fillForm();
	loadList();
	if (state.vuln && UUID_PATTERN.test(state.vuln)) {
		loadDetail(state.vuln);
	}
}
