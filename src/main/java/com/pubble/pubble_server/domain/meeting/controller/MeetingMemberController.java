package com.pubble.pubble_server.domain.meeting.controller;

import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.service.MeetingMemberService;
import com.pubble.pubble_server.global.auth.CurrentMemberId;
import com.pubble.pubble_server.global.response.ApiResponse;
import com.pubble.pubble_server.global.response.SuccessCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// 회의 멤버 API. 인증(401)을 먼저 검사하도록 @CurrentMemberId를 첫 번째 파라미터로 둔다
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

    private <T> ResponseEntity<ApiResponse<T>> respond(SuccessCode successCode, T data) {
        return ResponseEntity.status(successCode.getStatus()).body(ApiResponse.success(successCode, data));
    }
}
