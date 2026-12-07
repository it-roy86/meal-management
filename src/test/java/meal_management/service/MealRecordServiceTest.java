package meal_management.service;

import meal_management.entity.Company;
import meal_management.entity.CompanyTeam;
import meal_management.repository.MealRecordRepository;
import meal_management.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 식사 기록 등록 시 팀 검사 테스트예요. (기획설계서 25장)
 * 비활성 팀이나 다른 회사 팀으로는 저장되면 안 돼요.
 */
@ExtendWith(MockitoExtension.class)
class MealRecordServiceTest {

    @Mock
    private MealRecordRepository mealRecordRepository;

    @Mock
    private CompanyService companyService;

    @Mock
    private CompanyTeamService companyTeamService;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private MealRecordService mealRecordService;

    private CompanyTeam team;

    @BeforeEach
    void setUp() {
        Company company = new Company();
        company.setId(1L);
        team = new CompanyTeam();
        team.setId(10L);
        team.setCompany(company);
        team.setTeamName("현장");
        team.setIsActive(true);

        when(companyService.getCompany(any())).thenReturn(company);
        when(companyTeamService.getTeam(10L)).thenReturn(team);
    }

    @Test
    void 비활성_팀으로는_저장할_수_없다() {
        team.setIsActive(false);

        assertThatThrownBy(() -> mealRecordService.createMealRecord(LocalDate.of(2026, 12, 1), 1L, 10L, 5, 0))
                .isInstanceOf(MealRecordService.InvalidMealRecordException.class);
        verify(mealRecordRepository, never()).save(any());
    }

    @Test
    void 다른_회사의_팀으로는_저장할_수_없다() {
        // 회사 2를 골랐는데 팀은 회사 1 소속
        assertThatThrownBy(() -> mealRecordService.createMealRecord(LocalDate.of(2026, 12, 1), 2L, 10L, 5, 0))
                .isInstanceOf(MealRecordService.InvalidMealRecordException.class);
        verify(mealRecordRepository, never()).save(any());
    }
}
