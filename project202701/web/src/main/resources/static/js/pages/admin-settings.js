/*
 * 시스템 설정(sub01 시스템 관리, D-039-2). 관리자 전용.
 * - 파일 저장 위치: GET으로 읽고 PUT(expectedRevision)으로 저장한다. 처음 저장이면 expectedRevision을 보내지 않는다.
 * - 409(다른 관리자가 먼저 변경)는 최신 값을 다시 읽도록 안내하고 입력값은 유지한다.
 * - 서버 값은 textContent로만 넣는다.
 */

import { apiFetch } from "../core/api.js";
import { clear, el, setText } from "../core/dom.js";
import { clearFieldErrors, showFieldErrors, withBusyButton } from "../core/form.js";
import { formatDateTime } from "../core/format.js";
import { announce, describeApiError, toast } from "../core/notify.js";

const STORAGE_API = "/api/v1/admin/settings/storage";

const form = document.getElementById("storage-form");
const input = document.getElementById("storage-rootPath");
const submitButton = document.getElementById("storage-submit");
const alertBox = document.getElementById("settings-alert");

let revision = null;

function showAlert(message, kind, traceId) {
	alertBox.className = "alert alert--" + kind;
	clear(alertBox);
	alertBox.append(el("p", {}, message));
	if (traceId) {
		alertBox.append(el("p", { className: "alert__trace" }, "trace ID: " + traceId));
	}
	alertBox.hidden = false;
}

function render(setting) {
	revision = setting.revision;
	setText(document.getElementById("storage-current"), setting.rootPath || "설정되지 않음");
	const usable = document.getElementById("storage-usable");
	clear(usable).append(setting.rootPath
		? el("span", { className: "badge " + (setting.usable ? "badge--success" : "badge--danger") },
			setting.usable ? "사용 가능" : "사용 불가(폴더 없음 또는 쓰기 불가)")
		: el("span", { className: "badge badge--warning" }, "미설정: 공지 업로드를 할 수 없습니다"));
	setText(document.getElementById("storage-updated"), setting.updatedAt ? formatDateTime(setting.updatedAt) : "-");
	if (setting.rootPath) {
		input.value = setting.rootPath;
	}
}

async function load() {
	try {
		render(await apiFetch(STORAGE_API));
	} catch (error) {
		showAlert("설정을 불러오지 못했습니다. " + describeApiError(error), "danger", error.traceId);
	}
}

form.addEventListener("submit", (event) => {
	event.preventDefault();
	withBusyButton(submitButton, async () => {
		alertBox.hidden = true;
		clearFieldErrors(form);
		if (!input.value.trim()) {
			showFieldErrors(form, [{ field: "rootPath", message: "저장 위치를 입력해 주세요." }]);
			return;
		}
		const body = { rootPath: input.value.trim() };
		if (revision !== null && revision !== undefined) {
			body.expectedRevision = revision;
		}
		try {
			render(await apiFetch(STORAGE_API, { method: "PUT", body }));
			toast("저장 위치를 저장했습니다.");
			announce("저장 위치를 저장했습니다.");
		} catch (error) {
			if (error.status === 400 && error.fieldErrors.length > 0) {
				showFieldErrors(form, error.fieldErrors);
				return;
			}
			if (error.status === 409) {
				showAlert("다른 관리자가 먼저 변경했습니다. 화면을 새로 고쳐 최신 값을 확인한 뒤 다시 저장해 주세요.", "warning", error.traceId);
				return;
			}
			showAlert(describeApiError(error), "danger", error.traceId);
		}
	});
});

load();
