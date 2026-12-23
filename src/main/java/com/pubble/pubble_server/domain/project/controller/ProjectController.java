package com.pubble.pubble_server.domain.project.controller;

import com.pubble.pubble_server.domain.project.dto.CreateProjectRequest;
import com.pubble.pubble_server.domain.project.dto.DeleteProjectResponse;
import com.pubble.pubble_server.domain.project.dto.ProjectResponse;
import com.pubble.pubble_server.domain.project.dto.UpdateProjectRequest;
import com.pubble.pubble_server.domain.project.service.ProjectService;
import com.pubble.pubble_server.global.auth.CurrentMemberId;
import com.pubble.pubble_server.global.response.ApiResponse;
import com.pubble.pubble_server.global.response.SuccessCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// 프로젝트 CRUD API. 인증(401)을 먼저 검사하도록 @CurrentMemberId를 첫 번째 파라미터로 둔다
@Tag(name = "Project", description = "프로젝트 API")
@RestController
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    @Operation(summary = "프로젝트 생성", description = "만든 사람이 리더(LEADER)로 등록된다")
    @PostMapping("/api/projects")
    public ResponseEntity<ApiResponse<ProjectResponse>> createProject(
            @CurrentMemberId Long memberId,
            @Valid @RequestBody CreateProjectRequest request) {
        return respond(SuccessCode.PROJECT_CREATE_SUCCESS, projectService.createProject(memberId, request));
    }

    @Operation(summary = "내 프로젝트 목록 조회", description = "내가 팀원인 프로젝트 목록 (최신순)")
    @GetMapping("/api/projects")
    public ResponseEntity<ApiResponse<List<ProjectResponse>>> getMyProjects(
            @CurrentMemberId Long memberId) {
        return respond(SuccessCode.PROJECT_LIST_READ_SUCCESS, projectService.getMyProjects(memberId));
    }

    @Operation(summary = "프로젝트 조회", description = "프로젝트 정보와 내 역할. 팀원만 조회 가능")
    @GetMapping("/api/projects/{projectId}")
    public ResponseEntity<ApiResponse<ProjectResponse>> getProject(
            @CurrentMemberId Long memberId,
            @PathVariable Long projectId) {
        return respond(SuccessCode.PROJECT_READ_SUCCESS, projectService.getProject(memberId, projectId));
    }

    @Operation(summary = "프로젝트 수정", description = "리더가 이름·설명을 수정한다. 보낸 필드만 수정")
    @PatchMapping("/api/projects/{projectId}")
    public ResponseEntity<ApiResponse<ProjectResponse>> updateProject(
            @CurrentMemberId Long memberId,
            @PathVariable Long projectId,
            @Valid @RequestBody UpdateProjectRequest request) {
        return respond(SuccessCode.PROJECT_UPDATE_SUCCESS, projectService.updateProject(memberId, projectId, request));
    }

    @Operation(summary = "프로젝트 삭제", description = "리더만 삭제 가능 (soft delete)")
    @DeleteMapping("/api/projects/{projectId}")
    public ResponseEntity<ApiResponse<DeleteProjectResponse>> deleteProject(
            @CurrentMemberId Long memberId,
            @PathVariable Long projectId) {
        return respond(SuccessCode.PROJECT_DELETE_SUCCESS, projectService.deleteProject(memberId, projectId));
    }

    private <T> ResponseEntity<ApiResponse<T>> respond(SuccessCode successCode, T data) {
        return ResponseEntity.status(successCode.getStatus()).body(ApiResponse.success(successCode, data));
    }
}
