package com.security.web.controller;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

/**
 * 로그인 화면(UI-00). 인증 처리(POST /login)와 로그아웃(POST /logout)은 Spring Security가 한다.
 * <p>
 * 안내 문구는 쿼리 파라미터의 존재 여부로만 고르며 파라미터 값을 화면에 출력하지 않는다.
 * 로그인 실패는 원인(없는 계정, 비밀번호 불일치, 잠금, 비활성)과 관계없이 같은 문구를 보인다(계정 존재 노출 방지).
 */
@Controller
public class LoginController {

	public static final String LOGIN_PATH = "/login";
	/** 요청 제한(429) 시 필터가 직접 전달하는 JSP 경로. 컨트롤러는 같은 JSP를 뷰 이름으로 쓴다. */
	public static final String VIEW_PATH = "/WEB-INF/jsp/auth/login.jsp";
	public static final String MESSAGE_ATTRIBUTE = "loginMessage";
	/** 실패 후 다시 보여줄 로그인 ID(형식 검사를 통과한 값만). 한 번 표시하면 지운다. 비밀번호는 다시 채우지 않는다. */
	public static final String LAST_LOGIN_ID_SESSION_ATTRIBUTE = LoginController.class.getName() + ".LAST_LOGIN_ID";

	/** 로그인 화면 안내 종류. */
	public enum Message {
		FAILED,
		RATE_LIMITED,
		LOGGED_OUT,
		EXPIRED,
		UNAVAILABLE
	}

	@GetMapping(LOGIN_PATH)
	public String login(HttpServletRequest request) {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication != null && authentication.isAuthenticated()
				&& !(authentication instanceof AnonymousAuthenticationToken)) {
			return "redirect:/";
		}
		request.setAttribute(MESSAGE_ATTRIBUTE, resolveMessage(request));
		HttpSession session = request.getSession(false);
		if (session != null) {
			Object lastLoginId = session.getAttribute(LAST_LOGIN_ID_SESSION_ATTRIBUTE);
			session.removeAttribute(LAST_LOGIN_ID_SESSION_ATTRIBUTE);
			if (lastLoginId instanceof String value) {
				request.setAttribute("lastLoginId", value);
			}
		}
		return "auth/login";
	}

	private static String resolveMessage(HttpServletRequest request) {
		Message message = null;
		if (request.getParameter("error") != null) {
			message = Message.FAILED;
		} else if (request.getParameter("logout") != null) {
			message = Message.LOGGED_OUT;
		} else if (request.getParameter("expired") != null) {
			message = Message.EXPIRED;
		} else if (request.getParameter("unavailable") != null) {
			message = Message.UNAVAILABLE;
		}
		return message == null ? null : message.name();
	}

}
