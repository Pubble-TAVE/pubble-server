package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;

import java.time.LocalDateTime;
import java.util.List;

// 회의 멤버 추가 결과: 새로 추가된 멤버와 이미 멤버여서 건너뛴 회원 ID
public record AddMeetingMembersResponse(
        Long meetingId,
        List<AddedMember> addedMembers,
        List<Long> alreadyMemberIds
) {

    public record AddedMember(Long memberId, String name, MeetingRole role, LocalDateTime addedAt) {
    }
}
