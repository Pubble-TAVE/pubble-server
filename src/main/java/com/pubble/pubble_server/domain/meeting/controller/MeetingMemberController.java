package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersRequest;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// 회의 멤버 API. 인증(401)을 먼저 검사하도록 @CurrentMemberId를 첫 번째 파라미터로 둔다
// /members/me는 경로 변수보다 고정 경로가 우선이라 /members/{memberId}와 겹치지 않는다
@Tag(name = "MeetingMember", description = "회의 멤버 API")
@RestController
@RequiredArgsConstructor
public class MeetingMemberController {

    private final MeetingMemberService meetingMemberService;

    @Operation(summary = "회의 멤버 목록 조회", description = "방장 먼저, 이후 추가된 순. 본인은 isMe=true")
    @GetMapping("/api/meetings/{meetingId}/members")
    public ResponseEntity<ApiResponse<MeetingMembersResponse>> getMeetingMembers(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId) {
        return respond(SuccessCode.MEETING_MEMBER_LIST_READ_SUCCESS, meetingMemberService.getMeetingMembers(memberId, meetingId));
    }

    @Operation(summary = "회의 멤버 추가", description = "방장이 프로젝트 팀원을 회의 멤버로 바로 추가한다. 이미 멤버인 회원은 alreadyMemberIds로 돌려준다")
    @PostMapping("/api/meetings/{meetingId}/members")
    public ResponseEntity<ApiResponse<AddMeetingMembersResponse>> addMeetingMembers(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId,
            @Valid @RequestBody AddMeetingMembersRequest request) {
        return respond(SuccessCode.MEETING_MEMBER_ADD_SUCCESS, meetingMemberService.addMeetingMembers(memberId, meetingId, request));
    }

    @Operation(summary = "회의 나가기", description = "회의 멤버가 회의에서 나간다. 방장은 나갈 수 없다")
    @DeleteMapping("/api/meetings/{meetingId}/members/me")
    public ResponseEntity<Void> leaveMeeting(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId) {
        meetingMemberService.leaveMeeting(memberId, meetingId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "회의 멤버 내보내기", description = "방장이 회의 멤버를 내보낸다. 방장 자신은 내보낼 수 없다")
    @DeleteMapping("/api/meetings/{meetingId}/members/{memberId}")
    public ResponseEntity<Void> removeMeetingMember(
            @CurrentMemberId Long memberId,
            @PathVariable Long meetingId,
            @PathVariable("memberId") Long targetMemberId) {
        meetingMemberService.removeMeetingMember(memberId, meetingId, targetMemberId);
        return ResponseEntity.noContent().build();
    }

    private <T> ResponseEntity<ApiResponse<T>> respond(SuccessCode successCode, T data) {
        return ResponseEntity.status(successCode.getStatus()).body(ApiResponse.success(successCode, data));
    }
}
