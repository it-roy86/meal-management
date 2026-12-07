package meal_management.config;

import lombok.RequiredArgsConstructor;
import meal_management.util.AccessDeniedLoggingHandler;
import meal_management.util.CsrfCookieFilter;
import meal_management.util.JwtAuthenticationFilter;
import meal_management.util.JwtUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;

/**
 * Spring Security 설정 클래스
 * 어떤 API는 누구나 접근 가능하고
 * 어떤 API는 특정 역할만 접근 가능한지 설정해요.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtUtil jwtUtil;

    /**
     * 보안 필터 체인 설정
     * API별 접근 권한을 여기서 설정해요.
     */
    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // CSRF 토큰 활성화 (쿠키 기반, SPA용)
                // JWT를 httpOnly 쿠키로 전달하기 때문에(AuthController 참고) 브라우저가
                // 요청마다 쿠키를 자동으로 실어 보내요 — sameSite=Lax로 1차 방어는 되지만,
                // 추가 방어로 CSRF 토큰도 검증해요.
                // - CookieCsrfTokenRepository: 토큰을 XSRF-TOKEN 쿠키로 내려줌(JS로 읽을 수 있게
                //   httpOnly는 false) → 프론트가 이 값을 읽어서 X-XSRF-TOKEN 헤더로 되돌려보내요.
                //   axios는 이 쿠키/헤더 이름을 기본값으로 자동 처리해줘서 프론트 코드 변경이 거의 없어요.
                // - CsrfTokenRequestAttributeHandler: 기본 핸들러(Xor 인코딩)는 서버 렌더링 폼 전용이라
                //   SPA에서 쿠키 값을 그대로 못 씀 — 그래서 원문 토큰을 그대로 비교하는 핸들러로 교체.
                // - CsrfCookieFilter: 위 설정만으로는 "누가 실제로 읽어야" 쿠키가 내려가서, 매 요청마다
                //   강제로 한번 읽어 쿠키가 항상 내려가도록 함(공식 문서의 SPA 설정 예시와 동일).
                // - sessionAuthenticationStrategy(Null...): Spring Security는 "새로 로그인했다"고 판단하면
                //   CSRF 토큰을 바꾸려고 XSRF-TOKEN 쿠키를 지워요. 그런데 우리는 세션 없이(STATELESS)
                //   매 요청 JWT로 인증하기 때문에, 로그인한 요청이 올 때마다 "새 로그인"으로 판단돼서
                //   응답마다 쿠키가 지워졌어요 → 로그인 직후 조회 한 번만 해도 저장(POST)이 403으로 실패.
                //   JWT 로그인은 Spring의 로그인 흐름을 안 타서 꺼요. 대신 원래 목적(로그인 전에 심어둔
                //   토큰을 로그인 후에 못 쓰게 하기)은 AuthController가 로그인/로그아웃할 때만
                //   직접 토큰을 새로 발급해서 지켜요. (기획설계서 21장)
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfTokenRepository())
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                )

                // 기본 로그인 폼 비활성화
                // 우리는 JWT 방식을 쓰기 때문에 Spring 기본 로그인 페이지가 필요 없어요.
                .formLogin(formLogin -> formLogin.disable())

                // HTTP Basic 인증 비활성화
                // 브라우저 기본 인증 팝업을 비활성화해요.
                .httpBasic(httpBasic -> httpBasic.disable())

                // CORS 설정 (Vue.js에서 API 호출 허용)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))

                // 세션 사용 안 함 (STATELESS)
                // JWT는 서버가 상태를 저장하지 않아요.
                // 매 요청마다 JWT 토큰으로 인증해요.
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                // 로그인이 안 된 요청(토큰 없음/만료/위조)은 401로 응답
                // formLogin/httpBasic을 꺼두면 Spring Security 기본값이 403이라서,
                // JWT가 만료(24시간)돼도 프론트가 "권한 없음"과 구분을 못 하고
                // 로그인 화면으로 안 보내줬어요 (프론트 axios 인터셉터는 401만 처리).
                // 권한 부족·CSRF 토큰 오류는 계속 403이에요. (기획설계서 20장)
                // 403(권한 부족·CSRF 토큰 오류)은 원인을 로그에 남기는 처리기로 응답해요.
                // 기본 처리기는 로그를 안 남겨서 "저장 실패(403)"의 원인을 알 수 없었어요. (기획설계서 21장)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .accessDeniedHandler(new AccessDeniedLoggingHandler()))

                // API별 접근 권한 설정
                .authorizeHttpRequests(auth -> auth

                        // OPTIONS 요청 허용 (CORS Preflight)
                        // 브라우저가 실제 요청 전에 OPTIONS 요청으로 허용 여부를 확인해요.
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // 에러 페이지 허용
                        // 에러 발생 시 /error로 포워딩되는데 이것도 허용해야 해요.
                        .requestMatchers("/error").permitAll()

                        // 로그인 API 허용 (누구나 접근 가능)
                        // /api/auth/login, /api/auth/viewer-login 모두 포함돼요.
                        .requestMatchers("/api/auth/**").permitAll()

                        // 경리담당자 로그인 화면의 회사 목록 조회 허용
                        // 로그인 전에 회사 목록이 필요해서 인증 없이 접근 가능하게 해요.
                        .requestMatchers("/api/companies/public").permitAll()

                        // ADMIN만 접근 가능한 API
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")

                        // ADMIN, OPERATOR만 접근 가능한 API
                        .requestMatchers("/api/meal/input/**").hasAnyRole("ADMIN", "OPERATOR")

                        // 식사 기록 삭제는 ADMIN만 가능
                        // 되돌릴 수 없는 작업이라 화면(식사 현황 조회)에서도 ADMIN에게만 버튼을 보여줘요.
                        .requestMatchers(HttpMethod.DELETE, "/api/meal-records/**").hasRole("ADMIN")

                        // 식사 기록 수정은 ADMIN만 가능 (화면에서도 ADMIN에게만 수정 버튼이 보여요)
                        .requestMatchers(HttpMethod.PUT, "/api/meal-records/**").hasRole("ADMIN")

                        // 식사 기록 등록은 ADMIN, OPERATOR만 가능 (식사 입력 화면에 들어갈 수 있는 역할과 같아요)
                        // 화면에서 버튼을 숨기는 것만으로는 VIEWER가 직접 요청을 보내는 걸 못 막아서 서버에서도 막아요.
                        .requestMatchers(HttpMethod.POST, "/api/meal-records", "/api/meal-records/**")
                        .hasAnyRole("ADMIN", "OPERATOR")

                        // 회사·팀 등록/수정/비활성화/활성화는 ADMIN만 가능 (설정 관리 화면도 ADMIN 전용)
                        // 예전엔 아래 anyRequest().authenticated()에 걸려서 VIEWER·OPERATOR도 직접 요청하면
                        // 팀 단가를 바꾸거나 팀을 비활성화할 수 있었어요. (기획설계서 25장)
                        // 조회(GET)는 식사 입력·로그인 화면에서 필요해서 그대로 둬요.
                        .requestMatchers(HttpMethod.POST, "/api/companies", "/api/companies/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/companies/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/companies/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/companies/**").hasRole("ADMIN")

                        // 나머지는 로그인한 사람이면 모두 접근 가능
                        // JWT 토큰이 있어야 접근할 수 있어요.
                        .anyRequest().authenticated()
                )

                // JWT 필터를 Spring Security 필터 앞에 추가
                // 모든 요청마다 JWT 토큰을 먼저 검사해요.
                // 토큰이 유효하면 SecurityContext에 인증 정보를 저장해요.
                .addFilterBefore(
                        new JwtAuthenticationFilter(jwtUtil),
                        UsernamePasswordAuthenticationFilter.class
                )

                // CSRF 토큰 쿠키를 매 요청마다 강제로 내려주는 필터
                .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class);

        return http.build();
    }

    /**
     * CSRF 토큰 저장소 (XSRF-TOKEN 쿠키)
     * 보안 필터(위 csrf 설정)와 AuthController(로그인/로그아웃 시 토큰 교체)가
     * 같은 저장소를 써야 해서 Bean으로 분리했어요.
     */
    @Bean
    public CsrfTokenRepository csrfTokenRepository() {
        return CookieCsrfTokenRepository.withHttpOnlyFalse();
    }

    /**
     * 비밀번호 암호화 설정
     * BCrypt 방식으로 비밀번호를 안전하게 암호화해요.
     * DB에 비밀번호를 절대 평문으로 저장하면 안 돼요!
     * 같은 비밀번호도 매번 다른 해시값이 생성돼요.
     */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * CORS 설정
     * Vue.js(localhost:5173)에서 Spring Boot(localhost:8080)로
     * API 요청을 보낼 수 있도록 허용해요.
     * 도메인이 다르면 브라우저가 기본적으로 요청을 막거든요!
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();

        // Vue.js 개발 서버 주소 허용
        // 5173이 사용 중이면 Vite가 자동으로 5174, 5175...로 띄우기 때문에
        // 로컬 개발 편의를 위해 여러 포트를 함께 허용해요.
        config.setAllowedOrigins(List.of(
                "http://localhost:5173",
                "http://localhost:5174",
                "http://localhost:5175"
        ));

        // 허용할 HTTP 메서드
        // OPTIONS는 CORS Preflight 요청에 필요해요.
        config.setAllowedMethods(
                List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
        );

        // 허용할 헤더
        // Authorization 헤더(수동 테스트용 Bearer 토큰), X-XSRF-TOKEN 헤더(CSRF 토큰) 등
        // 프론트가 보내는 커스텀 헤더를 모두 허용해요.
        config.setAllowedHeaders(List.of("*"));

        // 인증 정보 포함 허용
        // JWT 토큰을 헤더에 포함해서 보낼 수 있게 해요.
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}