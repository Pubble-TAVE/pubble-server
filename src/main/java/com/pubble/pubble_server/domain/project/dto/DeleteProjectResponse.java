package com.pubble.pubble_server.domain.project.dto;

import com.pubble.pubble_server.domain.project.entity.Project;

import java.time.LocalDateTime;

public record DeleteProjectResponse(Long projectId, LocalDateTime deletedAt) {

    public static DeleteProjectResponse from(Project project) {
        return new DeleteProjectResponse(project.getId(), project.getDeletedAt());
    }
}
