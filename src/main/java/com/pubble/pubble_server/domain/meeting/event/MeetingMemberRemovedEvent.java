package com.pubble.pubble_server.domain.meeting.event;

// 회원이 회의에서 빠짐 (나가기·내보내기). 회의 멤버 행을 실제로 삭제했을 때만 발행한다
public record MeetingMemberRemovedEvent(Long meetingId, Long memberId) {
}
