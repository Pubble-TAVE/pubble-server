package com.pubble.pubble_server.domain.message.controller;

import com.pubble.pubble_server.domain.message.dto.ReadMessageRequest;
import com.pubble.pubble_server.domain.message.dto.SendMessageRequest;
import com.pubble.pubble_server.domain.message.service.MessageService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;

    // SEND /app/meetings/{meetingId}/messages
    @MessageMapping("/meetings/{meetingId}/messages")
    public void sendMessage(Principal principal, @DestinationVariable Long meetingId, @Valid @Payload SendMessageRequest request) {
        messageService.sendMessage(memberId(principal), meetingId, request);
    }

    // SEND /app/meetings/{meetingId}/read
    @MessageMapping("/meetings/{meetingId}/read")
    public void readMessage(Principal principal, @DestinationVariable Long meetingId, @Valid @Payload ReadMessageRequest request) {
        messageService.readMessage(memberId(principal), meetingId, request);
    }

    private Long memberId(Principal principal) {
        return Long.valueOf(principal.getName());
    }

}
