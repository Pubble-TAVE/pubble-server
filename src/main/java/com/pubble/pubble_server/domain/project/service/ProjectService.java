package com.pubble.pubble_server.domain.project.service;

import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.dto.ProjectCreateRequest;
import com.pubble.pubble_server.domain.project.dto.ProjectResponse;
import com.pubble.pubble_server.domain.project.dto.ProjectUpdateRequest;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import com.pubble.pubble_server.domain.project.entity.ProjectRole;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import com.pubble.pubble_server.global.exception.CustomException;
import com.pubble.pubble_server.global.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final MemberRepository memberRepository;

    // 생성: 프로젝트 저장 + 만든 사람을 LEADER로 등록 (한 트랜잭션)
    @Transactional
    public ProjectResponse createProject(Long memberId, ProjectCreateRequest request) {
        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new CustomException(ErrorCode.MEMBER_NOT_FOUND));

        Project project = projectRepository.save(new Project(request.name(), request.description()));
        projectMemberRepository.save(new ProjectMember(project, member, ProjectRole.LEADER));

        return ProjectResponse.of(project, ProjectRole.LEADER);
    }

    // 목록 조회: 내가 속한 프로젝트만
    public List<ProjectResponse> getMyProjects(Long memberId) {
        return projectMemberRepository.findAllActiveByMemberId(memberId).stream()
                .map(pm -> ProjectResponse.of(pm.getProject(), pm.getRole()))
                .toList();
    }

    // 단건 조회: 프로젝트 멤버만 볼 수 있음
    public ProjectResponse getProject(Long memberId, Long projectId) {
        Project project = findActiveProject(projectId);
        ProjectMember projectMember = findProjectMember(projectId, memberId);

        return ProjectResponse.of(project, projectMember.getRole());
    }

    // 수정: LEADER만 가능
    @Transactional
    public ProjectResponse updateProject(Long memberId, Long projectId, ProjectUpdateRequest request) {
        Project project = findActiveProject(projectId);
        ProjectMember projectMember = findProjectMember(projectId, memberId);
        validateLeader(projectMember);

        project.update(request.name(), request.description()); // 더티 체킹으로 UPDATE
        projectRepository.flush(); // 응답에 바뀐 수정일(u_date)을 담으려고 바로 반영

        return ProjectResponse.of(project, projectMember.getRole());
    }

    // 삭제: LEADER만 가능, 소프트 삭제
    @Transactional
    public void deleteProject(Long memberId, Long projectId) {
        Project project = findActiveProject(projectId);
        ProjectMember projectMember = findProjectMember(projectId, memberId);
        validateLeader(projectMember);

        project.delete();
    }

    private Project findActiveProject(Long projectId) {
        return projectRepository.findByIdAndDeletedAtIsNull(projectId)
                .orElseThrow(() -> new CustomException(ErrorCode.PROJECT_NOT_FOUND));
    }

    private ProjectMember findProjectMember(Long projectId, Long memberId) {
        return projectMemberRepository.findById(new ProjectMemberId(projectId, memberId))
                .orElseThrow(() -> new CustomException(ErrorCode.PROJECT_ACCESS_DENIED));
    }

    private void validateLeader(ProjectMember projectMember) {
        if (!projectMember.isLeader()) {
            throw new CustomException(ErrorCode.NOT_PROJECT_LEADER);
        }
    }
}
