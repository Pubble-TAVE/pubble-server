package com.pubble.pubble_server.domain.project.service;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.exception.MemberNotFoundException;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.dto.CreateProjectRequest;
import com.pubble.pubble_server.domain.project.dto.DeleteProjectResponse;
import com.pubble.pubble_server.domain.project.dto.ProjectResponse;
import com.pubble.pubble_server.domain.project.dto.UpdateProjectRequest;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;
import com.pubble.pubble_server.domain.project.exception.ProjectAccessDeniedException;
import com.pubble.pubble_server.domain.project.exception.ProjectLeaderOnlyException;
import com.pubble.pubble_server.domain.project.exception.ProjectNotFoundException;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.NoFieldsToUpdateException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final MemberRepository memberRepository;

    // 프로젝트 생성: 프로젝트 저장 + 만든 사람을 LEADER로 등록 (한 트랜잭션)
    @Transactional
    public ProjectResponse createProject(Long memberId, CreateProjectRequest request) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(MemberNotFoundException::new);
        LocalDateTime now = now();

        Project project = projectRepository.save(Project.create(request.name(), request.description(), now));
        projectMemberRepository.save(ProjectMember.create(project, member, ProjectMemberRole.LEADER, now));

        return ProjectResponse.of(project, ProjectMemberRole.LEADER);
    }

    // 내 프로젝트 목록: 내가 팀원인 프로젝트만 (최신순)
    public List<ProjectResponse> getMyProjects(Long memberId) {
        return projectMemberRepository.findAllActiveByMemberId(memberId).stream()
                .map(projectMember -> ProjectResponse.of(projectMember.getProject(), projectMember.getRole()))
                .toList();
    }

    // 프로젝트 조회: 팀원만 가능
    public ProjectResponse getProject(Long memberId, Long projectId) {
        Project project = findActiveProject(projectId);
        ProjectMember projectMember = validateMember(projectId, memberId);
        return ProjectResponse.of(project, projectMember.getRole());
    }

    // 프로젝트 수정: 리더만 가능, 보낸 필드만 수정 (더티 체킹)
    @Transactional
    public ProjectResponse updateProject(Long memberId, Long projectId, UpdateProjectRequest request) {
        if (request.hasNoFields()) {
            throw new NoFieldsToUpdateException();
        }
        Project project = findActiveProject(projectId);
        ProjectMember projectMember = validateLeader(projectId, memberId, ProjectLeaderOnlyException::forUpdate);

        project.update(request.name(), request.description(), now());
        return ProjectResponse.of(project, projectMember.getRole());
    }

    // 프로젝트 삭제(soft delete): 리더만 가능, 삭제 시각만 기록하고 이후 조회에서 제외
    @Transactional
    public DeleteProjectResponse deleteProject(Long memberId, Long projectId) {
        Project project = findActiveProject(projectId);
        validateLeader(projectId, memberId, ProjectLeaderOnlyException::forDelete);

        project.delete(now());
        return DeleteProjectResponse.from(project);
    }

    private Project findActiveProject(Long projectId) {
        return projectRepository.findByIdAndDeletedAtIsNull(projectId)
                .orElseThrow(ProjectNotFoundException::new);
    }

    // 팀원이 아니면 403 PROJECT_ACCESS_DENIED
    private ProjectMember validateMember(Long projectId, Long memberId) {
        return projectMemberRepository.findById(new ProjectMemberId(projectId, memberId))
                .orElseThrow(ProjectAccessDeniedException::new);
    }

    // 팀원이 아니면 PROJECT_ACCESS_DENIED, 팀원이지만 리더가 아니면 PROJECT_LEADER_ONLY
    private ProjectMember validateLeader(Long projectId, Long memberId, Supplier<ProjectLeaderOnlyException> leaderOnlyException) {
        ProjectMember projectMember = validateMember(projectId, memberId);
        if (!projectMember.isLeader()) {
            throw leaderOnlyException.get();
        }
        return projectMember;
    }

    private LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
