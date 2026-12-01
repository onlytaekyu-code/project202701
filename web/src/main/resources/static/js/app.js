/*
 * 로그인 후 모든 화면의 공통 초기화.
 * - POST 폼(로그아웃 등)의 중복 제출을 막는다. 페이지 스크립트가 제출을 취소(preventDefault)한 경우에는 잠그지 않는다.
 * 페이지별 동작은 각 화면의 /js/pages/*.js 모듈에 둔다.
 */

for (const form of document.querySelectorAll("form[method='post']")) {
	form.addEventListener("submit", (event) => {
		window.setTimeout(() => {
			if (event.defaultPrevented) {
				return;
			}
			for (const button of form.querySelectorAll("button[type='submit']")) {
				button.disabled = true;
				button.setAttribute("aria-busy", "true");
			}
		}, 0);
	});
}
