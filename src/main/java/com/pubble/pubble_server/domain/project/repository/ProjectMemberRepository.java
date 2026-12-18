package com.pubble.pubble_server.domain.project.repository;

import com.pubble.pubble_server.domain.project.entity.ProjectMember;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import org.springframework.data.jpa.repository.JpaRepository;

// 임시: 프로젝트 파트 병합 시 교체
public interface ProjectMemberRepository extends JpaRepository<ProjectMember, ProjectMemberId> {
}
