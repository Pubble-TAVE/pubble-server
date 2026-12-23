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

    // ERD에 타입이 없어 임시로 500자
    @Column(name = "description", length = 500)
    private String description;

    public static Project create(String name, LocalDateTime now) {
        return create(name, null, now);
    }

    public static Project create(String name, String description, LocalDateTime now) {
        Project project = new Project();
        project.name = name;
        project.description = description;
        project.createdAt = now;
        return project;
    }

    // 보낸 값(null 아님)만 수정
    public void update(String name, String description, LocalDateTime now) {
        if (name != null) {
            this.name = name;
        }
        if (description != null) {
            this.description = description;
        }
        this.updatedAt = now;
    }

    // soft delete: 삭제 시각만 기록
    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }
}
