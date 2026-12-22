package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;

import java.time.LocalDateTime;
import java.util.List;

public record MeetingMembersResponse(Long meetingId, List<MemberItem> members) {

    // members는 조회한 순서(방장 먼저 → 추가된 순)를 그대로 유지한다
    public static MeetingMembersResponse of(Long meetingId, List<MeetingMember> meetingMembers, Long requesterId) {
        List<MemberItem> members = meetingMembers.stream()
                .map(meetingMember -> MemberItem.of(meetingMember, requesterId))
                .toList();
        return new MeetingMembersResponse(meetingId, members);
    }

    public record MemberItem(Long memberId, String name, MeetingRole role, boolean isMe, LocalDateTime addedAt) {

        static MemberItem of(MeetingMember meetingMember, Long requesterId) {
            return new MemberItem(
                    meetingMember.getMemberId(),
                    meetingMember.getMember().getName(),
                    meetingMember.getRole(),
                    meetingMember.getMemberId().equals(requesterId),
                    meetingMember.getCreatedAt()
            );
        }
    }
}
