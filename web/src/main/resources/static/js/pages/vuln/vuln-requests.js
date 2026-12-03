/*
 * 관리자 요청 목록(DEV-02, D-056). 관리자 승인은 이 화면에서 한다.
 * - 검토 요청: GET /api/v1/admin/review-requests(승인 대기 판), 상세 GET /api/v1/advisory-revisions/{id}/draft,
 *   승인 POST .../approve {expectedRowVersion, confirmConflict, note}, 반려 POST .../reject {expectedRowVersion, reason}
 * - 등록 요청: GET /api/v1/admin/product-requests, 처리 POST .../{id}/resolve
 *   (CREATE 요청 정보로 표준 제품 등록, LINK 기존 제품 연결, REJECT 반려, D-057. 편집본 연결은 작업자가 편집 탭에서 한다)
 * - 탭 숫자: .../review-requests/pending-count, .../product-requests/pending-count
 * - 주소의 ?revision=<판 ID>이면 그 판을 바로 연다(추출 검토 편집 탭의 링크).
 * - 서버 값은 textContent로만 넣는다. 화면은 판정하지 않는다. 승인 조건 검사는 서버가 한다.
 */

import { apiFetch, contextPath } from "../../core/api.js";
import { closeDialog, openDialog } from "../../core/dialog.js";
import { clear, el, fitToViewport, setText } from "../../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../../core/form.js";
import { formatDateTime } from "../../core/format.js";
import { describeApiError, toast } from "../../core/notify.js";
import { FLAG_LABELS, describeCondition } from "./advisory-draft.js";
import { actionButton, askText, createPagedTable, createPicker, setupTabs } from "./admin-common.js";

const REQUEST_LABELS = { PENDING: "처리 대기", REGISTERED: "등록 완료", REJECTED: "반려" };
const SCHEME_LABELS = { NUMERIC_DOTTED: "숫자 점", VENDOR_DEFINED: "제조사 고유", UNSUPPORTED: "비교 불가" };
const OMITTED_LABELS = { ZERO_FILL: "0으로 채움", AS_WRITTEN: "쓴 그대로" };

const page = document.getElementById("vuln-requests-page");

if (page) {
	const alertBox = document.getElementById("requests-alert");
	const tabs = Array.from(page.querySelectorAll("[role='tab']"));

	function showAlert(message, traceId) {
		clear(alertBox);
		alertBox.append(el("p", {}, message));
		if (traceId) {
			alertBox.append(el("p", { className: "form-hint" }, `추적 ID: ${traceId}`));
		}
		alertBox.hidden = false;
		alertBox.scrollIntoView({ block: "nearest" });
	}

	function hideAlert() {
		alertBox.hidden = true;
		clear(alertBox);
	}

	function conflictMessage(error) {
		if (error.code === "REVISION_CONFLICT") {
			return "다른 사용자가 먼저 바꿨습니다. 목록을 다시 불러왔습니다.";
		}
		if (error.code === "STATE_CONFLICT") {
			return "이미 처리되었거나 지금 상태에서는 할 수 없습니다. 목록을 다시 불러왔습니다.";
		}
		return describeApiError(error);
	}

	async function loadCount(path, targetId) {
		try {
			const data = await apiFetch(path);
			setText(document.getElementById(targetId), data.count > 0 ? `(${data.count})` : "");
		} catch {
			setText(document.getElementById(targetId), "");
		}
	}

	const loadReviewCount = () => loadCount("/api/v1/admin/review-requests/pending-count", "review-pending");
	const loadRequestCount = () => loadCount("/api/v1/admin/product-requests/pending-count", "request-pending");

	// ------------------------------------------------------------ 검토 요청

	const reviewTable = document.getElementById("review-request-table");
	const detailEmpty = document.getElementById("rr-empty");
	const detailBody = document.getElementById("rr-body");
	fitToViewport(detailBody.closest(".review-layout__detail"));
	const approveDialog = document.getElementById("approve-dialog");
	const reviewItems = new Map();
	let selectedRevision = new URLSearchParams(window.location.search).get("revision");
	let current = null;
	let detailSeq = 0;

	const reviews = createPagedTable({
		key: "review-request",
		path: "/api/v1/admin/review-requests",
		empty: "승인을 기다리는 검토 요청이 없습니다.",
		query: () => ({}),
		render: (item) => {
			reviewItems.set(item.revisionId, item);
			const requests = item.pendingProductRequests > 0
				? el("span", { className: "badge badge--warning" }, `처리 대기 ${item.pendingProductRequests}`)
				: "-";
			return el("tr", {
				"data-revision": item.revisionId,
				tabindex: "0",
				className: item.revisionId === selectedRevision ? "is-selected" : null,
			},
			el("td", {}, `${formatDateTime(item.submittedAt)} ${item.submittedBy || ""}`),
			el("td", {}, item.reportMonth || "-"),
			el("td", { className: "cell-wrap" }, item.title || "(제목 없음)"),
			el("td", {}, `${item.revNo}판${item.correction ? " 정정" : ""}`),
			el("td", { className: "num" }, String(item.cveCount)),
			el("td", { className: "num" }, String(item.productCount)),
			el("td", {}, requests));
		},
		onLoaded: () => {
			// 주소로 받은 판이나 보던 판을 연다. 이미 보고 있으면 선택 표시만 맞춘다.
			if (selectedRevision && current?.state.revisionId !== selectedRevision) {
				openReview(selectedRevision);
			} else {
				markSelected();
			}
		},
	}, conflictMessage);

	function markSelected() {
		for (const row of reviewTable.querySelectorAll("tbody tr[data-revision]")) {
			row.classList.toggle("is-selected", row.getAttribute("data-revision") === selectedRevision);
		}
	}

	function showEmptyDetail() {
		current = null;
		detailBody.hidden = true;
		detailEmpty.hidden = false;
	}

	async function openReview(revisionId) {
		selectedRevision = revisionId;
		markSelected();
		const seq = ++detailSeq;
		try {
			const view = await apiFetch(`/api/v1/advisory-revisions/${encodeURIComponent(revisionId)}/draft`);
			if (seq !== detailSeq) {
				return;
			}
			current = view;
			renderDetail(view);
		} catch (error) {
			if (seq !== detailSeq) {
				return;
			}
			showEmptyDetail();
			showAlert(describeApiError(error), error.traceId);
		}
	}

	function renderDetail(view) {
		const state = view.state;
		const listItem = reviewItems.get(state.revisionId);
		detailEmpty.hidden = true;
		detailBody.hidden = false;
		setText(document.getElementById("rr-title"), listItem?.title || `${state.revNo}판`);

		const info = document.getElementById("rr-info");
		clear(info);
		const rows = [
			["판", `${state.revNo}판${state.basedOnRevisionId ? " (정정판)" : ""}`],
			["기준월", listItem?.reportMonth || "-"],
			["출처", state.sourceInput || state.originSource || "-"],
			["검토 요청", `${formatDateTime(state.submittedAt)} ${state.submittedBy || ""}`],
		];
		if (view.draftUpdatedAt) {
			rows.push(["편집본 저장", `${formatDateTime(view.draftUpdatedAt)} ${view.draftUpdatedBy || ""}`]);
		}
		if (state.reviewNote) {
			rows.push(["검토 메모", state.reviewNote]);
		}
		for (const [label, value] of rows) {
			info.append(el("dt", {}, label), el("dd", { className: "cell-wrap" }, value));
		}

		const notices = document.getElementById("rr-notices");
		clear(notices);
		if (state.status !== "REVIEW_REQUIRED" || state.linkedAdvisoryId) {
			notices.append(el("p", { className: "alert alert--info" }, "이미 처리된 판입니다. 목록을 다시 불러오세요."));
		}
		if (state.candidateChanged) {
			notices.append(el("p", { className: "alert alert--warning" }, "검토 요청 뒤 다시 추출로 자동 후보가 바뀌었습니다. 편집본과 원문을 확인한 뒤 승인하거나 반려하세요."));
		}
		if (state.receiptIncomplete) {
			notices.append(el("p", { className: "alert alert--warning" }, "제목·내용 중 하나가 없는 행이라 승인할 수 없습니다."));
		}
		const unlinked = (view.content?.products || []).filter((p) => !p.productId).length;
		if (unlinked > 0) {
			notices.append(el("p", { className: "alert alert--warning" },
				`표준 제품이 연결되지 않은 제품 행이 ${unlinked}건 있어 그대로는 승인할 수 없습니다. 반려하면 작업자가 표준 제품을 연결(없으면 등록 요청)해 다시 검토 요청합니다.`));
		}
		if (listItem && listItem.pendingProductRequests > 0) {
			notices.append(el("p", { className: "alert alert--info" }, `이 판에서 낸 처리 대기 등록 요청이 ${listItem.pendingProductRequests}건 있습니다(등록 요청 탭).`));
		}

		const open = document.getElementById("rr-open");
		open.href = `${contextPath()}/vuln/advisories/review?receipt=${encodeURIComponent(state.originReceiptId)}`;

		const cveBox = document.getElementById("rr-cves");
		clear(cveBox);
		const cves = (view.content?.cves || []).filter((c) => !c.excluded && c.cveId);
		if (cves.length === 0) {
			cveBox.append("CVE 없음(내부 ID로 등록)");
		}
		for (const cve of cves) {
			cveBox.append(el("span", { className: "badge badge--info mono" }, cve.cveId), " ");
		}
		const excluded = (view.content?.cves || []).filter((c) => c.excluded);
		if (excluded.length > 0) {
			cveBox.append(el("span", { className: "form-hint" }, ` 제외 ${excluded.length}건: ${excluded.map((c) => `${c.cveId}${c.reason ? `(${c.reason})` : ""}`).join(", ")}`));
		}

		renderProducts(view);
		renderConflicts(view.conflicts || []);
		renderActions(view);
	}

	function productLabel(view, productId) {
		if (!productId) {
			return null;
		}
		return (view.products || []).find((p) => p.id === productId)?.label || null;
	}

	function renderProducts(view) {
		const body = document.querySelector("#rr-products tbody");
		clear(body);
		const products = view.content?.products || [];
		document.getElementById("rr-products-empty").hidden = products.length > 0;
		products.forEach((p, index) => {
			const label = productLabel(view, p.productId);
			const conditions = el("td", { className: "cell-wrap" });
			if (p.configCheckRequired) {
				conditions.append(el("div", {}, "설정 확인 필요"));
			}
			for (const c of p.conditions || []) {
				const flags = (c.flags || []).map((f) => FLAG_LABELS[f] || f);
				conditions.append(el("div", {}, describeCondition(c), flags.length > 0 ? el("span", { className: "form-hint" }, ` (${flags.join(", ")})`) : null));
			}
			if (!conditions.hasChildNodes()) {
				conditions.append("-");
			}
			const extra = [p.qualifiers, p.evidenceLine ? `근거 ${p.evidenceLine}줄` : null, p.evidenceText].filter(Boolean).join(" · ");
			body.append(el("tr", {},
				el("td", { className: "num" }, String(index + 1)),
				el("td", { className: label ? "cell-wrap" : "cell-wrap form-error" }, label || "표준 제품 미연결"),
				el("td", { className: "cell-wrap" }, [p.vendorRaw, p.productRaw].filter(Boolean).join(" / ") || "-"),
				el("td", { className: "cell-wrap mono" }, (p.cveIds || []).join(", ") || "전체"),
				conditions,
				el("td", { className: "cell-wrap" }, p.fixedVersion || p.fixedRaw || "-"),
				el("td", { className: "cell-wrap" }, extra || "-")));
		});
	}

	function renderConflicts(items) {
		const box = document.getElementById("rr-conflicts");
		clear(box);
		if (items.length === 0) {
			return;
		}
		box.append(el("h3", { className: "card__subtitle" }, `상충 ${items.length}건`),
			el("p", { className: "alert alert--warning" },
				"같은 CVE·표준 제품에 다른 공지의 승인 규칙이 있고 조건이 다릅니다. 승인하려면 상충을 확인하고 사유를 적어야 하며, 두 규칙 모두 유지되어 점검에서는 확인 필요로 처리됩니다."));
		const rows = items.map((c) => el("tr", {},
			el("td", { className: "mono" }, c.cveId),
			el("td", { className: "cell-wrap" }, c.productLabel),
			el("td", { className: "cell-wrap" }, `${c.otherReportMonth} ${c.otherTitle || ""} (${c.otherRevNo}판)`),
			el("td", { className: "cell-wrap mono" }, c.otherSignature || "(조건 없음)"),
			el("td", { className: "cell-wrap mono" }, c.draftSignature || "(조건 없음)")));
		box.append(el("div", { className: "table-wrap table-wrap--auto" },
			el("table", { className: "table" },
				el("thead", {}, el("tr", {},
					el("th", { scope: "col" }, "CVE"),
					el("th", { scope: "col" }, "표준 제품"),
					el("th", { scope: "col" }, "다른 공지"),
					el("th", { scope: "col" }, "다른 공지 조건"),
					el("th", { scope: "col" }, "이 편집본 조건"))),
				el("tbody", {}, ...rows))));
	}

	function renderActions(view) {
		const box = document.getElementById("rr-actions");
		clear(box);
		if (view.state.status !== "REVIEW_REQUIRED" || view.state.linkedAdvisoryId) {
			return;
		}
		const reject = el("button", { type: "button", className: "button button--danger" }, "반려");
		const approve = el("button", { type: "button", className: "button button--primary" }, "승인");
		reject.addEventListener("click", () => withBusyButton(reject, rejectReview));
		approve.addEventListener("click", () => withBusyButton(approve, approveReview));
		box.append(reject, approve);
	}

	function afterDecision() {
		reviews.load();
		loadReviewCount();
		loadRequestCount();
	}

	function handleDecisionError(error, title) {
		if (error.code === "REVISION_CONFLICT" || error.code === "STATE_CONFLICT") {
			showAlert(conflictMessage(error), error.traceId);
			selectedRevision = null;
			showEmptyDetail();
			afterDecision();
			return;
		}
		if (error.fieldErrors && error.fieldErrors.length > 0) {
			clear(alertBox);
			alertBox.append(el("p", {}, title), el("ul", {}, ...error.fieldErrors.map((f) => el("li", {}, `${f.field ? `${f.field}: ` : ""}${f.message}`))));
			if (error.traceId) {
				alertBox.append(el("p", { className: "form-hint" }, `추적 ID: ${error.traceId}`));
			}
			alertBox.hidden = false;
			alertBox.scrollIntoView({ block: "nearest" });
			return;
		}
		showAlert(describeApiError(error), error.traceId);
	}

	async function rejectReview() {
		const view = current;
		if (!view) {
			return;
		}
		const reason = await askText({
			title: "반려",
			description: "초안으로 되돌립니다. 작업자가 볼 반려 사유를 적어 주세요.",
			label: "반려 사유",
			okLabel: "반려",
			danger: true,
		});
		if (reason === null) {
			return;
		}
		hideAlert();
		try {
			await apiFetch(`/api/v1/advisory-revisions/${encodeURIComponent(view.state.revisionId)}/reject`, {
				method: "POST",
				body: { expectedRowVersion: view.state.rowVersion, reason },
			});
			toast("반려했습니다. 작업자가 편집 탭에서 고쳐 다시 검토 요청합니다.");
			selectedRevision = null;
			showEmptyDetail();
			afterDecision();
		} catch (error) {
			handleDecisionError(error, "반려할 수 없습니다.");
		}
	}

	async function approveReview() {
		const view = current;
		if (!view) {
			return;
		}
		const conflicts = view.conflicts || [];
		const result = await askApproval(view, conflicts.length);
		if (result === null) {
			return;
		}
		hideAlert();
		try {
			const data = await apiFetch(`/api/v1/advisory-revisions/${encodeURIComponent(view.state.revisionId)}/approve`, {
				method: "POST",
				body: { expectedRowVersion: view.state.rowVersion, confirmConflict: result.confirm, note: result.note },
			});
			toast(`승인했습니다(취약점 ${data.vulnerabilityCount}, 제품 행 ${data.productCount}, 조건 ${data.ruleCount}`
				+ (data.internalIdentifier ? `, 내부 ID ${data.internalIdentifier}` : "") + ").");
			selectedRevision = null;
			showEmptyDetail();
			afterDecision();
		} catch (error) {
			handleDecisionError(error, "승인 조건을 채우지 못했습니다. 반려해 작업자가 고치게 하거나, 등록 요청을 먼저 처리하세요.");
		}
	}

	function askApproval(view, conflictCount) {
		const conflictBox = document.getElementById("approve-conflict");
		const confirm = document.getElementById("approve-confirm");
		const note = document.getElementById("approve-note");
		const noteError = document.getElementById("approve-note-error");
		const listItem = reviewItems.get(view.state.revisionId);
		setText(document.getElementById("approve-target"), `${listItem?.reportMonth || ""} ${listItem?.title || ""} (${view.state.revNo}판)`.trim());
		conflictBox.hidden = conflictCount === 0;
		document.getElementById("approve-note-required").hidden = conflictCount === 0;
		setText(document.getElementById("approve-conflict-text"), `같은 CVE·표준 제품에 조건이 다른 승인 규칙이 ${conflictCount}건 있습니다.`);
		confirm.checked = false;
		note.value = "";
		note.removeAttribute("aria-invalid");
		noteError.hidden = true;
		return new Promise((resolve) => {
			let result = null;
			const onClick = (event) => {
				const action = event.target.closest("[data-approve]")?.getAttribute("data-approve");
				if (action === "cancel") {
					closeDialog(approveDialog);
				} else if (action === "ok") {
					if (conflictCount > 0 && (!confirm.checked || note.value.trim() === "")) {
						note.setAttribute("aria-invalid", "true");
						setText(noteError, "상충을 확인하고 사유를 입력해 주세요.");
						noteError.hidden = false;
						(confirm.checked ? note : confirm).focus();
						return;
					}
					result = { confirm: conflictCount > 0 && confirm.checked, note: note.value.trim() };
					closeDialog(approveDialog, "ok");
				}
			};
			approveDialog.addEventListener("click", onClick);
			openDialog(approveDialog, {
				onClose: () => {
					approveDialog.removeEventListener("click", onClick);
					resolve(result);
				},
			});
		});
	}

	function selectRow(row) {
		if (row) {
			hideAlert();
			openReview(row.getAttribute("data-revision"));
		}
	}

	reviewTable.addEventListener("click", (event) => selectRow(event.target.closest("tr[data-revision]")));
	reviewTable.addEventListener("keydown", (event) => {
		if (event.key === "Enter" || event.key === " ") {
			const row = event.target.closest("tr[data-revision]");
			if (row) {
				event.preventDefault();
				selectRow(row);
			}
		}
	});

	// ------------------------------------------------------------ 등록 요청

	const requestFilter = document.getElementById("request-filter");
	const resolveDialog = document.getElementById("resolve-dialog");
	const resolveForm = document.getElementById("resolve-form");
	const resolveField = (name) => resolveForm.elements.namedItem(name);
	const resolvePicker = createPicker({
		input: document.getElementById("resolve-product-search"),
		button: document.getElementById("resolve-product-find"),
		results: document.getElementById("resolve-product-results"),
		current: document.getElementById("resolve-product-current"),
		hidden: document.getElementById("resolve-productId"),
	});
	const requestItems = new Map();
	let categories = null;

	function proposalCell(item) {
		const p = item.proposal;
		if (!p) {
			return el("td", { className: "form-hint" }, "(정보 없음: 승인할 때 입력)");
		}
		const scheme = SCHEME_LABELS[p.versionScheme] || p.versionScheme;
		const detail = [item.proposalCategoryLabel || p.categoryCode, p.omittedComponent ? `${scheme}, ${OMITTED_LABELS[p.omittedComponent] || p.omittedComponent}` : scheme]
			.filter(Boolean).join(" · ");
		return el("td", { className: "cell-wrap" }, `${p.vendorName} ${p.productName}`, el("div", { className: "form-hint" }, detail));
	}

	const requests = createPagedTable({
		key: "request",
		path: "/api/v1/admin/product-requests",
		empty: "등록 요청이 없습니다.",
		query: () => ({ status: requestFilter.elements.namedItem("status").value }),
		render: (item) => {
			requestItems.set(item.id, item);
			const actions = el("td", {});
			if (item.status === "PENDING") {
				actions.append(actionButton("승인", { "data-request-approve": item.id }, "primary"), " ",
					actionButton("반려", { "data-request-reject": item.id }, "danger"));
			}
			const resolved = item.status === "PENDING"
				? null
				: el("div", { className: "form-hint" }, `${formatDateTime(item.resolvedAt)} ${item.resolvedBy || ""}`
					+ (item.productLabel ? ` · ${item.productLabel}` : "") + (item.resolveNote ? ` · ${item.resolveNote}` : ""));
			return el("tr", {},
				el("td", {}, `${formatDateTime(item.requestedAt)} ${item.requestedBy || ""}`),
				el("td", { className: "cell-wrap" }, [item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")),
				proposalCell(item),
				el("td", {}, item.reportMonth ? `${item.reportMonth} · ${item.rowNumber}행` : "-"),
				el("td", { className: "cell-wrap" }, item.note || "-"),
				el("td", {}, REQUEST_LABELS[item.status] || item.status, resolved),
				actions);
		},
	}, conflictMessage);

	function afterRequest() {
		requests.load();
		loadRequestCount();
		// 검토 요청 목록의 처리 대기 등록 요청 수도 바뀐다.
		reviews.load();
	}

	async function fillCategories(selected) {
		const select = resolveField("categoryCode");
		clear(select).append(el("option", { value: "" }, "선택"));
		if (!categories) {
			try {
				categories = await apiFetch("/api/v1/product-categories");
			} catch (error) {
				showFieldErrors(resolveForm, [{ field: null, message: "제품 분류를 불러오지 못했습니다. " + describeApiError(error) }]);
				return;
			}
		}
		for (const category of categories) {
			if (category.active || category.code === selected) {
				select.append(el("option", { value: category.code, selected: category.code === selected }, category.label));
			}
		}
	}

	function syncResolveMode() {
		const create = resolveField("mode").value === "CREATE";
		document.getElementById("resolve-create").hidden = !create;
		document.getElementById("resolve-link").hidden = create;
		const numeric = resolveField("versionScheme").value === "NUMERIC_DOTTED";
		resolveField("omittedComponent").disabled = !numeric;
		resolveField("omittedComponent").closest(".form-field").hidden = !numeric;
	}

	/** 등록 요청 승인: 요청 정보(관리자가 고칠 수 있음)로 표준 제품을 등록하거나, 이미 있는 표준 제품에 연결한다. */
	async function approveRequest(item) {
		clearFieldErrors(resolveForm);
		const p = item.proposal || { vendorName: item.vendorRaw || "", productName: item.productRaw || "", categoryCode: "", versionScheme: "NUMERIC_DOTTED", omittedComponent: "ZERO_FILL", cpe: "", purl: "" };
		await fillCategories(p.categoryCode);
		setText(document.getElementById("resolve-target"),
			`원문: ${[item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")}${item.reportMonth ? ` (${item.reportMonth} · ${item.rowNumber}행)` : ""}`);
		const memo = document.getElementById("resolve-memo");
		setText(memo, item.note ? `요청 메모: ${item.note}` : "");
		memo.hidden = !item.note;
		resolveField("vendorName").value = p.vendorName || "";
		resolveField("productName").value = p.productName || "";
		resolveField("versionScheme").value = p.versionScheme || "NUMERIC_DOTTED";
		resolveField("omittedComponent").value = p.omittedComponent || "ZERO_FILL";
		resolveField("cpe").value = p.cpe || "";
		resolveField("purl").value = p.purl || "";
		resolveField("note").value = "";
		resolveField("addAlias").checked = true;
		document.getElementById("resolve-mode-create").checked = true;
		resolvePicker.reset("연결할 표준 제품을 고르세요.");
		document.getElementById("resolve-product-search").value = p.productName || item.productRaw || "";
		syncResolveMode();
		const onChange = () => syncResolveMode();
		const onClick = async (event) => {
			const button = event.target.closest("[data-resolve]");
			const action = button?.getAttribute("data-resolve");
			if (action === "cancel") {
				closeDialog(resolveDialog);
			} else if (action === "ok") {
				await withBusyButton(button, async () => {
					const mode = resolveField("mode").value;
					const scheme = resolveField("versionScheme").value;
					const body = {
						action: mode,
						note: resolveField("note").value,
						addAlias: resolveField("addAlias").checked,
						expectedRowVersion: item.rowVersion,
					};
					if (mode === "CREATE") {
						Object.assign(body, {
							vendorName: resolveField("vendorName").value,
							productName: resolveField("productName").value,
							categoryCode: resolveField("categoryCode").value || null,
							versionScheme: scheme,
							omittedComponent: scheme === "NUMERIC_DOTTED" ? resolveField("omittedComponent").value : null,
							cpe: resolveField("cpe").value || null,
							purl: resolveField("purl").value || null,
						});
					} else {
						body.productId = resolveField("productId").value || null;
					}
					try {
						const result = await apiFetch(`/api/v1/admin/product-requests/${encodeURIComponent(item.id)}/resolve`, {
							method: "POST",
							body,
						});
						closeDialog(resolveDialog, "ok");
						const label = result.productLabel || "표준 제품";
						toast(mode === "CREATE" ? `${label}을(를) 등록했습니다.` : `등록 요청을 ${label}에 연결했습니다.`);
						afterRequest();
					} catch (error) {
						if (error.code === "DUPLICATE_RESOURCE" && mode === "CREATE") {
							showFieldErrors(resolveForm, [...(error.fieldErrors || []),
								{ field: null, message: "같은 이름의 표준 제품이 이미 있으면 [이미 있는 표준 제품에 연결]을 고르세요." }]);
						} else if (error.fieldErrors?.length > 0) {
							showFieldErrors(resolveForm, error.fieldErrors);
						} else {
							showFieldErrors(resolveForm, [{ field: null, message: conflictMessage(error) }]);
						}
					}
				});
			}
		};
		resolveDialog.addEventListener("click", onClick);
		resolveDialog.addEventListener("change", onChange);
		openDialog(resolveDialog, {
			onClose: () => {
				resolveDialog.removeEventListener("click", onClick);
				resolveDialog.removeEventListener("change", onChange);
			},
		});
	}

	async function rejectRequest(item) {
		const note = await askText({
			title: "등록 요청 반려",
			description: `요청: ${[item.vendorRaw, item.productRaw].filter(Boolean).join(" / ")}`,
			label: "반려 사유",
			okLabel: "반려",
			danger: true,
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
		afterRequest();
	}

	requestFilter.addEventListener("submit", (event) => {
		event.preventDefault();
		requests.load(true);
	});
	document.getElementById("request-table").addEventListener("click", (event) => {
		const approve = event.target.closest("[data-request-approve]");
		if (approve) {
			withBusyButton(approve, () => approveRequest(requestItems.get(approve.getAttribute("data-request-approve"))));
			return;
		}
		const reject = event.target.closest("[data-request-reject]");
		if (reject) {
			withBusyButton(reject, () => rejectRequest(requestItems.get(reject.getAttribute("data-request-reject"))));
		}
	});

	// ------------------------------------------------------------ 탭

	const { selectTab } = setupTabs(tabs, {
		"rtab-review": () => reviews.load(true),
		"rtab-product": () => requests.load(true),
	});
	selectTab(tabs[0]);
	loadReviewCount();
	loadRequestCount();
}
