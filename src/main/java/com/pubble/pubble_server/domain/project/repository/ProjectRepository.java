package com.pubble.pubble_server.domain.project.repository;

import com.pubble.pubble_server.domain.project.entity.Project;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ProjectRepository extends JpaRepository<Project, Long> {

    // 삭제되지 않은 프로젝트만 조회
    Optional<Project> findByIdAndDeletedAtIsNull(Long id);
}
