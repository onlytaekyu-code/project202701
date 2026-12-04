/*
 * UI-03 자산 등록·상세.
 * - 등록(create): POST /api/v1/assets. 활성 여부를 함께 정한다(비활성은 사유 필수).
 *   요청 키는 입력 내용이 같은 동안 재사용한다(응답을 못 받고 다시 보내도 1건만 생성, D-027).
 * - 상세(detail): GET으로 읽고 PATCH(expectedRevision)로 저장한다. 409는 원인별로 안내하고 입력값은 유지한다.
 * - 조회자는 읽기 전용이다. 버튼 표시와 관계없이 서버가 권한을 검사한다.
 * - 취소·목록 이동 때 저장하지 않은 변경이 있으면 확인한다. 목록으로 돌아가면 이전 검색 조건(back)을 복원한다.
 * - 노출 근거(F14)는 추가만 한다. 기록 후 요약과 이력만 다시 그리고 편집 중인 기본 정보는 건드리지 않는다.
 * - 서버·사용자 값은 textContent로만 넣는다.
 */

import { apiFetch, contextPath, newRequestKey } from "../core/api.js";
import { readCodeLabels } from "../core/code-labels.js";
import { closeDialog, confirmDialog, openDialog } from "../core/dialog.js";
import { clear, el, setText } from "../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../core/form.js";
import { formatDate, formatDateTime, todayDate } from "../core/format.js";
import { announce, describeApiError, toast } from "../core/notify.js";

const PROTOCOL_FOR_OS = { LINUX: "SSH", UNIX: "SSH", WINDOWS: "WINRM_HTTPS" };
const DEFAULT_PORT = { SSH: "22", WINRM_HTTPS: "5986" };
const FIELD_NAMES = ["name", "address", "osFamily", "env", "protocol", "port", "networkZone", "ownerName", "criticality", "description"];
const STATUS_BADGE = {
	NEVER: "badge--neutral",
	SUCCESS: "badge--success",
	PARTIAL_SUCCESS: "badge--warning",
	FAILED: "badge--danger",
	TIMEOUT: "badge--danger",
	ABANDONED: "badge--danger",
	CANCELLED: "badge--neutral",
};

const root = document.getElementById("asset-form-page");
if (root) {
	init();
}

function init() {
	const mode = root.getAttribute("data-mode");
	const assetId = root.getAttribute("data-asset-id");
	const canOperate = root.getAttribute("data-can-operate") === "true";
	const labels = readCodeLabels();
	const form = document.getElementById("asset-form");
	const alertBox = document.getElementById("asset-alert");
	const loadState = document.getElementById("asset-load-state");
	const backLink = document.getElementById("asset-back-link");
	const saveButton = document.getElementById("asset-save");
	const cancelButton = document.getElementById("asset-cancel");
	const leaveDialog = document.getElementById("asset-leave-dialog");
	const osSelect = form.elements.namedItem("osFamily");
	const protocolSelect = form.elements.namedItem("protocol");
	const portInput = form.elements.namedItem("port");
	const zoneInput = form.elements.namedItem("networkZone");
	const activeCheckbox = form.elements.namedItem("active");
	const reasonField = document.getElementById("asset-reason-field");

	const listUrl = contextPath() + "/assets" + safeBackQuery();
	backLink.setAttribute("href", listUrl);

	let current = null;
	let snapshot = "";
	let leaving = false;
	let createKey = newRequestKey();
	let createKeyContent = "";

	// ---------------------------------------------------------------- 공통

	/** 목록 복귀용 검색 조건. 같은 화면 경로 뒤에 붙는 쿼리 문자열만 받는다(다른 주소로 이동 방지). */
	function safeBackQuery() {
		const back = new URLSearchParams(window.location.search).get("back");
		if (!back || !back.startsWith("?") || back.length > 2000 || /[\s#\\]/.test(back)) {
			return "";
		}
		return back;
	}

	function backParam() {
		const back = safeBackQuery();
		return back ? "back=" + encodeURIComponent(back) : "";
	}

	function serializeForm() {
		const values = {};
		for (const name of FIELD_NAMES) {
			values[name] = form.elements.namedItem(name).value;
		}
		if (activeCheckbox) {
			values.active = activeCheckbox.checked;
			values.deactivationReason = form.elements.namedItem("deactivationReason").value;
		}
		return JSON.stringify(values);
	}

	function isDirty() {
		return canOperate && !form.hidden && serializeForm() !== snapshot;
	}

	function markClean() {
		snapshot = serializeForm();
	}

	function showAlert(kind, message, traceId, action) {
		clear(alertBox);
		alertBox.className = "alert alert--" + kind;
		alertBox.append(el("p", {}, message));
		if (traceId) {
			alertBox.append(el("span", { className: "alert__trace" }, "trace ID: " + traceId));
		}
		if (action) {
			alertBox.append(el("div", { className: "form-actions" }, action));
		}
		alertBox.hidden = false;
		alertBox.scrollIntoView({ block: "nearest" });
	}

	function hideAlert() {
		alertBox.hidden = true;
		clear(alertBox);
	}

	function emptyToNull(value) {
		const text = String(value ?? "").trim();
		return text === "" ? null : text;
	}

	function navigate(url) {
		leaving = true;
		window.location.assign(url);
	}

	async function leaveToList() {
		if (isDirty() && !(await confirmDialog(leaveDialog))) {
			return;
		}
		navigate(listUrl);
	}

	window.addEventListener("beforeunload", (event) => {
		if (!leaving && isDirty()) {
			event.preventDefault();
		}
	});

	backLink.addEventListener("click", (event) => {
		event.preventDefault();
		leaveToList();
	});
	cancelButton.addEventListener("click", leaveToList);

	// ---------------------------------------------------------------- 입력 보조

	// 수집 방식이 바뀔 때 포트가 이전 방식의 기본값(22, 5986)이면 새 방식의 기본값으로 함께 바꾼다.
	// 사용자가 직접 넣은 다른 포트는 그대로 둔다.
	let previousProtocol = protocolSelect.value;

	function onProtocolChanged() {
		const oldDefault = DEFAULT_PORT[previousProtocol];
		const newDefault = DEFAULT_PORT[protocolSelect.value];
		const port = String(portInput.value).trim();
		if (oldDefault && newDefault && port === oldDefault && oldDefault !== newDefault) {
			portInput.value = newDefault;
			announce("수집 방식에 맞춰 포트를 " + newDefault + "(으)로 바꿨습니다.");
		}
		previousProtocol = protocolSelect.value;
		updatePortPlaceholder();
	}

	osSelect.addEventListener("change", () => {
		const expected = PROTOCOL_FOR_OS[osSelect.value];
		if (expected && protocolSelect.value !== expected) {
			protocolSelect.value = expected;
			announce("OS군에 맞춰 수집 방식을 " + labels.label("protocol", expected) + "(으)로 바꿨습니다.");
			onProtocolChanged();
		}
	});
	protocolSelect.addEventListener("change", onProtocolChanged);
	zoneInput.addEventListener("blur", () => {
		zoneInput.value = zoneInput.value.trim().toUpperCase();
	});

	function updatePortPlaceholder() {
		const fallback = DEFAULT_PORT[protocolSelect.value];
		if (fallback) {
			portInput.setAttribute("placeholder", fallback);
		} else {
			portInput.removeAttribute("placeholder");
		}
	}

	if (activeCheckbox) {
		activeCheckbox.addEventListener("change", updateReasonVisibility);
	}

	function updateReasonVisibility() {
		if (reasonField) {
			reasonField.hidden = activeCheckbox.checked;
		}
	}

	// ---------------------------------------------------------------- 입력값 수집·검사

	function collectFields() {
		const portText = String(portInput.value).trim();
		return {
			name: emptyToNull(form.elements.namedItem("name").value),
			address: emptyToNull(form.elements.namedItem("address").value),
			osFamily: emptyToNull(osSelect.value),
			env: emptyToNull(form.elements.namedItem("env").value),
			protocol: emptyToNull(protocolSelect.value),
			port: portText === "" ? null : Number(portText),
			networkZone: emptyToNull(zoneInput.value),
			ownerName: emptyToNull(form.elements.namedItem("ownerName").value),
			criticality: emptyToNull(form.elements.namedItem("criticality").value),
			description: emptyToNull(form.elements.namedItem("description").value),
		};
	}

	/** 화면 검사(편의 기능). 서버가 같은 규칙과 형식을 다시 검사한다. */
	function clientErrors(fields) {
		const errors = [];
		for (const name of ["name", "address", "osFamily", "env", "protocol"]) {
			if (!fields[name]) {
				errors.push({ field: name, message: "필수 값입니다." });
			}
		}
		if (fields.port !== null && (!Number.isInteger(fields.port) || fields.port < 1 || fields.port > 65535)) {
			errors.push({ field: "port", message: "포트는 1~65535 사이의 정수로 입력하세요." });
		}
		if (fields.osFamily && fields.protocol && PROTOCOL_FOR_OS[fields.osFamily] !== fields.protocol) {
			errors.push({ field: "protocol", message: "OS군과 맞지 않는 수집 방식입니다." });
		}
		if (activeCheckbox && !activeCheckbox.checked && !emptyToNull(form.elements.namedItem("deactivationReason").value)) {
			errors.push({ field: "deactivationReason", message: "비활성 사유를 입력하세요." });
		}
		return errors;
	}

	function handleSaveError(error) {
		if (error.status === 400 && error.fieldErrors.length > 0) {
			showFieldErrors(form, error.fieldErrors);
			return;
		}
		const reload = el("button", { type: "button", className: "button button--secondary" }, "최신 내용 다시 불러오기");
		reload.addEventListener("click", async () => {
			if (isDirty() && !(await confirmDialog(leaveDialog))) {
				return;
			}
			hideAlert();
			loadDetail();
		});
		switch (error.code) {
			case "REVISION_CONFLICT":
				showAlert("warning", "다른 사용자가 먼저 이 자산을 변경했습니다. 입력한 내용은 화면에 남아 있습니다. 최신 내용을 다시 불러온 뒤 다시 수정해 주세요.",
					error.traceId, mode === "detail" ? reload : null);
				break;
			case "DUPLICATE_RESOURCE":
				showAlert("warning", "같은 환경·구역·주소·포트의 활성 자산이 이미 있습니다. 기존 자산을 확인하거나 구역·포트를 확인해 주세요.", error.traceId);
				break;
			case "STATE_CONFLICT":
				showAlert("warning", "진행 중인 수집 작업이 있거나 상태가 바뀌어 처리할 수 없습니다. 최신 상태를 확인해 주세요.",
					error.traceId, mode === "detail" ? reload : null);
				break;
			default:
				showAlert("danger", describeApiError(error), error.traceId);
		}
	}

	// ---------------------------------------------------------------- 저장

	form.addEventListener("submit", (event) => {
		event.preventDefault();
		if (!canOperate || !saveButton) {
			return;
		}
		hideAlert();
		clearFieldErrors(form);
		const fields = collectFields();
		const errors = clientErrors(fields);
		if (errors.length > 0) {
			showFieldErrors(form, errors);
			return;
		}
		withBusyButton(saveButton, () => (mode === "create" ? create(fields) : update(fields)));
	});

	function activeFields() {
		return {
			active: activeCheckbox.checked,
			deactivationReason: activeCheckbox.checked ? null : emptyToNull(form.elements.namedItem("deactivationReason").value),
		};
	}

	async function create(fields) {
		const body = { ...fields, ...activeFields() };
		// 입력 내용이 같은 동안 같은 요청 키를 쓴다. 내용이 바뀌면 새 요청으로 본다.
		const content = JSON.stringify(body);
		if (content !== createKeyContent) {
			createKey = newRequestKey();
			createKeyContent = content;
		}
		try {
			const asset = await apiFetch("/api/v1/assets", { method: "POST", body: { requestKey: createKey, ...body } });
			const query = ["saved=created", backParam()].filter(Boolean).join("&");
			navigate(contextPath() + "/assets/" + encodeURIComponent(asset.id) + "?" + query);
		} catch (error) {
			handleSaveError(error);
		}
	}

	async function update(fields) {
		const body = {
			requestKey: newRequestKey(),
			expectedRevision: current.revision,
			...fields,
			...activeFields(),
		};
		try {
			const asset = await apiFetch(`/api/v1/assets/${encodeURIComponent(assetId)}`, { method: "PATCH", body });
			applyDetail(asset, { fillForm: true });
			toast("저장했습니다.");
			announce("자산을 저장했습니다.");
		} catch (error) {
			handleSaveError(error);
		}
	}

	// ---------------------------------------------------------------- 상세 조회·표시

	async function loadDetail() {
		loadState.hidden = false;
		clear(loadState).append(el("p", { className: "state__title" }, "불러오는 중입니다."), el("span", { className: "skeleton" }));
		try {
			const asset = await apiFetch(`/api/v1/assets/${encodeURIComponent(assetId)}`);
			loadState.hidden = true;
			clear(loadState);
			applyDetail(asset, { fillForm: true });
		} catch (error) {
			clear(loadState);
			const title = error.status === 404 ? "자산을 찾을 수 없습니다." : "자산 정보를 불러오지 못했습니다.";
			loadState.append(el("p", { className: "state__title" }, title), el("p", {}, describeApiError(error)));
			if (error.traceId) {
				loadState.append(el("p", { className: "alert__trace" }, "trace ID: " + error.traceId));
			}
			if (error.status !== 404 && error.status !== 403) {
				const retry = el("button", { type: "button", className: "button button--secondary" }, "다시 시도");
				retry.addEventListener("click", loadDetail);
				loadState.append(el("div", { className: "form-actions state__actions" }, retry));
			}
			announce(title);
		}
	}

	function applyDetail(asset, { fillForm }) {
		current = asset;
		if (fillForm) {
			clearFieldErrors(form);
			form.elements.namedItem("name").value = asset.name;
			form.elements.namedItem("address").value = asset.address;
			osSelect.value = asset.osFamily;
			form.elements.namedItem("env").value = asset.env;
			protocolSelect.value = asset.protocol || "";
			previousProtocol = protocolSelect.value;
			portInput.value = asset.port ?? "";
			zoneInput.value = asset.networkZone || "";
			form.elements.namedItem("ownerName").value = asset.ownerName || "";
			form.elements.namedItem("criticality").value = asset.criticality || "";
			form.elements.namedItem("description").value = asset.description || "";
			activeCheckbox.checked = asset.active;
			form.elements.namedItem("deactivationReason").value = asset.deactivatedReason || "";
			updateReasonVisibility();
			updatePortPlaceholder();
			if (!canOperate) {
				for (const control of form.querySelectorAll("input, select, textarea")) {
					control.disabled = true;
				}
			}
			form.hidden = false;
			markClean();
		}
		renderSummary(asset);
		renderExposures(asset);
	}

	function renderSummary(asset) {
		document.getElementById("asset-summary-card").hidden = false;
		const activeCell = clear(document.getElementById("summary-active"));
		activeCell.append(el("span", { className: "badge " + (asset.active ? "badge--success" : "badge--neutral") }, asset.active ? "활성" : "비활성"));
		if (!asset.active) {
			activeCell.append(" ", el("span", {}, `(${formatDateTime(asset.deactivatedAt)} 비활성화, 사유: ${asset.deactivatedReason || ""})`));
		}
		const collectionCell = clear(document.getElementById("summary-collection"));
		collectionCell.append(el("span", { className: "badge " + (STATUS_BADGE[asset.collectionStatus] || "badge--neutral") },
			labels.label("collectionStatus", asset.collectionStatus)));
		setText(document.getElementById("summary-last-success"), asset.lastSuccessAt ? formatDateTime(asset.lastSuccessAt) : "성공 이력 없음");
		setText(document.getElementById("summary-last-attempt"), asset.lastAttemptAt ? formatDateTime(asset.lastAttemptAt) : "시도 이력 없음");
		setText(document.getElementById("summary-active-jobs"), asset.activeJobCount > 0 ? `${asset.activeJobCount}건` : "없음");
		setText(document.getElementById("summary-created"), `${formatDateTime(asset.createdAt)} ${asset.createdBy || ""}`.trim());
		setText(document.getElementById("summary-updated"), `${formatDateTime(asset.updatedAt)} ${asset.updatedBy || ""}`.trim());
		setText(document.getElementById("summary-revision"), String(asset.revision));
		const deactivateButton = document.getElementById("asset-deactivate");
		if (deactivateButton) {
			deactivateButton.hidden = !asset.active;
		}
	}

	/** 현재 상태는 서버가 유형별 최신 1건으로 계산한 값(currentExposures)을 쓴다. 이력 표는 최근 건만 보인다. */
	function renderExposures(asset) {
		const exposures = asset.exposures || [];
		const currentByType = asset.currentExposures || [];
		const card = document.getElementById("asset-exposure-card");
		card.hidden = false;
		for (const type of ["INTERNAL_ACCESS", "INTERNET_EXPOSURE"]) {
			const latest = currentByType.find((item) => item.exposureType === type);
			const cell = clear(document.getElementById("exposure-current-" + type));
			if (!latest) {
				cell.append(el("span", { className: "badge badge--neutral" }, labels.label("claim", "UNKNOWN")), " 기록 없음");
				continue;
			}
			const badge = latest.claim === "EXPOSED" ? "badge--danger" : latest.claim === "NOT_EXPOSED" ? "badge--success" : "badge--neutral";
			cell.append(el("span", { className: "badge " + badge }, labels.label("claim", latest.claim)),
				` ${labels.label("confidence", latest.confidence)}, ${formatDate(latest.checkedAt)} 확인`);
		}
		const tbody = clear(document.getElementById("exposure-tbody"));
		const stateBox = document.getElementById("exposure-state");
		for (const item of exposures) {
			tbody.append(el("tr", {},
				el("td", {}, formatDate(item.checkedAt)),
				el("td", {}, labels.label("exposureType", item.exposureType)),
				el("td", {}, labels.label("claim", item.claim)),
				el("td", {}, labels.label("confidence", item.confidence)),
				el("td", {}, labels.label("source", item.source)),
				el("td", { className: "cell-wrap" }, item.note || ""),
				el("td", {}, item.recordedBy || "")));
		}
		stateBox.hidden = exposures.length > 0 && !asset.exposuresTruncated;
		if (exposures.length === 0) {
			setText(stateBox, "기록된 노출 근거가 없습니다.");
		} else if (asset.exposuresTruncated) {
			setText(stateBox, `최근 ${exposures.length}건만 표시합니다. 이전 기록은 이력 화면(UI-17, DEV-08 구현 예정)에서 볼 수 있게 됩니다.`);
		} else {
			setText(stateBox, "");
		}
	}

	// ---------------------------------------------------------------- 비활성화(A05)

	function setupDeactivation() {
		const button = document.getElementById("asset-deactivate");
		const dialog = document.getElementById("asset-deactivate-dialog");
		if (!button || !dialog) {
			return;
		}
		const dialogForm = document.getElementById("asset-deactivate-form");
		const reasonInput = document.getElementById("asset-deactivate-reason-input");
		const reasonError = document.getElementById("asset-deactivate-reason-input-error");
		const submit = document.getElementById("asset-deactivate-submit");

		button.addEventListener("click", () => {
			if (isDirty()) {
				showAlert("warning", "저장하지 않은 변경이 있습니다. 먼저 저장하거나 취소한 뒤 비활성화하세요.");
				return;
			}
			reasonInput.value = "";
			reasonInput.removeAttribute("aria-invalid");
			reasonError.hidden = true;
			openDialog(dialog, { initialFocus: reasonInput });
		});
		dialog.querySelector("[data-dialog-cancel]").addEventListener("click", () => closeDialog(dialog));

		dialogForm.addEventListener("submit", (event) => {
			event.preventDefault();
			const reason = reasonInput.value.trim();
			if (!reason) {
				reasonInput.setAttribute("aria-invalid", "true");
				setText(reasonError, "비활성 사유를 입력하세요.");
				reasonError.hidden = false;
				reasonInput.focus();
				return;
			}
			withBusyButton(submit, async () => {
				try {
					const asset = await apiFetch(`/api/v1/assets/${encodeURIComponent(assetId)}/deactivation`, {
						method: "POST",
						body: { requestKey: newRequestKey(), expectedRevision: current.revision, reason },
					});
					closeDialog(dialog);
					hideAlert();
					applyDetail(asset, { fillForm: true });
					toast("자산을 비활성화했습니다.");
				} catch (error) {
					closeDialog(dialog);
					handleSaveError(error);
				}
			});
		});
	}

	// ---------------------------------------------------------------- 노출 근거 기록(F14)

	function setupExposureForm() {
		const exposureForm = document.getElementById("exposure-form");
		if (!exposureForm) {
			return;
		}
		const submit = document.getElementById("exposure-save");
		const checkedOn = exposureForm.elements.namedItem("checkedOn");
		const today = todayDate();
		checkedOn.value = today;
		checkedOn.setAttribute("max", today);
		let exposureKey = newRequestKey();
		let exposureKeyContent = "";

		exposureForm.addEventListener("submit", (event) => {
			event.preventDefault();
			clearFieldErrors(exposureForm);
			const body = {
				exposureType: exposureForm.elements.namedItem("exposureType").value,
				claim: exposureForm.elements.namedItem("claim").value,
				confidence: exposureForm.elements.namedItem("confidence").value,
				checkedOn: checkedOn.value || null,
				note: emptyToNull(exposureForm.elements.namedItem("note").value),
			};
			if (!body.checkedOn) {
				showFieldErrors(exposureForm, [{ field: "checkedOn", message: "확인일을 입력하세요." }]);
				return;
			}
			const content = JSON.stringify(body);
			if (content !== exposureKeyContent) {
				exposureKey = newRequestKey();
				exposureKeyContent = content;
			}
			withBusyButton(submit, async () => {
				try {
					const asset = await apiFetch(`/api/v1/assets/${encodeURIComponent(assetId)}/exposures`, {
						method: "POST",
						body: { requestKey: exposureKey, ...body },
					});
					// 기본 정보 편집 내용은 유지하고 요약·노출 근거만 다시 그린다.
					current = { ...current, exposures: asset.exposures, currentExposures: asset.currentExposures,
						exposuresTruncated: asset.exposuresTruncated };
					renderSummary({ ...asset, revision: current.revision });
					renderExposures(asset);
					exposureForm.elements.namedItem("note").value = "";
					exposureKeyContent = "";
					toast("노출 근거를 기록했습니다.");
				} catch (error) {
					if (error.status === 400 && error.fieldErrors.length > 0) {
						showFieldErrors(exposureForm, error.fieldErrors);
					} else {
						showAlert("danger", describeApiError(error), error.traceId);
					}
				}
			});
		});
	}

	// ---------------------------------------------------------------- 시작

	if (mode === "detail") {
		setupDeactivation();
		setupExposureForm();
		const params = new URLSearchParams(window.location.search);
		if (params.get("saved") === "created") {
			toast("자산을 등록했습니다.");
			params.delete("saved");
			const query = params.toString();
			window.history.replaceState(null, "", window.location.pathname + (query ? "?" + query : ""));
		}
		loadDetail();
	} else {
		updatePortPlaceholder();
		updateReasonVisibility();
		markClean();
		form.elements.namedItem("name").focus();
	}
}
