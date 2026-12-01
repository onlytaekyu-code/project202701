/*
 * 코드 표시 이름. 서버가 JSP에 숨은 목록(#code-labels 안의 data-group, data-code 요소)으로 내보낸 값을 읽는다.
 * - 표시 이름의 원본은 서버 한 곳이다(화면 스크립트에 따로 적지 않는다).
 * - 알 수 없는 코드는 코드 값을 그대로 보인다(textContent로만 넣으므로 안전).
 */

export function readCodeLabels(containerId = "code-labels") {
	const groups = new Map();
	const container = document.getElementById(containerId);
	if (container) {
		for (const node of container.querySelectorAll("[data-group][data-code]")) {
			const group = node.getAttribute("data-group");
			if (!groups.has(group)) {
				groups.set(group, new Map());
			}
			groups.get(group).set(node.getAttribute("data-code"), node.textContent);
		}
	}
	return {
		/** 표시 이름. 값이 없으면 fallback. */
		label(group, code, fallback = "") {
			if (code === null || code === undefined || code === "") {
				return fallback;
			}
			const value = groups.get(group)?.get(String(code));
			return value === undefined ? String(code) : value;
		},
	};
}
