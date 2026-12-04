/*
 * JSON API 호출 공통 모듈(설계서 v1.4 §1 "fetch wrapper", §4.3).
 * - 같은 출처(/api/v1)만 호출한다. 쿠키 세션 인증, 상태 변경 요청에는 CSRF 헤더를 붙인다.
 * - 오류 응답은 ErrorResponse(code, message, fieldErrors, traceId)를 ApiError로 바꾼다.
 * - 401은 로그인 화면(세션 만료 안내)으로 이동한다. 403/409/429는 호출한 화면이 상태별 안내를 보인다.
 * - 응답 시간 상한(기본 30초)을 둔다. 서버 오류 원문을 화면에 넣지 않는다(서버가 고정 문구만 보냄).
 */

const DEFAULT_TIMEOUT_MS = 30000;
const SAFE_METHODS = new Set(["GET", "HEAD"]);

export class ApiError extends Error {
	constructor(status, code, message, fieldErrors, traceId) {
		super(message);
		this.name = "ApiError";
		this.status = status;
		this.code = code;
		this.fieldErrors = Array.isArray(fieldErrors) ? fieldErrors : [];
		this.traceId = traceId || null;
	}

	get isConflict() {
		return this.status === 409;
	}

	get isForbidden() {
		return this.status === 403;
	}

	get isRateLimited() {
		return this.status === 429;
	}
}

function csrfHeader() {
	const token = document.querySelector('meta[name="_csrf"]')?.getAttribute("content");
	const header = document.querySelector('meta[name="_csrf_header"]')?.getAttribute("content");
	return token && header ? { [header]: token } : {};
}

/** 애플리케이션 컨텍스트 경로(head.jspf meta). 외부 Tomcat에 하위 경로로 배포해도 같은 코드가 동작한다. */
export function contextPath() {
	const value = document.querySelector('meta[name="app-context-path"]')?.getAttribute("content") || "";
	return value === "/" ? "" : value;
}

/**
 * 멱등성 요청 키(T-34). 요청마다 새로 만들고, 같은 요청을 다시 보낼 때만 재사용한다.
 * crypto.randomUUID는 HTTPS·localhost(보안 컨텍스트)에서만 있으므로, 사내 IP로 HTTP 접속한 경우에는
 * crypto.getRandomValues(보안 컨텍스트가 아니어도 사용 가능)로 같은 형식(UUID v4)을 만든다.
 * 서버 형식(영문·숫자·'-'·'_' 8~128자)을 만족한다.
 */
export function newRequestKey() {
	if (typeof crypto.randomUUID === "function") {
		return crypto.randomUUID();
	}
	const bytes = crypto.getRandomValues(new Uint8Array(16));
	bytes[6] = (bytes[6] & 0x0f) | 0x40;
	bytes[8] = (bytes[8] & 0x3f) | 0x80;
	const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
	return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

/**
 * API를 호출한다.
 * @param {string} path "/api/v1/..." 형식의 같은 출처 경로
 * @param {{method?: string, body?: unknown, query?: Record<string, string|number|boolean|null|undefined>, timeoutMs?: number, signal?: AbortSignal, accept?: string}} options
 *   accept를 주면 성공 응답을 Blob으로 돌려준다(파일 내려받기). 오류 응답은 JSON으로 읽어 ApiError로 바꾼다.
 *   body가 FormData면 multipart로 그대로 보낸다(Content-Type 경계 값은 브라우저가 정한다). 그 밖은 JSON으로 보낸다.
 * @returns {Promise<any>} JSON 본문(본문이 없으면 null)
 */
export async function apiFetch(path, options = {}) {
	if (typeof path !== "string" || !path.startsWith("/api/")) {
		throw new Error("API path must start with /api/");
	}
	const method = (options.method || "GET").toUpperCase();
	const url = new URL(contextPath() + path, window.location.origin);
	if (options.query) {
		for (const [key, value] of Object.entries(options.query)) {
			if (value !== null && value !== undefined && value !== "") {
				url.searchParams.set(key, String(value));
			}
		}
	}

	const binary = typeof options.accept === "string" && options.accept !== "";
	const headers = { Accept: binary ? options.accept + ", application/json" : "application/json" };
	let body;
	if (options.body instanceof FormData) {
		body = options.body;
	} else if (options.body !== undefined) {
		headers["Content-Type"] = "application/json";
		body = JSON.stringify(options.body);
	}
	if (!SAFE_METHODS.has(method)) {
		Object.assign(headers, csrfHeader());
	}

	const controller = new AbortController();
	const timer = window.setTimeout(() => controller.abort(), options.timeoutMs || DEFAULT_TIMEOUT_MS);
	if (options.signal) {
		options.signal.addEventListener("abort", () => controller.abort(), { once: true });
	}

	let response;
	try {
		response = await fetch(url, {
			method,
			headers,
			body,
			credentials: "same-origin",
			redirect: "error",
			signal: controller.signal,
		});
	} catch (cause) {
		const timedOut = cause && cause.name === "AbortError";
		throw new ApiError(0, timedOut ? "TIMEOUT" : "NETWORK_ERROR",
			timedOut ? "응답이 늦어 요청을 중단했습니다. 다시 시도해 주세요." : "서버에 연결하지 못했습니다. 네트워크 상태를 확인해 주세요.",
			[], null);
	} finally {
		window.clearTimeout(timer);
	}

	const traceHeader = response.headers.get("X-Trace-Id");
	if (binary && response.ok) {
		return await response.blob();
	}
	const payload = await readJson(response);

	if (response.ok) {
		return payload;
	}
	if (response.status === 401) {
		window.location.assign(contextPath() + "/login?expired");
	}
	const code = payload && typeof payload.code === "string" ? payload.code : "HTTP_" + response.status;
	const message = payload && typeof payload.message === "string" ? payload.message : "요청을 처리하지 못했습니다.";
	const traceId = (payload && payload.traceId) || traceHeader;
	throw new ApiError(response.status, code, message, payload && payload.fieldErrors, traceId);
}

async function readJson(response) {
	if (response.status === 204) {
		return null;
	}
	const type = response.headers.get("Content-Type") || "";
	if (!type.includes("application/json")) {
		return null;
	}
	try {
		return await response.json();
	} catch {
		return null;
	}
}
