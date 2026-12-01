/*
 * 표 선택 상태(설계서 v1.4 §1 "table selection", §9 "선택은 불변 ID 기준").
 * - 행 번호가 아니라 서버가 준 불변 ID로 선택한다.
 * - 선택 범위는 현재 페이지다. 검색·정렬·페이지가 바뀌면 clear()로 비워 숨겨진 선택이 실행되지 않게 한다.
 * - 저장·실행 시 서버가 ID와 권한·revision을 다시 확인한다.
 */

export function createSelection(onChange) {
	const selected = new Set();

	function notify() {
		if (typeof onChange === "function") {
			onChange(selected.size);
		}
	}

	return {
		has: (id) => selected.has(id),
		size: () => selected.size,
		ids: () => Array.from(selected),
		toggle(id, checked) {
			if (checked) {
				selected.add(id);
			} else {
				selected.delete(id);
			}
			notify();
		},
		/** 현재 페이지에 보이는 ID만 남긴다. */
		retainVisible(visibleIds) {
			const visible = new Set(visibleIds);
			for (const id of selected) {
				if (!visible.has(id)) {
					selected.delete(id);
				}
			}
			notify();
		},
		clear() {
			if (selected.size > 0) {
				selected.clear();
				notify();
			}
		},
	};
}
