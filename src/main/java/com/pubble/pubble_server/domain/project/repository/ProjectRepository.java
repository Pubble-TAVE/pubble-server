package com.pubble.pubble_server.domain.project.repository;

import com.pubble.pubble_server.domain.project.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

// 임시: 프로젝트 파트 병합 시 교체
public interface ProjectRepository extends JpaRepository<Project, Long> {

    Optional<Project> findByIdAndDeletedAtIsNull(Long id);
}
