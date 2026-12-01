/*
 * 안전한 DOM 생성 도우미(XSS 방어, CLAUDE.md §9.1).
 * - 서버·사용자 값은 textContent로만 넣는다. innerHTML/outerHTML/insertAdjacentHTML을 쓰지 않는다.
 * - 속성 이름은 호출 코드의 고정 값만 쓴다. on* 이벤트 속성과 href/src의 javascript: 값을 거부한다.
 */

const URL_ATTRIBUTES = new Set(["href", "src", "action", "formaction"]);

function assertSafeAttribute(name, value) {
	if (/^on/i.test(name)) {
		throw new Error("event handler attributes are not allowed");
	}
	if (URL_ATTRIBUTES.has(name.toLowerCase())) {
		const text = String(value).trim();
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
