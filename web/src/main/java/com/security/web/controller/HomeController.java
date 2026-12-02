package com.security.web.controller;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * 로그인 후 첫 화면. 공통 레이아웃(헤더·메뉴)과 로그인 사용자 정보를 보여준다.
 * <p>
 * 대시보드(UI-01, WP-02-05)가 구현되면 조회 역할 사용자는 대시보드로 이동하도록 바꾼다.
 * 감사자는 업무 화면 권한이 없으므로 감사 로그(UI-19) 구현 전까지 이 화면만 볼 수 있다.
 * 조회 전용이며 DB·내부 설정 등 민감 정보를 화면에 내보내지 않는다.
 */
@Controller
public class HomeController {

	/** 화면 표시 기준 시간대 (저장은 UTC, 화면은 Asia/Seoul: 기획안 v0.3 §7) */
	private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Seoul");
	private static final DateTimeFormatter DISPLAY_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	@GetMapping("/")
	public String home(Model model) {
		model.addAttribute("pageTitle", "홈");
		model.addAttribute("renderedAt", ZonedDateTime.now(DISPLAY_ZONE).format(DISPLAY_FORMAT));
		return "index";
	}

}
