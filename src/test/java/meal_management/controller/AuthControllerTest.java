package meal_management.controller;

import jakarta.servlet.http.Cookie;
import meal_management.config.SecurityConfig;
import meal_management.dto.LoginResponseDto;
import meal_management.service.AuthService;
import meal_management.util.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 로그인/로그아웃할 때 CSRF 토큰(XSRF-TOKEN 쿠키)이 새 값으로 바뀌는지 확인하는 테스트예요. (기획설계서 21장)
 *
 * 브라우저와 똑같이 XSRF-TOKEN 쿠키 + X-XSRF-TOKEN 헤더로 요청해요.
 * spring-security-test의 csrf()는 일부러 쓰지 않았어요 — csrf()를 쓰면 CSRF 저장소가
 * 테스트용으로 바뀐 채 같은 클래스의 다른 테스트까지 영향을 줘서, 실제 쿠키 흐름을 확인할 수 없어요.
 */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    private static final String OLD_CSRF = "token-planted-before-login";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtUtil jwtUtil;

    /**
     * 응답에서 XSRF-TOKEN 쿠키 값을 꺼내요 (없으면 null)
     */
    private String newCsrfCookie(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie("XSRF-TOKEN");
        return cookie != null ? cookie.getValue() : null;
    }

    @Test
    void 로그인하면_CSRF_토큰이_새로_발급된다() throws Exception {
        when(authService.login(any())).thenReturn(new LoginResponseDto("jwt", "ADMIN", "admin"));

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"x\"}"))
                .andExpect(status().isOk())
                .andReturn();

        // 로그인 전 토큰(공격자가 심었을 수도 있는 값)과 다른 새 값이어야 해요
        assertThat(newCsrfCookie(result)).isNotBlank().isNotEqualTo(OLD_CSRF);
    }

    @Test
    void 경리담당자_로그인해도_CSRF_토큰이_새로_발급된다() throws Exception {
        when(authService.viewerLogin(anyLong(), anyString()))
                .thenReturn(new LoginResponseDto("jwt", "VIEWER", "viewer_테스트회사"));

        MvcResult result = mockMvc.perform(post("/api/auth/viewer-login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":1,\"businessNumberLast4\":\"0000\"}"))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(newCsrfCookie(result)).isNotBlank().isNotEqualTo(OLD_CSRF);
    }

    @Test
    void 로그아웃하면_CSRF_토큰이_새로_발급된다() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/logout")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(newCsrfCookie(result)).isNotBlank().isNotEqualTo(OLD_CSRF);
    }

    // ===== 로그인 실패 응답 코드 (기획설계서 22장) =====

    @Test
    void 아이디_비밀번호가_틀리면_401이고_토큰_쿠키를_안_준다() throws Exception {
        when(authService.login(any()))
                .thenThrow(new AuthService.LoginFailedException("아이디 또는 비밀번호가 올바르지 않습니다."));

        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody\",\"password\":\"x\"}"))
                .andExpect(status().isUnauthorized())
                .andReturn();

        assertThat(result.getResponse().getCookie("token")).isNull();
        // 실패 사유(계정 없음/비밀번호 틀림)는 응답에 담지 않아요
        assertThat(result.getResponse().getContentAsString()).isEmpty();
    }

    @Test
    void 사업자번호가_틀리면_401() throws Exception {
        when(authService.viewerLogin(anyLong(), anyString()))
                .thenThrow(new AuthService.LoginFailedException("사업자번호가 올바르지 않습니다."));

        mockMvc.perform(post("/api/auth/viewer-login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"companyId\":1,\"businessNumberLast4\":\"9999\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인_중_서버_오류는_500() throws Exception {
        // 로그인 실패(401)와 진짜 서버 오류(DB 장애 등)는 구분돼야 해요
        when(authService.login(any())).thenThrow(new IllegalStateException("DB 연결 실패"));

        mockMvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .header("X-XSRF-TOKEN", OLD_CSRF)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"x\"}"))
                .andExpect(status().isInternalServerError());
    }

    @Test
    void CSRF_헤더가_없으면_로그인도_403() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .cookie(new Cookie("XSRF-TOKEN", OLD_CSRF))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden());
    }
}
