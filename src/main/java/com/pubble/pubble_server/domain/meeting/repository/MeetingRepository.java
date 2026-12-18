package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MeetingRepository extends JpaRepository<Meeting, Long> {

    Optional<Meeting> findByIdAndDeletedAtIsNull(Long id);

    // 프로젝트에서 내가 회의 멤버인 삭제되지 않은 회의를 최신순으로, cursor보다 작은 ID만 조회 (cursor가 null이면 처음부터)
    // 회의 멤버 PK가 (meeting_id, member_id)라 조인해도 회의가 중복되지 않는다
    @Query("""
            select m from Meeting m
            join MeetingMember mm on mm.meeting = m
            where m.project.id = :projectId
              and mm.id.memberId = :memberId
              and m.deletedAt is null
              and (:cursor is null or m.id < :cursor)
            order by m.id desc
            """)
    List<Meeting> findMeetingPage(@Param("projectId") Long projectId, @Param("memberId") Long memberId,
                                  @Param("cursor") Long cursor, Pageable pageable);
}
