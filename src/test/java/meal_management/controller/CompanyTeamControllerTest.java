package meal_management.controller;

import meal_management.config.SecurityConfig;
import meal_management.entity.Company;
import meal_management.entity.CompanyTeam;
import meal_management.service.CompanyService;
import meal_management.service.CompanyTeamService;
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

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 회사·팀 API 테스트예요. (기획설계서 25장)
 * - 권한: 등록/수정/비활성화/활성화는 ADMIN만 (예전엔 로그인만 하면 누구나 가능했음)
 * - 팀 비활성화/다시 활성화, 비활성 팀 포함 조회
 */
@WebMvcTest(controllers = {CompanyTeamController.class, CompanyController.class})
@Import(SecurityConfig.class)
class CompanyTeamControllerTest {

    private static final String TEAM_BODY = "{\"teamName\":\"현장\",\"lunchPrice\":6500,\"dinnerPrice\":6500}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CompanyTeamService companyTeamService;

    @MockitoBean
    private CompanyService companyService;

    @MockitoBean
    private JwtUtil jwtUtil;

    private CompanyTeam team;

    @BeforeEach
    void setUp() {
        Company company = new Company();
        company.setId(1L);
        company.setCompanyName("테스트회사");
        team = new CompanyTeam();
        team.setId(10L);
        team.setCompany(company);
        team.setTeamName("현장");
        team.setIsActive(true);

        when(companyTeamService.findTeamOfCompany(1L, 10L)).thenReturn(Optional.of(team));
        when(companyTeamService.findTeamOfCompany(2L, 10L)).thenReturn(Optional.empty()); // 다른 회사 URL
        when(companyTeamService.setTeamActive(any(), anyBoolean())).thenAnswer(inv -> {
            CompanyTeam t = inv.getArgument(0);
            t.setIsActive(inv.getArgument(1));
            return t;
        });
        when(companyTeamService.createTeam(anyLong(), any())).thenReturn(team);
        when(companyTeamService.updateTeam(anyLong(), any())).thenReturn(team);
    }

    // ===== 권한: VIEWER·OPERATOR는 회사·팀을 바꿀 수 없다 =====

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_팀을_등록할_수_없다() throws Exception {
        mockMvc.perform(post("/api/companies/1/teams").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(TEAM_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_팀_단가를_수정할_수_없다() throws Exception {
        mockMvc.perform(put("/api/companies/1/teams/10").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(TEAM_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_팀을_비활성화할_수_없다() throws Exception {
        mockMvc.perform(delete("/api/companies/1/teams/10").with(csrf()))
                .andExpect(status().isForbidden());
        verify(companyTeamService, never()).setTeamActive(any(), anyBoolean());
    }

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_팀을_다시_활성화할_수_없다() throws Exception {
        mockMvc.perform(put("/api/companies/1/teams/10/activate").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "VIEWER")
    void VIEWER는_회사를_등록할_수_없다() throws Exception {
        mockMvc.perform(post("/api/companies").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"companyName\":\"가짜회사\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR는_회사를_삭제할_수_없다() throws Exception {
        mockMvc.perform(delete("/api/companies/1").with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "OPERATOR")
    void OPERATOR도_팀_목록은_조회할_수_있다() throws Exception {
        // 식사 입력 화면에서 필요해요
        when(companyTeamService.getTeamsByCompany(1L)).thenReturn(List.of(team));
        mockMvc.perform(get("/api/companies/1/teams"))
                .andExpect(status().isOk());
    }

    // ===== 팀 비활성화 / 다시 활성화 =====

    @Test
    @WithMockUser(roles = "ADMIN")
    void ADMIN은_팀을_비활성화할_수_있다() throws Exception {
        mockMvc.perform(delete("/api/companies/1/teams/10").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(false));
        verify(companyTeamService).setTeamActive(team, false);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void ADMIN은_팀을_다시_활성화할_수_있다() throws Exception {
        team.setIsActive(false);
        mockMvc.perform(put("/api/companies/1/teams/10/activate").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isActive").value(true));
        verify(companyTeamService).setTeamActive(team, true);
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void 다른_회사의_팀은_비활성화할_수_없다_404() throws Exception {
        mockMvc.perform(delete("/api/companies/2/teams/10").with(csrf()))
                .andExpect(status().isNotFound());
        verify(companyTeamService, never()).setTeamActive(any(), anyBoolean());
    }

    // ===== 조회: 기본은 활성 팀만, includeInactive=true면 전부 =====

    @Test
    @WithMockUser(roles = "ADMIN")
    void 기본_조회는_활성_팀만_가져온다() throws Exception {
        when(companyTeamService.getTeamsByCompany(1L)).thenReturn(List.of(team));
        mockMvc.perform(get("/api/companies/1/teams"))
                .andExpect(status().isOk());
        verify(companyTeamService).getTeamsByCompany(1L);
        verify(companyTeamService, never()).getAllTeamsByCompany(anyLong());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void includeInactive면_비활성_팀까지_가져온다() throws Exception {
        CompanyTeam inactive = new CompanyTeam();
        inactive.setId(11L);
        inactive.setTeamName("폐지된팀");
        inactive.setIsActive(false);
        when(companyTeamService.getAllTeamsByCompany(1L)).thenReturn(List.of(team, inactive));

        mockMvc.perform(get("/api/companies/1/teams").param("includeInactive", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].isActive").value(false));
        verify(companyTeamService, never()).getTeamsByCompany(eq(1L));
    }
}
