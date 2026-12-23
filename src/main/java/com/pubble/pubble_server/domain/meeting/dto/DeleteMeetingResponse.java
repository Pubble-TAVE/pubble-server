package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;

import java.time.LocalDateTime;

public record DeleteMeetingResponse(Long meetingId, LocalDateTime deletedAt) {

    public static DeleteMeetingResponse from(Meeting meeting) {
        return new DeleteMeetingResponse(meeting.getId(), meeting.getDeletedAt());
    }
}
