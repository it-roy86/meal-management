package meal_management.util;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;

import java.io.IOException;

/**
 * 403(접근 거부) 응답을 내려주면서 원인을 로그에 남기는 처리기
 *
 * Spring Security가 403으로 거절하는 요청은 컨트롤러까지 가지 않아서,
 * 기본 상태로는 우리 로그에 아무것도 안 남아요. 그래서 "저장 실패(403)"가 나도
 * CSRF 토큰 문제인지, 역할 권한 문제인지 알 수가 없었어요. (기획설계서 21장)
 *
 * 이 처리기는 403을 그대로 내려주되, 아래 두 경우를 구분해서 warn 로그를 남겨요.
 * - CSRF 토큰 오류: CsrfFilter가 JWT 필터보다 먼저 실행돼서 이 시점엔 사용자 정보가 없어요.
 *   대신 쿠키/헤더가 "있는지 없는지"만 남겨요 (값은 절대 남기지 않아요).
 * - 권한 부족: 로그인은 됐지만 역할이 허용 안 된 경우 — 사용자명과 역할을 남겨요.
 */
@Slf4j
public class AccessDeniedLoggingHandler implements AccessDeniedHandler {

    @Override
    public void handle(HttpServletRequest request,
                       HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {

        String method = request.getMethod();
        String uri = request.getRequestURI();

        if (accessDeniedException instanceof CsrfException) {
            log.warn("접근 거부(403) - CSRF 토큰 오류: {} {}, 사유={}, X-XSRF-TOKEN 헤더={}, XSRF-TOKEN 쿠키={}, token 쿠키={}",
                    method, uri,
                    accessDeniedException.getClass().getSimpleName(),
                    request.getHeader("X-XSRF-TOKEN") != null ? "있음" : "없음",
                    hasCookie(request, "XSRF-TOKEN") ? "있음" : "없음",
                    hasCookie(request, "token") ? "있음" : "없음");
        } else {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            log.warn("접근 거부(403) - 권한 부족: {} {}, user={}, 권한={}",
                    method, uri,
                    auth != null ? auth.getName() : "(없음)",
                    auth != null ? auth.getAuthorities() : "(없음)");
        }

        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }

    /**
     * 요청에 해당 이름의 쿠키가 있는지만 확인해요 (값은 보지 않아요)
     */
    private boolean hasCookie(HttpServletRequest request, String name) {
        if (request.getCookies() == null) {
            return false;
        }
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                return true;
            }
        }
        return false;
    }
}
