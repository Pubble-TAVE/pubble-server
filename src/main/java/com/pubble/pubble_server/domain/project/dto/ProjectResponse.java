package com.pubble.pubble_server.domain.project.dto;

import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberRole;

import java.time.LocalDateTime;

public record ProjectResponse(
        Long projectId,
        String name,
        String description,
        ProjectMemberRole myRole,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {

    public static ProjectResponse of(Project project, ProjectMemberRole myRole) {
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
