package meal_management.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import meal_management.entity.CompanyTeam;
import meal_management.service.CompanyTeamService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Optional;

/**
 * 팀 관련 API를 처리하는 컨트롤러예요.
 * Vue.js 설정 화면에서 팀 목록 조회, 등록, 수정, 비활성화/다시 활성화 요청이 오면 여기서 받아요.
 * URL 구조: /api/companies/{companyId}/teams
 * 팀은 반드시 특정 회사에 속하기 때문에 회사 ID가 URL에 포함돼요.
 *
 * 권한: 조회는 로그인한 모든 역할, 등록/수정/비활성화/활성화는 ADMIN 전용 (SecurityConfig).
 */
@Slf4j
@RestController
@RequestMapping("/api/companies/{companyId}/teams")
@RequiredArgsConstructor
public class CompanyTeamController {

    private final CompanyTeamService companyTeamService;

    /**
     * 팀 목록 조회 API
     * GET /api/companies/{companyId}/teams                       → 활성 팀만 (식사 입력 화면)
     * GET /api/companies/{companyId}/teams?includeInactive=true  → 비활성 팀 포함 (설정 화면)
     *
     * 응답 예시:
     * [
     *   {
     *     "id": 1,
     *     "teamName": "개발팀",
     *     "lunchPrice": 6500,
     *     "dinnerPrice": 7000,
     *     "isActive": true
     *   }
     * ]
     */
    @GetMapping
    public ResponseEntity<List<CompanyTeam>> getTeams(
            @PathVariable Long companyId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {

        log.info("팀 목록 조회 요청: companyId={}, includeInactive={}", companyId, includeInactive);
        try {
            List<CompanyTeam> teams = includeInactive
                    ? companyTeamService.getAllTeamsByCompany(companyId)
                    : companyTeamService.getTeamsByCompany(companyId);
            log.info("팀 목록 조회 완료: companyId={}, 결과={}건", companyId, teams.size());
            return ResponseEntity.ok(teams);

        } catch (RuntimeException e) {
            log.error("팀 목록 조회 실패: companyId={}", companyId, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 팀 등록 API
     * POST /api/companies/{companyId}/teams
     *
     * 요청 예시:
     * {
     *   "teamName": "개발팀",
     *   "lunchPrice": 6500,
     *   "dinnerPrice": 7000
     * }
     */
    @PostMapping
    public ResponseEntity<CompanyTeam> createTeam(
            @PathVariable Long companyId,
            @RequestBody CompanyTeam team) {

        log.info("팀 등록 요청: user={}, companyId={}, teamName={}, lunchPrice={}, dinnerPrice={}",
                getCurrentUsername(), companyId, team.getTeamName(), team.getLunchPrice(), team.getDinnerPrice());
        try {
            CompanyTeam saved = companyTeamService.createTeam(companyId, team);
            log.info("팀 등록 완료: id={}, companyId={}, teamName={}", saved.getId(), companyId, saved.getTeamName());
            return ResponseEntity.ok(saved);

        } catch (RuntimeException e) {
            log.error("팀 등록 실패: companyId={}, teamName={}", companyId, team.getTeamName(), e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 팀 수정 API
     * PUT /api/companies/{companyId}/teams/{id}
     *
     * 요청 예시:
     * {
     *   "teamName": "개발팀(수정)",
     *   "lunchPrice": 7000,
     *   "dinnerPrice": 8000
     * }
     */
    @PutMapping("/{id}")
    public ResponseEntity<CompanyTeam> updateTeam(
            @PathVariable Long companyId,
            @PathVariable Long id,
            @RequestBody CompanyTeam team) {

        log.info("팀 수정 요청: id={}, user={}, companyId={}, teamName={}, lunchPrice={}, dinnerPrice={}",
                id, getCurrentUsername(), companyId, team.getTeamName(), team.getLunchPrice(), team.getDinnerPrice());

        if (companyTeamService.findTeamOfCompany(companyId, id).isEmpty()) {
            log.warn("팀 수정 거부(404): 회사에 속한 팀이 아님 - companyId={}, id={}", companyId, id);
            return ResponseEntity.notFound().build();
        }
        try {
            CompanyTeam saved = companyTeamService.updateTeam(id, team);
            log.info("팀 수정 완료: id={}, teamName={}, lunchPrice={}, dinnerPrice={}",
                    id, saved.getTeamName(), saved.getLunchPrice(), saved.getDinnerPrice());
            return ResponseEntity.ok(saved);

        } catch (RuntimeException e) {
            log.error("팀 수정 실패: companyId={}, id={}", companyId, id, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 팀 비활성화 API (DB에서 지우지 않음)
     * DELETE /api/companies/{companyId}/teams/{id}
     *
     * 비활성 팀은 식사 입력 화면에서 안 보이고, 지난 식사 기록·정산에는 그대로 남아요.
     * 다시 쓰려면 아래 활성화 API를 호출하면 돼요.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<CompanyTeam> deactivateTeam(
            @PathVariable Long companyId,
            @PathVariable Long id) {
        return changeTeamActive(companyId, id, false);
    }

    /**
     * 팀 다시 활성화 API
     * PUT /api/companies/{companyId}/teams/{id}/activate
     */
    @PutMapping("/{id}/activate")
    public ResponseEntity<CompanyTeam> activateTeam(
            @PathVariable Long companyId,
            @PathVariable Long id) {
        return changeTeamActive(companyId, id, true);
    }

    /**
     * 비활성화/활성화 공통 처리
     * URL의 회사에 속한 팀이 아니면 404 (다른 회사 팀을 실수로 바꾸는 걸 막아요).
     */
    private ResponseEntity<CompanyTeam> changeTeamActive(Long companyId, Long id, boolean active) {
        String action = active ? "활성화" : "비활성화";
        log.info("팀 {} 요청: id={}, user={}, companyId={}", action, id, getCurrentUsername(), companyId);

        Optional<CompanyTeam> team = companyTeamService.findTeamOfCompany(companyId, id);
        if (team.isEmpty()) {
            log.warn("팀 {} 거부(404): 회사에 속한 팀이 아님 - companyId={}, id={}", action, companyId, id);
            return ResponseEntity.notFound().build();
        }
        try {
            CompanyTeam saved = companyTeamService.setTeamActive(team.get(), active);
            log.info("팀 {} 완료: id={}, companyId={}, teamName={}", action, id, companyId, saved.getTeamName());
            return ResponseEntity.ok(saved);

        } catch (RuntimeException e) {
            log.error("팀 {} 실패: companyId={}, id={}", action, companyId, id, e);
            return ResponseEntity.internalServerError().build();
        }
    }

    /**
     * 현재 로그인한 사용자명 (누가 팀 정보를 바꿨는지 로그에 남기려고 써요)
     */
    private String getCurrentUsername() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
