package com.pubble.pubble_server.domain.project.controller;

import com.pubble.pubble_server.domain.project.dto.ProjectCreateRequest;
import com.pubble.pubble_server.domain.project.dto.ProjectResponse;
import com.pubble.pubble_server.domain.project.dto.ProjectUpdateRequest;
import com.pubble.pubble_server.domain.project.service.ProjectService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// TODO: 로그인(JWT) 구현 후 X-Member-Id 헤더 대신 토큰에서 memberId 꺼내기
@Tag(name = "Project", description = "프로젝트 API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/projects")
public class ProjectController {

    private static final String MEMBER_ID_HEADER = "X-Member-Id";

    private final ProjectService projectService;

    @Operation(summary = "프로젝트 생성", description = "만든 사람이 LEADER로 등록됩니다.")
    @PostMapping
    public ResponseEntity<ProjectResponse> createProject(
            @Parameter(description = "임시 로그인 회원 ID") @RequestHeader(MEMBER_ID_HEADER) Long memberId,
            @Valid @RequestBody ProjectCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(projectService.createProject(memberId, request));
    }

    @Operation(summary = "내 프로젝트 목록 조회")
    @GetMapping
    public ResponseEntity<List<ProjectResponse>> getMyProjects(
            @Parameter(description = "임시 로그인 회원 ID") @RequestHeader(MEMBER_ID_HEADER) Long memberId) {
        return ResponseEntity.ok(projectService.getMyProjects(memberId));
    }

    @Operation(summary = "프로젝트 단건 조회")
    @GetMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> getProject(
            @Parameter(description = "임시 로그인 회원 ID") @RequestHeader(MEMBER_ID_HEADER) Long memberId,
            @PathVariable Long projectId) {
        return ResponseEntity.ok(projectService.getProject(memberId, projectId));
    }

    @Operation(summary = "프로젝트 수정", description = "LEADER만 수정할 수 있습니다.")
    @PutMapping("/{projectId}")
    public ResponseEntity<ProjectResponse> updateProject(
            @Parameter(description = "임시 로그인 회원 ID") @RequestHeader(MEMBER_ID_HEADER) Long memberId,
            @PathVariable Long projectId,
            @Valid @RequestBody ProjectUpdateRequest request) {
        return ResponseEntity.ok(projectService.updateProject(memberId, projectId, request));
    }

    @Operation(summary = "프로젝트 삭제", description = "LEADER만 삭제할 수 있습니다. (소프트 삭제)")
    @DeleteMapping("/{projectId}")
    public ResponseEntity<Void> deleteProject(
            @Parameter(description = "임시 로그인 회원 ID") @RequestHeader(MEMBER_ID_HEADER) Long memberId,
            @PathVariable Long projectId) {
        projectService.deleteProject(memberId, projectId);
        return ResponseEntity.noContent().build();
    }
}
