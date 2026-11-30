package com.security.web.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.security.common.error.ErrorCode;
import com.security.common.error.ErrorResponse;
import com.security.web.support.TraceIds;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 서블릿 오류 페이지(/error) 처리. Spring Boot 기본 BasicErrorController를 대체한다.
 * <p>
 * 컨트롤러 밖에서 생긴 오류(경로 없음, 필터 예외, 컨테이너 오류 등)를 처리한다.
 * <ul>
 * <li>/api/ 요청: {@link ErrorResponse} JSON(code, message, fieldErrors, traceId). Boot 기본 형식(timestamp, path 등)을 쓰지 않는다.</li>
 * <li>화면 요청: 공통 오류 JSP. 상태 코드와 traceId만 표시하고 예외 내용은 표시하지 않는다.</li>
 * </ul>
 */
@Controller
@RequestMapping("${spring.web.error.path:/error}")
public class AppErrorController implements ErrorController {

	private static final Logger log = LoggerFactory.getLogger(AppErrorController.class);

	static final String VIEW_NAME = "common/error";
	private static final String API_PATH_PREFIX = "/api/";

	@RequestMapping
	public Object handleError(HttpServletRequest request) {
		int status = resolveStatus(request);
		ErrorCode code = ErrorCode.fromHttpStatus(status);
		String traceId = TraceIds.fromRequest(request);

		if (status >= 500) {
			Object exception = request.getAttribute(RequestDispatcher.ERROR_EXCEPTION);
			if (exception instanceof Throwable throwable) {
				log.error("Request failed with status {}", status, throwable);
			} else {
				log.error("Request failed with status {}", status);
			}
		}

		if (isApiRequest(request)) {
			return ResponseEntity.status(status)
					.contentType(MediaType.APPLICATION_JSON)
					.cacheControl(CacheControl.noStore())
					.body(ErrorResponse.of(code, traceId));
		}
		ModelAndView view = new ModelAndView(VIEW_NAME);
		view.setStatus(HttpStatusCode.valueOf(status));
		view.addObject("statusCode", status);
		view.addObject("errorMessage", code.defaultMessage());
		view.addObject("traceId", traceId);
		return view;
	}

	/** 오류 디스패치가 아닌 직접 접근(/error 요청)은 404로 처리한다. */
	private static int resolveStatus(HttpServletRequest request) {
		Object value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
		if (value instanceof Integer status && status >= 400 && status <= 599) {
			return status;
		}
		return value == null ? 404 : 500;
	}

	private static boolean isApiRequest(HttpServletRequest request) {
		Object uri = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
		String path = (uri instanceof String value) ? value : request.getRequestURI();
		return path != null && path.startsWith(request.getContextPath() + API_PATH_PREFIX);
	}

}
