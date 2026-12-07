package meal_management.service;

import lombok.RequiredArgsConstructor;
import meal_management.entity.Company;
import meal_management.entity.CompanyTeam;
import meal_management.repository.CompanyTeamRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.Optional;

/**
 * 팀 관련 비즈니스 로직을 담당하는 서비스예요.
 * 팀 목록 조회, 등록, 수정 기능을 처리해요.
 */
@Service
@RequiredArgsConstructor
public class CompanyTeamService {

    private final CompanyTeamRepository companyTeamRepository;
    private final CompanyService companyService;

    /**
     * 특정 회사의 활성화된 팀 목록 조회
     * 회사 ID로 해당 회사의 팀 목록을 반환해요.
     */
    public List<CompanyTeam> getTeamsByCompany(Long companyId) {
        return companyTeamRepository.findByCompanyIdAndIsActiveTrue(companyId);
    }

    /**
     * 특정 회사의 팀 전체 조회 (비활성 팀 포함)
     * 설정 화면에서 비활성 팀도 보여주고 다시 활성화할 수 있게 하려고 써요.
     * 식사 입력 화면은 위의 getTeamsByCompany(활성 팀만)를 써요.
     */
    public List<CompanyTeam> getAllTeamsByCompany(Long companyId) {
        return companyTeamRepository.findByCompanyIdOrderByIdAsc(companyId);
    }

    /**
     * 특정 회사에 속한 팀 조회
     * URL의 회사 ID와 팀의 실제 소속이 다르면(다른 회사 팀) 비어 있는 결과를 돌려줘요.
     */
    public Optional<CompanyTeam> findTeamOfCompany(Long companyId, Long teamId) {
        return companyTeamRepository.findById(teamId)
                .filter(team -> team.getCompany().getId().equals(companyId));
    }

    /**
     * 팀 단건 조회
     * 없으면 예외를 발생시켜요.
     */
    public CompanyTeam getTeam(Long id) {
        return companyTeamRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("팀을 찾을 수 없습니다."));
    }

    /**
     * 팀 등록
     * 회사 ID로 회사를 조회한 후 팀을 등록해요.
     * 중식/석식 단가도 함께 저장해요.
     */
    @Transactional
    public CompanyTeam createTeam(Long companyId, CompanyTeam team) {
        // 회사 존재 여부 확인
        Company company = companyService.getCompany(companyId);

        // 팀에 회사 정보 설정
        team.setCompany(company);
        team.setIsActive(true);

        return companyTeamRepository.save(team);
    }

    /**
     * 팀 수정
     * 팀명, 중식 단가, 석식 단가를 수정해요.
     */
    @Transactional
    public CompanyTeam updateTeam(Long id, CompanyTeam updatedTeam) {
        // 기존 팀 조회
        CompanyTeam team = getTeam(id);

        // 변경된 값만 업데이트
        team.setTeamName(updatedTeam.getTeamName());
        team.setLunchPrice(updatedTeam.getLunchPrice());
        team.setDinnerPrice(updatedTeam.getDinnerPrice());

        return companyTeamRepository.save(team);
    }

    /**
     * 팀 활성/비활성 전환
     * 실제로 DB에서 삭제하지 않고 is_active만 바꿔요.
     * 비활성 팀은 식사 입력 화면에 안 보이지만, 지난 식사 기록·정산에는 그대로 남아요.
     * (진짜로 지우면 과거 기록이 참조하는 팀 정보가 사라지거나 외래키 때문에 삭제 자체가 안 돼요)
     */
    @Transactional
    public CompanyTeam setTeamActive(CompanyTeam team, boolean active) {
        team.setIsActive(active);
        return companyTeamRepository.save(team);
    }
}