package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 회의 멤버 목록·추가·내보내기·나가기. 회의 상태(진행 중·종료)는 확인하지 않는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeetingMemberService {

    private final MeetingRepository meetingRepository;
    private final MeetingMemberRepository meetingMemberRepository;
    private final MeetingAccessValidator meetingAccessValidator;

    // 회의 멤버 목록: 회의 확인 → 회의 멤버 확인 → 회원 이름과 함께 한 번에 조회
    public MeetingMembersResponse getMeetingMembers(Long memberId, Long meetingId) {
        findActiveMeeting(meetingId);
        meetingAccessValidator.validateMember(meetingId, memberId);

        return MeetingMembersResponse.of(meetingId, meetingMemberRepository.findAllWithMemberByMeetingId(meetingId), memberId);
    }

    private Meeting findActiveMeeting(Long meetingId) {
        return meetingRepository.findByIdAndDeletedAtIsNull(meetingId)
                .orElseThrow(MeetingNotFoundException::new);
    }
}
