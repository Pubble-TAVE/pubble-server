package com.pubble.pubble_server.domain.project.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// 프로젝트 (tb_project)
// 임시: 프로젝트 파트 병합 전 최소 매핑. 병합 시 프로젝트 파트 엔티티로 교체
@Entity
@Table(name = "tb_project")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Project {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "c_date", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    @Column(name = "u_date", columnDefinition = "DATETIME")
    private LocalDateTime updatedAt;

    @Column(name = "d_date", columnDefinition = "DATETIME")
    private LocalDateTime deletedAt;

    @Column(name = "description")
    private String description;

    // 임시: 프로젝트 생성 구현 전 테스트 데이터 생성용
    public static Project create(String name, LocalDateTime now) {
        Project project = new Project();
        project.name = name;
        project.createdAt = now;
        return project;
    }

    // 임시: 프로젝트 삭제 구현 전 테스트 데이터 생성용
    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }
}
