package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MeetingRepository extends JpaRepository<Meeting, Long> {

    Optional<Meeting> findByIdAndDeletedAtIsNull(Long id);

    // 상태를 바꾸는 작업(종료·수정·삭제)용 쓰기 잠금 조회. 먼저 잠근 트랜잭션이 끝날 때까지 기다린다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meeting m where m.id = :id and m.deletedAt is null")
    Optional<Meeting> findActiveByIdForUpdate(@Param("id") Long id);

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
