package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMemberId;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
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

    // 프로젝트의 삭제되지 않은 회의(종료된 회의 포함) 중 회원이 해당 역할로 속한 회의 ID. 락 순서가 엇갈리지 않도록 ID 오름차순
    @Query("""
            select mm.id.meetingId from MeetingMember mm
            join mm.meeting m
            where m.project.id = :projectId
              and mm.id.memberId = :memberId
              and mm.role = :role
              and m.deletedAt is null
            order by mm.id.meetingId
            """)
    List<Long> findActiveMeetingIdsInProject(@Param("projectId") Long projectId, @Param("memberId") Long memberId,
                                             @Param("role") MeetingRole role);

    // 회의 멤버(MEMBER) 추가. 이미 행이 있으면(동시 요청으로 PK가 겹친 경우 포함) 무시하고 0을 반환한다
    // 예외 없이 처리해 트랜잭션이 rollback-only가 되지 않게 한다. IGNORE는 다른 오류(FK 등)도 무시하므로 호출 전에 회의·회원을 검증한다
    @Modifying
    @Query(value = """
            insert ignore into mp_meeting_member (meeting_id, member_id, c_date, role)
            values (:meetingId, :memberId, :now, 'MEMBER')
            """, nativeQuery = true)
    int insertMemberIfAbsent(@Param("meetingId") Long meetingId, @Param("memberId") Long memberId,
                             @Param("now") LocalDateTime now);

    // 회의 멤버 행 삭제. 삭제된 행 수를 반환해 대상이 없었는지(동시에 이미 삭제된 경우 포함) 판단한다
    // role 조건을 함께 걸어 방장 행이 지워지지 않게 한다
    @Modifying(clearAutomatically = true)
    @Query("delete from MeetingMember mm where mm.id.meetingId = :meetingId and mm.id.memberId = :memberId and mm.role = :role")
    int deleteMember(@Param("meetingId") Long meetingId, @Param("memberId") Long memberId, @Param("role") MeetingRole role);


    // 읽음 위치를 앞으로만 옮긴다. 요청이 뒤바뀌어 도착하거나 여러 탭에서 겹쳐도 되돌아가지 않도록 DB에서 비교하며 수정한다
    @Modifying(clearAutomatically = true)
    @Query("""
                        update MeetingMember mm set mm.lastReadMessageId = :messageId
                        where mm.id.meetingId = :meetingId and mm.id.memberId = :memberId
                        and (mm.lastReadMessageId is null or mm.lastReadMessageId < :messageId)
            """)
    int advanceLastReadMessageId(@Param("meetingId") Long meetingId, @Param("memberId") Long memberId, @Param("messageId") Long messageId);

}
