package meal_management.service;

import lombok.RequiredArgsConstructor;
import meal_management.dto.LoginRequestDto;
import meal_management.dto.LoginResponseDto;
import meal_management.entity.Company;
import meal_management.entity.User;
import meal_management.repository.CompanyRepository;
import meal_management.repository.UserRepository;
import meal_management.util.JwtUtil;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 로그인 관련 비즈니스 로직을 담당하는 서비스예요.
 * 아이디/비밀번호 확인 후 JWT 토큰을 발급해줘요.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final CompanyRepository companyRepository;

    /**
     * 로그인 처리 메서드
     * 1. 아이디로 사용자 조회
     * 2. 비밀번호 일치 여부 확인
     * 3. JWT 토큰 발급 후 반환
     */
    public LoginResponseDto login(LoginRequestDto requestDto) {

        // 0. 빈 입력은 바로 실패 처리 (null 비밀번호를 그대로 비교하면 예외가 나서 500이 됐어요)
        if (requestDto.getUsername() == null || requestDto.getPassword() == null) {
            throw new LoginFailedException("아이디 또는 비밀번호가 비어 있습니다.");
        }

        // 1. 아이디로 사용자 조회 (없으면 예외 발생)
        User user = userRepository.findByUsername(requestDto.getUsername())
                .orElseThrow(() -> new LoginFailedException("아이디 또는 비밀번호가 올바르지 않습니다."));

        // 2. 계정 활성화 여부 확인 (is_active = false면 로그인 불가)
        if (!user.getIsActive()) {
            throw new LoginFailedException("비활성화된 계정입니다.");
        }

        // 3. 비밀번호 확인
        // 입력한 비밀번호와 DB에 암호화된 비밀번호를 비교해요
        if (!passwordEncoder.matches(requestDto.getPassword(), user.getPassword())) {
            throw new LoginFailedException("아이디 또는 비밀번호가 올바르지 않습니다.");
        }

        // 4. JWT 토큰 발급
        String token = jwtUtil.generateToken(
                user.getUsername(),
                user.getRole().name() // ADMIN, OPERATOR, VIEWER
        );

        // 5. 토큰 + 역할 + 사용자명 반환
        return new LoginResponseDto(token, user.getRole().name(), user.getUsername());
    }

    /**
     * VIEWER 로그인 처리
     * 회사 ID + 사업자번호 뒤 4자리로 인증해요.
     * 별도의 계정 없이 회사 정보만으로 로그인해요.
     */
    public LoginResponseDto viewerLogin(Long companyId, String businessNumberLast4) {

        // 0. 빈 입력은 바로 실패 처리 (companyId가 null이면 findById가 예외를 던져서 500이 됐어요)
        if (companyId == null || businessNumberLast4 == null) {
            throw new LoginFailedException("회사 또는 사업자번호가 비어 있습니다.");
        }

        // 1. 회사 조회
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new LoginFailedException("회사를 찾을 수 없습니다."));

        // 2. 활성화 여부 확인
        if (!company.getIsActive()) {
            throw new LoginFailedException("비활성화된 회사입니다.");
        }

        // 3. 사업자번호 뒤 4자리 확인
        String businessNumber = company.getBusinessNumber();
        if (businessNumber == null || businessNumber.length() < 4) {
            throw new LoginFailedException("사업자번호가 등록되지 않았습니다.");
        }

        String last4 = businessNumber.substring(businessNumber.length() - 4);
        if (!last4.equals(businessNumberLast4)) {
            throw new LoginFailedException("사업자번호가 올바르지 않습니다.");
        }

        // 4. VIEWER JWT 토큰 발급 (username은 회사명으로 설정)
        String token = jwtUtil.generateViewerToken(
                "viewer_" + company.getCompanyName(),
                company.getId()
        );

        return new LoginResponseDto(token, "VIEWER", company.getCompanyName());
    }

    /**
     * 로그인 실패 예외 (아이디/비밀번호 틀림, 비활성 계정, 사업자번호 불일치 등)
     *
     * 사용자가 잘못 입력한 "예상된 실패"라서 AuthController가 401로 응답해요.
     * 그 외 예외(DB 장애 등)는 진짜 서버 오류라 500으로 구분돼요.
     * 메시지(실패 사유)는 서버 로그에만 남기고 응답에는 담지 않아요 —
     * "그런 계정 없음"과 "비밀번호 틀림"을 구분해서 알려주면 계정 이름을 알아내는 데 쓰일 수 있어서예요.
     */
    public static class LoginFailedException extends RuntimeException {
        public LoginFailedException(String reason) {
            super(reason);
        }
    }
}