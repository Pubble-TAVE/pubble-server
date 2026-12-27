package com.pubble.pubble_server.domain.agenda.repository;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AgendaRepository extends JpaRepository<Agenda, Long> {

    // 회의 목록의 진행 중 안건을 한 번에 조회 (N+1 방지)
    List<Agenda> findByMeeting_IdInAndStatus(Collection<Long> meetingIds, AgendaStatus status);

    Optional<Agenda> findFirstByMeeting_IdAndStatusOrderByIdAsc(Long meetingId, AgendaStatus status);

    boolean existsByMeeting_IdAndStatus(Long meetingId, AgendaStatus status);
}
