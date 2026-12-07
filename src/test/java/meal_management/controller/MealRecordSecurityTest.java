package meal_management.controller;

import jakarta.servlet.http.Cookie;
import meal_management.config.SecurityConfig;
import meal_management.entity.Company;
import meal_management.entity.CompanyTeam;
import meal_management.entity.MealRecord;
import meal_management.service.MealRecordExcelService;
import meal_management.service.MealRecordService;
import meal_management.util.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 식사 기록 쓰기 API(등록/수정/삭제)의 역할별 권한 테스트예요.
 * 화면에서 버튼을 숨기는 것과 별개로, 서버(SecurityConfig)가 직접 요청을 막는지 확인해요.
 * - POST(등록): ADMIN, OPERATOR
 * - PUT(수정), DELETE(삭제): ADMIN
 */
@WebMvcTest(MealRecordController.class)
@Import(SecurityConfig.class)
class MealRecordSecurityTest {

    private static final String CREATE_BODY =
            "{\"recordDate\":\"2026-11-16\",\"companyId\":1,\"companyTeamId\":1,\"lunchCount\":1,\"dinnerCount\":0}";
    private static final String UPDATE_BODY = "{\"lunchCount\":1,\"dinnerCount\":0}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MealRecordService mealRecordService;

    @MockitoBean
    private MealRecordExcelService mealRecordExcelService;

    @MockitoBean
    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        // 권한을 통과했을 때 컨트롤러가 정상 응답할 수 있도록 가짜 기록을 돌려줘요.
        Company company = new Company();
        company.setCompanyName("테스트회사");
        CompanyTeam team = new CompanyTeam();
        team.setTeamName("테스트팀");
        MealRecord record = new MealRecord();
        record.setId(1L);
        record.setRecordDate(LocalDate.of(2026, 11, 16));
        record.setCompany(company);
        record.setCompanyTeam(team);
        record.setLunchCount(1);
        record.setDinnerCount(0);
        record.setTotalCount(1);
        record.setTotalAmount(0);

        when(mealRecordService.createMealRecord(any(), anyLong(), anyLong(), anyInt(), anyInt())).thenReturn(record);
        when(mealRecordService.updateMealRecord(anyLong(), anyInt(), anyInt())).thenReturn(record);
        when(mealRecordService.deleteMealRecord(anyLong())).thenReturn(record);
    }

    // ===== 로그인 안 됨(토큰 없음/만료): 401 =====
    // 403으로 응답하면 프론트가 로그인 화면으로 안 보내고 "저장 실패"만 띄워요 (기획설계서 20장).

    @Test
    void 로그인_안_된_등록_요청은_401() throws Exception {
        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void 로그인_안_된_조회_요청은_401() throws Exception {
        mockMvc.perform(get("/api/meal-records")
                        .param("startDate", "2026-12-01").param("endDate", "2026-12-01"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void CSRF_토큰이_없으면_로그인했어도_403() throws Exception {
        mockMvc.perform(post("/api/meal-records")
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }

    // ===== VIEWER: 쓰기 전부 거부 =====

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_등록할_수_없다() throws Exception {
        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_수정할_수_없다() throws Exception {
        mockMvc.perform(put("/api/meal-records/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_삭제할_수_없다() throws Exception {
        mockMvc.perform(delete("/api/meal-records/1").with(csrf()))
                .andExpect(status().isForbidden());
    }

    // ===== OPERATOR: 등록만 가능 =====

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_등록할_수_있다() throws Exception {
        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_수정할_수_없다() throws Exception {
        mockMvc.perform(put("/api/meal-records/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_삭제할_수_없다() throws Exception {
        mockMvc.perform(delete("/api/meal-records/1").with(csrf()))
                .andExpect(status().isForbidden());
    }

    // ===== ADMIN: 전부 가능 =====

    @Test
    @WithMockUser(roles = "ADMIN")
    void ADMIN은_등록할_수_있다() throws Exception {
        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void ADMIN은_수정할_수_있다() throws Exception {
        mockMvc.perform(put("/api/meal-records/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(UPDATE_BODY))
                .andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void ADMIN은_삭제할_수_있다() throws Exception {
        mockMvc.perform(delete("/api/meal-records/1").with(csrf()))
                .andExpect(status().isNoContent());
    }

    // ===== 실제 브라우저처럼 JWT 쿠키 + CSRF 쿠키로 요청 (기획설계서 21장) =====
    // 위 테스트들은 @WithMockUser·csrf()로 인증/CSRF를 테스트 쪽에서 넣어줘서,
    // "로그인한 요청마다 서버가 XSRF-TOKEN 쿠키를 지워버리던" 버그를 못 잡았어요.
    // 여기서는 JWT 필터가 token 쿠키로 인증하는 실제 흐름을 그대로 태워요.

    private static final String CSRF_VALUE = "test-csrf-token";

    private void stubJwtAsAdmin() {
        when(jwtUtil.validateToken("jwt")).thenReturn(true);
        when(jwtUtil.getUsernameFromToken("jwt")).thenReturn("admin");
        when(jwtUtil.getRoleFromToken("jwt")).thenReturn("ADMIN");
    }

    @Test
    void 로그인한_조회_요청이_XSRF_쿠키를_지우지_않는다() throws Exception {
        stubJwtAsAdmin();
        mockMvc.perform(get("/api/meal-records")
                        .param("startDate", "2026-12-01").param("endDate", "2026-12-07")
                        .cookie(new Cookie("token", "jwt"), new Cookie("XSRF-TOKEN", CSRF_VALUE)))
                .andExpect(status().isOk())
                // 이미 있는 쿠키는 그대로 써야 하므로, 응답에서 XSRF-TOKEN을 건드리면 안 돼요 (지우기 = Max-Age=0)
                .andExpect(cookie().doesNotExist("XSRF-TOKEN"));
    }
    // 참고: "쿠키 JWT + CSRF 쿠키/헤더로 POST" 테스트는 여기 두지 않았어요. 같은 클래스의 다른 테스트가
    // csrf()를 쓰면 spring-security-test가 CSRF 저장소를 테스트용으로 바꿔치기한 채로 남겨서
    // (헤더 이름이 X-CSRF-TOKEN으로 바뀜) 실행 순서에 따라 결과가 달라져요. 등록 흐름은 실제 서버로 확인함.
}
