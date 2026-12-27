package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;

import java.time.LocalDateTime;

public record EndMeetingResponse(Long meetingId, MeetingStatus status, LocalDateTime endedAt) {

    public static EndMeetingResponse from(Meeting meeting) {
        return new EndMeetingResponse(meeting.getId(), meeting.getStatus(), meeting.getEndedAt());
    }
}
