/*
 * 안전한 DOM 생성 도우미(XSS 방어, CLAUDE.md §9.1).
 * - 서버·사용자 값은 textContent로만 넣는다. innerHTML/outerHTML/insertAdjacentHTML을 쓰지 않는다.
 * - 속성 이름은 호출 코드의 고정 값만 쓴다. on* 이벤트 속성과 href/src의 javascript: 값을 거부한다.
 * - URL 속성은 같은 출처의 절대 경로(/...)와 문서 안 이동 링크(#id, href만)만 허용한다.
 */

const URL_ATTRIBUTES = new Set(["href", "src", "action", "formaction"]);
/** 문서 안 요소로 이동하는 링크(예: 오류 요약의 #asset-name). 요소 id 형식만 허용한다. */
const FRAGMENT_LINK = /^#[A-Za-z][\w:.-]*$/;

function assertSafeAttribute(name, value) {
	if (/^on/i.test(name)) {
		throw new Error("event handler attributes are not allowed");
	}
	if (URL_ATTRIBUTES.has(name.toLowerCase())) {
		const text = String(value).trim();
		if (name.toLowerCase() === "href" && FRAGMENT_LINK.test(text)) {
			return;
		}
		if (!(text.startsWith("/") && !text.startsWith("//"))) {
			throw new Error("only same-origin absolute paths are allowed");
		}
	}
}

/**
 * 요소를 만든다.
 * @param {string} tag 태그 이름(고정 값)
 * @param {Record<string, string|number|boolean|null|undefined>} [attributes] 속성. class는 className으로 지정 가능
 * @param {...(Node|string|number|null|undefined)} children 자식. 문자열은 텍스트 노드로 넣는다
 */
export function el(tag, attributes = {}, ...children) {
	const node = document.createElement(tag);
	for (const [name, value] of Object.entries(attributes || {})) {
		if (value === null || value === undefined || value === false) {
			continue;
		}
		if (name === "className") {
			node.className = String(value);
			continue;
		}
		assertSafeAttribute(name, value);
		node.setAttribute(name, value === true ? "" : String(value));
	}
	append(node, ...children);
	return node;
}

export function append(parent, ...children) {
	for (const child of children) {
		if (child === null || child === undefined) {
			continue;
		}
		parent.append(child instanceof Node ? child : document.createTextNode(String(child)));
	}
	return parent;
}

export function clear(node) {
	node.replaceChildren();
	return node;
}

export function setText(node, value) {
	node.textContent = value === null || value === undefined ? "" : String(value);
	return node;
}

/**
 * 고정(sticky) 상세 칸의 높이를 화면 안에 들어오도록 맞춘다. 상세 칸이 아직 화면 아래쪽에서 시작하면
 * 고정 높이로는 아래 끝(하단 고정 버튼 줄)이 화면 밖으로 밀리므로, 지금 위치에서 화면 아래까지를 최대 높이로 쓴다.
 * 값은 CSS 변수 --fit-max-height로만 넘긴다(CSSOM, 마크업 style 속성 아님).
 * @param {HTMLElement} element 상세 칸
 */
export function fitToViewport(element) {
	const root = getComputedStyle(document.documentElement);
	const header = parseFloat(root.getPropertyValue("--header-height")) || 56;
	const gap = parseFloat(root.getPropertyValue("--space-2")) || 16;
	let pending = false;
	const update = () => {
		pending = false;
		const top = Math.max(element.getBoundingClientRect().top, header + gap);
		const available = Math.max(240, Math.floor(window.innerHeight - top - gap));
		element.style.setProperty("--fit-max-height", `${available}px`);
	};
	const schedule = () => {
		if (!pending) {
			pending = true;
			window.requestAnimationFrame(update);
		}
	};
	window.addEventListener("scroll", schedule, { passive: true });
	window.addEventListener("resize", schedule);
	const main = document.getElementById("main-content");
	if (main && "ResizeObserver" in window) {
		// 위쪽 내용(안내·목록)의 높이가 바뀌면 상세 칸의 시작 위치도 바뀐다
		new ResizeObserver(schedule).observe(main);
	}
	update();
}
