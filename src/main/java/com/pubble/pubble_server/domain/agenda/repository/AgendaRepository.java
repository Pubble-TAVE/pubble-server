package com.pubble.pubble_server.domain.agenda.repository;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgendaRepository extends JpaRepository<Agenda, Long> {
}
