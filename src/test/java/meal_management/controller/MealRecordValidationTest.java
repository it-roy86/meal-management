package meal_management.controller;

import meal_management.config.SecurityConfig;
import meal_management.service.MealRecordExcelService;
import meal_management.service.MealRecordService;
import meal_management.util.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 식사 기록 등록/수정 API의 입력 검사 테스트예요. (기획설계서 23장)
 * 잘못된 입력은 서비스까지 가지 않고 400으로 거절돼야 해요 (예전엔 500).
 */
@WebMvcTest(MealRecordController.class)
@Import(SecurityConfig.class)
@WithMockUser(roles = "ADMIN")
class MealRecordValidationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MealRecordService mealRecordService;

    @MockitoBean
    private MealRecordExcelService mealRecordExcelService;

    @MockitoBean
    private JwtUtil jwtUtil;

    private void expectCreateRejected(String body) throws Exception {
        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        // 서비스(DB 저장)까지 가면 안 돼요
        verify(mealRecordService, never()).createMealRecord(any(), anyLong(), anyLong(), anyInt(), anyInt());
    }

    @Test
    void 날짜가_없으면_400() throws Exception {
        expectCreateRejected("{\"companyId\":1,\"companyTeamId\":1,\"lunchCount\":1,\"dinnerCount\":0}");
    }

    @Test
    void 날짜_형식이_틀리면_400() throws Exception {
        expectCreateRejected("{\"recordDate\":\"2026/12/01\",\"companyId\":1,\"companyTeamId\":1,\"lunchCount\":1}");
    }

    @Test
    void 회사가_없으면_400() throws Exception {
        expectCreateRejected("{\"recordDate\":\"2026-12-01\",\"companyTeamId\":1,\"lunchCount\":1}");
    }

    @Test
    void 팀이_없으면_400() throws Exception {
        expectCreateRejected("{\"recordDate\":\"2026-12-01\",\"companyId\":1,\"lunchCount\":1}");
    }

    @Test
    void 인원이_음수면_등록_400() throws Exception {
        expectCreateRejected("{\"recordDate\":\"2026-12-01\",\"companyId\":1,\"companyTeamId\":1,\"lunchCount\":-5}");
    }

    @Test
    void 비활성_팀으로_저장하면_400() throws Exception {
        // 서비스가 "비활성 팀"이라고 거절하면 500이 아니라 400이어야 해요 (기획설계서 25장)
        when(mealRecordService.createMealRecord(any(), anyLong(), anyLong(), anyInt(), anyInt()))
                .thenThrow(new MealRecordService.InvalidMealRecordException("비활성화된 팀"));

        mockMvc.perform(post("/api/meal-records").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recordDate\":\"2026-12-01\",\"companyId\":1,\"companyTeamId\":1,\"lunchCount\":1,\"dinnerCount\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 인원이_음수면_수정_400() throws Exception {
        mockMvc.perform(put("/api/meal-records/1").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"lunchCount\":1,\"dinnerCount\":-1}"))
                .andExpect(status().isBadRequest());
        verify(mealRecordService, never()).updateMealRecord(anyLong(), anyInt(), anyInt());
    }
}
