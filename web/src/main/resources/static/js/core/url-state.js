/*
 * 목록 화면의 필터·정렬·페이지 상태를 URL 쿼리로 유지한다(설계서 v1.4 §1 목록 규칙, UX-03).
 * - 허용한 키만 읽고 쓴다. 값 검증(허용 코드, 범위)은 서버가 다시 한다.
 * - 필터나 정렬이 바뀌면 page를 1로 되돌린다. 상세 화면에서 돌아오면 URL로 상태를 복원한다.
 * - 페이지 크기는 20/50/100만 허용하고 기본 50이다.
 */

export const PAGE_SIZES = Object.freeze([20, 50, 100]);
export const DEFAULT_PAGE_SIZE = 50;

/**
 * @param {string[]} filterKeys 화면이 쓰는 필터 키 목록(고정 값)
 */
export function createUrlState(filterKeys) {
	const allowed = new Set([...filterKeys, "sort", "page", "size"]);

	function read() {
		const params = new URLSearchParams(window.location.search);
		const state = {};
		for (const key of allowed) {
			const value = params.get(key);
			if (value !== null && value !== "") {
				state[key] = value;
			}
		}
		state.page = positiveInt(state.page, 1);
		const size = positiveInt(state.size, DEFAULT_PAGE_SIZE);
		state.size = PAGE_SIZES.includes(size) ? size : DEFAULT_PAGE_SIZE;
		return state;
	}

	function write(state, { push = true } = {}) {
		const params = new URLSearchParams();
		for (const key of allowed) {
			const value = state[key];
			if (value !== null && value !== undefined && value !== "") {
				params.set(key, String(value));
			}
		}
		const query = params.toString();
		const url = window.location.pathname + (query ? "?" + query : "");
		if (push) {
			window.history.pushState(null, "", url);
		} else {
			window.history.replaceState(null, "", url);
		}
	}

	/** 필터·정렬 변경: page를 1로 되돌린다. */
	function applyFilters(current, changes) {
		const next = { ...current, ...changes, page: 1 };
		write(next);
		return next;
	}

	function goToPage(current, page) {
		const next = { ...current, page: positiveInt(page, 1) };
		write(next);
		return next;
	}

	function reset() {
		const next = { page: 1, size: DEFAULT_PAGE_SIZE };
		write(next);
		return next;
	}

	return { read, write, applyFilters, goToPage, reset };
}

function positiveInt(value, fallback) {
	const number = Number.parseInt(value, 10);
	return Number.isInteger(number) && number > 0 ? number : fallback;
}
