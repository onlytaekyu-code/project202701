/*
 * 상태 알림(설계서 v1.4 §1 "aria-live 상태 메시지", toast).
 * - announce: 화면 읽기 프로그램용 상태 문구(#app-status, polite).
 * - toast: 잠시 보였다 사라지는 알림(#app-toast-region). 오류 상세는 traceId만 함께 표시한다.
 * - 문구는 textContent로만 넣는다.
 */

import { el } from "./dom.js";

const TOAST_MS = 6000;

export function announce(message) {
	const region = document.getElementById("app-status");
	if (!region) {
		return;
	}
	region.textContent = "";
	window.setTimeout(() => {
		region.textContent = message;
	}, 50);
}

/**
 * @param {string} message
 * @param {"success"|"warning"|"danger"} [kind]
 * @param {string|null} [traceId]
 */
export function toast(message, kind = "success", traceId = null) {
	const region = document.getElementById("app-toast-region");
	if (!region) {
		return;
	}
	const node = el("div", { className: "toast toast--" + kind, role: kind === "danger" ? "alert" : "status" }, message,
		traceId ? el("span", { className: "alert__trace" }, "trace ID: " + traceId) : null);
	region.append(node);
	window.setTimeout(() => node.remove(), TOAST_MS);
}

/** ApiError를 상태별 안내 문구로 바꾼다(UX-04: 401/403/409/429 구분). */
export function describeApiError(error) {
	switch (error && error.status) {
		case 403:
			return "이 작업을 수행할 권한이 없습니다.";
		case 409:
			return error.message || "다른 사용자가 먼저 변경했습니다. 최신 내용을 다시 조회해 주세요.";
		case 429:
			return "요청이 많습니다. 잠시 후 다시 시도해 주세요.";
		default:
			return (error && error.message) || "요청을 처리하지 못했습니다.";
	}
}
