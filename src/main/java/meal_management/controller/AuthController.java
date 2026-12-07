package meal_management.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import meal_management.dto.LoginRequestDto;
import meal_management.dto.LoginResponseDto;
import meal_management.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

/**
 * 인증 관련 API를 처리하는 컨트롤러예요.
 * Vue.js에서 로그인 요청이 오면 여기서 받아요.
 *
 * JWT는 응답 본문이 아니라 httpOnly 쿠키로 내려줘요.
 * httpOnly 쿠키는 JS(document.cookie 등)로 읽을 수 없어서,
 * XSS 공격이 발생해도 토큰 자체를 훔쳐가지는 못해요.
 *
 * 로그인/로그아웃할 때는 CSRF 토큰(XSRF-TOKEN 쿠키)도 새로 발급해요.
 * 로그인 전에 누군가 심어둔 토큰을 로그인 후에 못 쓰게 하려는 거예요. (기획설계서 21장)
 */
@Slf4j
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private static final String COOKIE_NAME = "token";

    private final AuthService authService;
    private final CsrfTokenRepository csrfTokenRepository; // SecurityConfig의 Bean (XSRF-TOKEN 쿠키)

    // 쿠키 Secure 속성 (HTTPS에서만 전송) 여부
    // 아직 HTTPS를 적용하지 않은 환경(로컬/현재 배포)이라 기본값은 false예요.
    // 운영 환경에 HTTPS를 적용하면 COOKIE_SECURE=true 환경변수로 켜야 해요.
    @Value("${COOKIE_SECURE:false}")
    private boolean cookieSecure;

    /**
     * 로그인 API
     * POST /api/auth/login
     *
     * 요청 예시:
     * {
     *   "username": "admin",
     *   "password": "1234"
     * }
     *
     * 응답 예시 (토큰은 본문이 아니라 Set-Cookie 헤더로 내려가요):
     * {
     *   "role": "ADMIN",
     *   "username": "admin"
     * }
     */
    @PostMapping("/login")
    public ResponseEntity<LoginResponseDto> login(@RequestBody LoginRequestDto requestDto,
                                                   HttpServletRequest request,
                                                   HttpServletResponse response) {
        log.info("로그인 요청: username={}", requestDto.getUsername());
        try {
            LoginResponseDto result = authService.login(requestDto);
            setTokenCookie(response, result.getToken());
            rotateCsrfToken(request, response);
            result.setToken(null); // 응답 본문에는 토큰을 담지 않아요
            log.info("로그인 완료: username={}, role={}", result.getUsername(), result.getRole());
            return ResponseEntity.ok(result);

        } catch (AuthService.LoginFailedException e) {
            // 잘못 입력한 경우라 스택트레이스 없이 사유만 남기고 401 (사유는 응답에 안 담아요)
            log.warn("로그인 실패: username={}, 사유={}", requestDto.getUsername(), e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        } catch (RuntimeException e) {
            // DB 장애 등 진짜 서버 오류 — 여기서 한 번만 스택트레이스를 남기고 500 (로깅 컨벤션)
            log.error("로그인 처리 중 오류: username={}", requestDto.getUsername(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * VIEWER 로그인 요청 DTO
     */
    @Getter
    @Setter
    public static class ViewerLoginRequest {
        private Long companyId;           // 회사 ID
        private String businessNumberLast4; // 사업자번호 뒤 4자리
    }

    /**
     * VIEWER 로그인 API
     * POST /api/auth/viewer-login
     *
     * 요청 예시:
     * {
     *   "companyId": 1,
     *   "businessNumberLast4": "7890"
     * }
     */
    @PostMapping("/viewer-login")
    public ResponseEntity<LoginResponseDto> viewerLogin(
            @RequestBody ViewerLoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {
        log.info("경리담당자 로그인 요청: companyId={}", request.getCompanyId());
        try {
            LoginResponseDto result = authService.viewerLogin(
                    request.getCompanyId(),
                    request.getBusinessNumberLast4()
            );
            setTokenCookie(response, result.getToken());
            rotateCsrfToken(httpRequest, response);
            result.setToken(null); // 응답 본문에는 토큰을 담지 않아요
            log.info("경리담당자 로그인 완료: companyId={}, username={}", request.getCompanyId(), result.getUsername());
            return ResponseEntity.ok(result);

        } catch (AuthService.LoginFailedException e) {
            // 일반 로그인과 같은 이유로 사유는 로그에만 남기고 401 (사업자번호는 로그에 남기지 않아요)
            log.warn("경리담당자 로그인 실패: companyId={}, 사유={}", request.getCompanyId(), e.getMessage());
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();

        } catch (RuntimeException e) {
            log.error("경리담당자 로그인 처리 중 오류: companyId={}", request.getCompanyId(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 로그아웃 API
     * POST /api/auth/logout
     *
     * httpOnly 쿠키는 프론트에서 JS로 지울 수 없어서,
     * 서버가 만료된 쿠키를 다시 내려줘서 브라우저가 지우도록 해요.
     * (JWT 자체를 서버에서 무효화하는 건 아니고, 브라우저에서만 쿠키를 제거해요.
     * 자세한 내용은 CLAUDE.md '주의사항' 참고)
     */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        log.info("로그아웃 요청");
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        rotateCsrfToken(request, response); // 로그아웃 전 토큰이 다음 로그인까지 남지 않게 해요
        log.info("로그아웃 완료");
        return ResponseEntity.ok().build();
    }

    /**
     * JWT를 httpOnly 쿠키로 내려주는 공통 메서드
     * - httpOnly: JS로 접근 불가 (XSS로 토큰 탈취 방지)
     * - sameSite=Lax: 다른 사이트에서의 요청엔 쿠키가 자동으로 안 붙어서
     *   CSRF 공격을 완화해요 (추가 방어로 SecurityConfig의 CSRF 토큰 검증도 켜져 있어요)
     * - secure: HTTPS 적용 후 true로 켜야 해요 (COOKIE_SECURE 환경변수)
     */
    private void setTokenCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Lax")
                .path("/")
                .maxAge(Duration.ofHours(24)) // JwtUtil의 토큰 만료시간(24시간)과 맞춤
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    /**
     * CSRF 토큰을 새로 발급해서 XSRF-TOKEN 쿠키를 덮어써요.
     * 로그인 전에 공격자가 피해자 브라우저에 아는 값을 심어뒀더라도(서브도메인, HTTP 구간 가로채기 등)
     * 로그인 후에는 그 값을 쓸 수 없게 돼요.
     * Spring 기본 동작(매 요청마다 쿠키를 지움)은 우리 구조와 안 맞아서 꺼뒀어요 — SecurityConfig 참고.
     * 프론트 axios는 요청할 때마다 쿠키를 새로 읽으므로 프론트에서 따로 처리할 건 없어요.
     */
    private void rotateCsrfToken(HttpServletRequest request, HttpServletResponse response) {
        csrfTokenRepository.saveToken(csrfTokenRepository.generateToken(request), request, response);
        log.debug("CSRF 토큰 새로 발급 (XSRF-TOKEN 쿠키 교체)");
    }
}