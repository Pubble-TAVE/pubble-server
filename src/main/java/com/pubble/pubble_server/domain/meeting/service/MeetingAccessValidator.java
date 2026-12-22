package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.exception.MeetingAccessDeniedException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostOnlyException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

// 회의 멤버·방장 권한 검사. 회의 존재 확인(MEETING_NOT_FOUND)은 호출 전에 끝낸다
// 회의 멤버 행(PK 조회 한 번)으로 멤버 여부와 역할을 함께 판단한다
@Component
@RequiredArgsConstructor
public class MeetingAccessValidator {

    private final MeetingMemberRepository meetingMemberRepository;

    // 회의 멤버가 아니면 403 MEETING_ACCESS_DENIED
    public MeetingMember validateMember(Long meetingId, Long memberId) {
        return meetingMemberRepository.findById(new MeetingMemberId(meetingId, memberId))
                .orElseThrow(MeetingAccessDeniedException::new);
    }

    // 회의 멤버가 아니면 MEETING_ACCESS_DENIED, 멤버지만 방장이 아니면 전달받은 MEETING_HOST_ONLY 예외
    // 예외를 호출부에서 받는 이유: 요청 종류(수정·삭제 등)마다 응답 메시지가 다르다
    public MeetingMember validateHost(Long meetingId, Long memberId, Supplier<MeetingHostOnlyException> hostOnlyException) {
        MeetingMember meetingMember = validateMember(meetingId, memberId);
        if (!meetingMember.isHost()) {
            throw hostOnlyException.get();
        }
        return meetingMember;
    }
}
