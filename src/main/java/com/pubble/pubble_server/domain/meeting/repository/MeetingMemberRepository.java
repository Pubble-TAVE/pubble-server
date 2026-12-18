package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MeetingMemberRepository extends JpaRepository<MeetingMember, MeetingMemberId> {

    // 회의 목록의 방장을 한 번에 조회 (N+1 방지)
    List<MeetingMember> findByIdMeetingIdInAndRole(Collection<Long> meetingIds, MeetingRole role);

    Optional<MeetingMember> findFirstByIdMeetingIdAndRole(Long meetingId, MeetingRole role);
}
