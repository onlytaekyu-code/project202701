package com.security.web.security;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.LongSupplier;

/**
 * 접속 IP별 분당 로그인 요청 수 제한(D-022, 429).
 * <p>
 * 1분 고정 구간으로 센다. 웹 인스턴스 메모리에만 두므로 재기동하면 초기화되고 여러 인스턴스 사이에 공유되지 않는다
 * (프로토타입 단일 웹 서버 기준). 추적하는 IP 수에 상한을 두어 메모리 고갈을 막고,
 * 상한에 도달하면 지난 구간을 정리한 뒤에도 자리가 없을 때 새 IP의 요청을 제한한다(실패 시 거부).
 */
final class LoginRateLimiter {

	static final int MAX_TRACKED_CLIENTS = 10_000;

	private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();
	private final LongSupplier minuteClock;

	LoginRateLimiter() {
		this(() -> System.currentTimeMillis() / 60_000L);
	}

	LoginRateLimiter(LongSupplier minuteClock) {
		this.minuteClock = minuteClock;
	}

	/**
	 * 요청 1건을 센다.
	 *
	 * @return 한도 안이면 true, 넘으면 false
	 */
	boolean tryAcquire(String clientKey, int limitPerMinute) {
		String key = (clientKey == null || clientKey.isEmpty()) ? "unknown" : clientKey;
		long minute = minuteClock.getAsLong();
		if (!windows.containsKey(key) && windows.size() >= MAX_TRACKED_CLIENTS) {
			windows.entrySet().removeIf(entry -> entry.getValue().minute != minute);
			if (windows.size() >= MAX_TRACKED_CLIENTS) {
				return false;
			}
		}
		Window window = windows.compute(key,
				(k, current) -> (current == null || current.minute != minute) ? new Window(minute) : current);
		return window.count.incrementAndGet() <= limitPerMinute;
	}

	/** 이번 구간에 한도를 처음 넘은 요청인지(경고 로그를 구간당 한 번만 남기기 위함). */
	boolean isFirstRejection(String clientKey, int limitPerMinute) {
		Window window = windows.get((clientKey == null || clientKey.isEmpty()) ? "unknown" : clientKey);
		return window != null && window.count.get() == limitPerMinute + 1;
	}

	private static final class Window {

		private final long minute;
		private final AtomicInteger count = new AtomicInteger();

		private Window(long minute) {
			this.minute = minute;
		}

	}

}
