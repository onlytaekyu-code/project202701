/*
 * 모달 대화상자(설계서 v1.4 §1 "dialog focus trap", UX-02).
 * - 브라우저 기본 <dialog>의 showModal()을 쓴다: 배경 조작 차단(inert), ESC 닫기를 브라우저가 처리한다.
 * - 열 때 첫 입력 요소로 초점을 옮기고, 닫으면 연 요소로 초점을 되돌린다.
 */

const FOCUSABLE = 'button:not([disabled]), [href], input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/**
 * @param {HTMLDialogElement} dialog
 * @param {{onClose?: (returnValue: string) => void, initialFocus?: HTMLElement}} [options]
 */
export function openDialog(dialog, options = {}) {
	const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;

	function handleClose() {
		dialog.removeEventListener("close", handleClose);
		if (opener && document.contains(opener)) {
			opener.focus();
		}
		if (typeof options.onClose === "function") {
			options.onClose(dialog.returnValue);
		}
	}

	dialog.addEventListener("close", handleClose);
	dialog.returnValue = "";
	dialog.showModal();
	const target = options.initialFocus || dialog.querySelector("[data-autofocus]") || dialog.querySelector(FOCUSABLE);
	if (target) {
		target.focus();
	}
}

export function closeDialog(dialog, returnValue = "") {
	if (dialog.open) {
		dialog.close(returnValue);
	}
}

/**
 * 확인 대화상자. 확인을 누르면 true, 취소·ESC면 false.
 * @param {HTMLDialogElement} dialog .dialog 구조와 data-confirm="ok"|"cancel" 버튼을 가진 요소
 */
export function confirmDialog(dialog) {
	return new Promise((resolve) => {
		const onClick = (event) => {
			const button = event.target.closest("[data-confirm]");
			if (button) {
				closeDialog(dialog, button.getAttribute("data-confirm"));
			}
		};
		dialog.addEventListener("click", onClick);
		openDialog(dialog, {
			onClose: (value) => {
				dialog.removeEventListener("click", onClick);
				resolve(value === "ok");
			},
		});
	});
}
