/*
 * 폼 오류 표시(설계서 v1.4 §1 "error summary", "form validation").
 * - 서버 fieldErrors(field, code, message)를 입력란 옆과 오류 요약에 표시하고 요약으로 초점을 옮긴다.
 * - 메시지는 textContent로만 넣는다. 클라이언트 검사는 편의 기능이며 서버 검증을 대체하지 않는다.
 * - 중복 제출 방지: 처리 중에는 제출 버튼을 비활성화한다.
 */

import { clear, el, setText } from "./dom.js";

/** 입력란의 오류 표시를 모두 지운다. */
export function clearFieldErrors(form) {
	for (const input of form.querySelectorAll('[aria-invalid="true"]')) {
		input.removeAttribute("aria-invalid");
	}
	for (const message of form.querySelectorAll(".form-error")) {
		setText(message, "");
		message.hidden = true;
	}
	const summary = form.querySelector(".error-summary");
	if (summary) {
		clear(summary);
		summary.hidden = true;
	}
}

/**
 * @param {HTMLFormElement} form
 * @param {{field: string, message: string}[]} fieldErrors
 * @param {string} [summaryTitle]
 */
export function showFieldErrors(form, fieldErrors, summaryTitle = "입력값을 확인해 주세요.") {
	clearFieldErrors(form);
	const items = [];
	for (const error of fieldErrors) {
		const input = error.field ? form.querySelector(`[name="${CSS.escape(error.field)}"]`) : null;
		if (input) {
			input.setAttribute("aria-invalid", "true");
			const message = form.querySelector(`#${CSS.escape(input.id)}-error`);
			if (message) {
				setText(message, error.message);
				message.hidden = false;
			}
		}
		const label = input ? form.querySelector(`label[for="${CSS.escape(input.id)}"]`) : null;
		const text = (label ? label.textContent.replace("*", "").trim() + ": " : "") + error.message;
		items.push(input ? el("li", {}, el("a", { href: "#" + input.id }, text)) : el("li", {}, text));
	}
	const summary = form.querySelector(".error-summary");
	if (summary && items.length > 0) {
		summary.append(el("p", { className: "error-summary__title" }, summaryTitle), el("ul", {}, ...items));
		summary.hidden = false;
		summary.setAttribute("tabindex", "-1");
		summary.focus();
	}
}

/**
 * 비동기 처리 중 버튼을 잠근다(중복 요청 방지). 처리가 끝나면 원래 상태로 되돌린다.
 * @template T
 * @param {HTMLButtonElement} button
 * @param {() => Promise<T>} task
 * @returns {Promise<T>}
 */
export async function withBusyButton(button, task) {
	if (button.disabled) {
		return undefined;
	}
	button.disabled = true;
	button.classList.add("is-busy");
	button.setAttribute("aria-busy", "true");
	try {
		return await task();
	} finally {
		button.disabled = false;
		button.classList.remove("is-busy");
		button.removeAttribute("aria-busy");
	}
}
