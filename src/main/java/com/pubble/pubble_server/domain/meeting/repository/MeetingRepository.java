package com.pubble.pubble_server.domain.meeting.repository;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MeetingRepository extends JpaRepository<Meeting, Long> {

    Optional<Meeting> findByIdAndDeletedAtIsNull(Long id);
}
