package com.pubble.pubble_server.domain.project.repository;

import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMemberId> {

    // 프로젝트 팀원 회원 ID 전체 (회의 멤버 지정·검증용)
    @Query("select pm.id.memberId from ProjectMember pm where pm.id.projectId = :projectId order by pm.id.memberId")
    List<Long> findMemberIdsByProjectId(@Param("projectId") Long projectId);

    // 내가 속한 프로젝트 목록 (삭제된 프로젝트 제외, 최신순). join fetch로 N+1 방지
    @Query("""
            select pm from ProjectMember pm
            join fetch pm.project p
            where pm.id.memberId = :memberId
              and p.deletedAt is null
            order by p.createdAt desc, p.id desc
            """)
    List<ProjectMember> findAllActiveByMemberId(@Param("memberId") Long memberId);
}
