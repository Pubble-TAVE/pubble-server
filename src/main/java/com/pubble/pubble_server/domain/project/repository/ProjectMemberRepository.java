package com.pubble.pubble_server.domain.project.repository;

import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

// 임시: 프로젝트 파트 병합 시 교체
public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMemberId> {

    // 프로젝트 팀원 회원 ID 전체 (회의 멤버 지정·검증용)
    @Query("select pm.id.memberId from ProjectMember pm where pm.id.projectId = :projectId order by pm.id.memberId")
    List<Long> findMemberIdsByProjectId(@Param("projectId") Long projectId);
}
