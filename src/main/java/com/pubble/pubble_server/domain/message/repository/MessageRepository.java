package com.pubble.pubble_server.domain.message.repository;

import com.pubble.pubble_server.domain.message.entity.Message;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MessageRepository extends JpaRepository<Message, Long> {
    // 중복 확인
    boolean existsByMeeting_IdAndSender_IdAndClientMessageId(Long meetingId, Long senderId, String clientMessageId);

    //답장 대상
    Optional<Message> findByIdAndMeeting_Id(Long id, Long meetingId);

    // 읽음 확인
    boolean existsByIdAndMeeting_Id(Long id, Long meetingId);
}
