package meal_management.service;

import meal_management.dto.LoginRequestDto;
import meal_management.repository.CompanyRepository;
import meal_management.repository.UserRepository;
import meal_management.util.JwtUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * 로그인 실패가 모두 LoginFailedException(→ 401)으로 나오는지 확인하는 테스트예요. (기획설계서 22장)
 * 예전엔 빈 입력이 NPE 등으로 터져서 500이 됐어요.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtUtil jwtUtil;

    @InjectMocks
    private AuthService authService;

    private LoginRequestDto loginRequest(String username, String password) {
        LoginRequestDto dto = new LoginRequestDto();
        dto.setUsername(username);
        dto.setPassword(password);
        return dto;
    }

    @Test
    void 없는_아이디는_로그인_실패() {
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(loginRequest("nobody", "x")))
                .isInstanceOf(AuthService.LoginFailedException.class);
    }

    @Test
    void 비밀번호가_비어있으면_로그인_실패() {
        assertThatThrownBy(() -> authService.login(loginRequest("admin", null)))
                .isInstanceOf(AuthService.LoginFailedException.class);
    }

    @Test
    void 회사를_선택하지_않으면_경리담당자_로그인_실패() {
        assertThatThrownBy(() -> authService.viewerLogin(null, "1234"))
                .isInstanceOf(AuthService.LoginFailedException.class);
    }

    @Test
    void 없는_회사는_경리담당자_로그인_실패() {
        when(companyRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.viewerLogin(999L, "1234"))
                .isInstanceOf(AuthService.LoginFailedException.class);
    }
}
