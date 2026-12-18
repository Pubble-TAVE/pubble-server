package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MeetingMemberRepository extends JpaRepository<MeetingMember, MeetingMemberId> {

    // 회의 목록의 방장을 한 번에 조회 (N+1 방지)
    List<MeetingMember> findByIdMeetingIdInAndRole(Collection<Long> meetingIds, MeetingRole role);

    Optional<MeetingMember> findFirstByIdMeetingIdAndRole(Long meetingId, MeetingRole role);

    // 회의 멤버 목록: 회원 이름까지 한 번에 조회 (N+1 방지). 방장 먼저 → 추가된 순 → 회원 ID 순
    @Query("""
            select mm from MeetingMember mm
            join fetch mm.member
            where mm.id.meetingId = :meetingId
            order by case mm.role when com.pubble.pubble_server.domain.meeting.entity.MeetingRole.HOST then 0 else 1 end,
                     mm.createdAt, mm.id.memberId
            """)
    List<MeetingMember> findAllWithMemberByMeetingId(@Param("meetingId") Long meetingId);
}
