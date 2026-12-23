package com.pubble.pubble_server.domain.project.dto;

import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectRole;

import java.time.LocalDateTime;

public record ProjectResponse(
        Long projectId,
        String name,
        String description,
        ProjectRole myRole,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ProjectResponse of(Project project, ProjectRole myRole) {
        return new ProjectResponse(
                project.getId(),
                project.getName(),
                project.getDescription(),
                myRole,
                project.getCreatedAt(),
                project.getUpdatedAt()
        );
    }
}
