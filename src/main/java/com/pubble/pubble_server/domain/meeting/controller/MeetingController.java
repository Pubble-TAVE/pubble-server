package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.DeleteMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.EndMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingDetailResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingListResponse;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.service.MeetingService;
import com.pubble.pubble_server.global.auth.CurrentMemberId;
import com.pubble.pubble_server.global.response.ApiResponse;
import com.pubble.pubble_server.global.response.SuccessCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// 회의 CRUD API. 인증(401)을 먼저 검사하도록 @CurrentMemberId를 첫 번째 파라미터로 둔다
@Tag(name = "Meeting", description = "회의 API")
@RestController
@RequiredArgsConstructor
public class MeetingController {

    private final MeetingService meetingService;

    @Operation(summary = "회의 생성", description = "회의와 첫 안건을 함께 만들고 바로 시작한다. 만든 사람이 방장")
    @PostMapping("/api/projects/{projectId}/meetings")
    public ResponseEntity<ApiResponse<CreateMeetingResponse>> createMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long projectId,
            @Valid @RequestBody CreateMeetingRequest request) {
        return respond(SuccessCode.MEETING_CREATE_SUCCESS, meetingService.createMeeting(memberId, projectId, request));
    }

    @Operation(summary = "회의 목록 조회", description = "프로젝트의 회의 목록 (진행 중 안건 포함, 최신순, 커서 페이지네이션)")
    @GetMapping("/api/projects/{projectId}/meetings")
    public ResponseEntity<ApiResponse<MeetingListResponse>> getMeetings(
            @CurrentMemberId Long memberId,
            @PathVariable Long projectId,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return respond(SuccessCode.MEETING_LIST_READ_SUCCESS, meetingService.getMeetings(memberId, projectId, cursor, size));
    }

    @Operation(summary = "회의 조회", description = "회의 입장: 회의 정보, 진행 중 안건, 내 역할")
    @GetMapping("/api/meetings/{meetingId}")
    public ResponseEntity<ApiResponse<MeetingDetailResponse>> getMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId) {
        return respond(SuccessCode.MEETING_READ_SUCCESS, meetingService.getMeeting(memberId, meetingId));
    }

    @Operation(summary = "회의 수정", description = "방장이 회의 이름을 수정한다. 종료된 회의는 수정 불가")
    @PatchMapping("/api/meetings/{meetingId}")
    public ResponseEntity<ApiResponse<UpdateMeetingResponse>> updateMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId,
            @Valid @RequestBody UpdateMeetingRequest request) {
        return respond(SuccessCode.MEETING_UPDATE_SUCCESS, meetingService.updateMeeting(memberId, meetingId, request));
    }

    @Operation(summary = "회의 종료", description = "방장이 회의를 종료한다. 진행 중인 안건이 있으면 종료 불가")
    @PostMapping("/api/meetings/{meetingId}/end")
    public ResponseEntity<ApiResponse<EndMeetingResponse>> endMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId) {
        return respond(SuccessCode.MEETING_END_SUCCESS, meetingService.endMeeting(memberId, meetingId));
    }

    @Operation(summary = "회의 삭제", description = "방장이 회의를 삭제한다 (soft delete)")
    @DeleteMapping("/api/meetings/{meetingId}")
    public ResponseEntity<ApiResponse<DeleteMeetingResponse>> deleteMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId) {
        return respond(SuccessCode.MEETING_DELETE_SUCCESS, meetingService.deleteMeeting(memberId, meetingId));
    }

    private <T> ResponseEntity<ApiResponse<T>> respond(SuccessCode successCode, T data) {
        return ResponseEntity.status(successCode.getStatus()).body(ApiResponse.success(successCode, data));
    }
}
