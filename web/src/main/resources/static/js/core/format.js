/*
 * 날짜·시각 표시(설계서 v1.4: 저장은 UTC, 화면은 Asia/Seoul).
 * - 서버는 ISO-8601 시각(오프셋 포함)을 보낸다. 화면에는 "YYYY-MM-DD HH:mm" 형식으로 표시한다.
 * - 값이 없거나 해석할 수 없으면 빈 문자열을 돌려준다(호출 측이 "없음" 문구를 정한다).
 */

const ZONE = "Asia/Seoul";

const PARTS_FORMAT = new Intl.DateTimeFormat("en-US", {
	timeZone: ZONE,
	year: "numeric",
	month: "2-digit",
	day: "2-digit",
	hour: "2-digit",
	minute: "2-digit",
	second: "2-digit",
	hourCycle: "h23",
});

function parts(date) {
	const result = {};
	for (const part of PARTS_FORMAT.formatToParts(date)) {
		result[part.type] = part.value;
	}
	return result;
}

function toDate(value) {
	if (!value) {
		return null;
	}
	const date = value instanceof Date ? value : new Date(value);
	return Number.isNaN(date.getTime()) ? null : date;
}

/** "YYYY-MM-DD HH:mm"(seconds가 true면 초까지). */
export function formatDateTime(value, { seconds = false } = {}) {
	const date = toDate(value);
	if (!date) {
		return "";
	}
	const p = parts(date);
	const time = `${p.hour}:${p.minute}` + (seconds ? `:${p.second}` : "");
	return `${p.year}-${p.month}-${p.day} ${time}`;
}

/** "YYYY-MM-DD" */
export function formatDate(value) {
	const date = toDate(value);
	if (!date) {
		return "";
	}
	const p = parts(date);
	return `${p.year}-${p.month}-${p.day}`;
}

/** 오늘 날짜(Asia/Seoul) "YYYY-MM-DD". 날짜 입력의 기본값·상한에 쓴다. */
export function todayDate() {
	return formatDate(new Date());
}
