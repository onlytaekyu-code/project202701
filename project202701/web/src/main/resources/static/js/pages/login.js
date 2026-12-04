/*
 * UI-00 로그인 화면.
 * - A02 입력 초기화: 계정·비밀번호 입력값과 오류 표시만 지우고 계정 칸으로 초점을 옮긴다(서버 요청 없음).
 * - 필수값 확인 후 제출하며, 제출 중에는 로그인 버튼을 잠가 중복 제출을 막는다.
 *   실제 인증·형식 검사는 서버가 한다.
 * - 첫 초점: 계정 ID가 비어 있으면 계정 칸, 채워져 있으면(실패 후) 비밀번호 칸.
 */

import { clearFieldErrors } from "../core/form.js";

const form = document.getElementById("login-form");
const loginId = document.getElementById("loginId");
const password = document.getElementById("password");
const submit = document.getElementById("login-submit");
const reset = document.getElementById("login-reset");

function showRequired(input, message) {
	input.setAttribute("aria-invalid", "true");
	const error = document.getElementById(input.id + "-error");
	error.textContent = message;
	error.hidden = false;
}

if (form && loginId && password && submit && reset) {
	(loginId.value ? password : loginId).focus();

	// 뒤로 가기로 캐시된 화면이 다시 보이면 제출 중 상태로 잠긴 버튼을 되돌린다.
	window.addEventListener("pageshow", (event) => {
		if (event.persisted) {
			submit.disabled = false;
			submit.removeAttribute("aria-busy");
			password.value = "";
		}
	});

	reset.addEventListener("click", () => {
		loginId.value = "";
		password.value = "";
		clearFieldErrors(form);
		loginId.focus();
	});

	form.addEventListener("submit", (event) => {
		clearFieldErrors(form);
		let firstInvalid = null;
		if (loginId.value.trim() === "") {
			showRequired(loginId, "계정 ID를 입력해 주세요.");
			firstInvalid = loginId;
		}
		if (password.value === "") {
			showRequired(password, "비밀번호를 입력해 주세요.");
			firstInvalid = firstInvalid || password;
		}
		if (firstInvalid) {
			event.preventDefault();
			firstInvalid.focus();
			return;
		}
		submit.disabled = true;
		submit.setAttribute("aria-busy", "true");
	});
}
