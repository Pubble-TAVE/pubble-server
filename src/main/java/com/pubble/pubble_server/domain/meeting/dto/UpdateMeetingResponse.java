package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;

import java.time.LocalDateTime;

public record UpdateMeetingResponse(
        Long meetingId,
        Long projectId,
        String title,
        MeetingStatus status,
        Long hostMemberId,
        LocalDateTime startedAt,
        LocalDateTime updatedAt
) {

    public static UpdateMeetingResponse of(Meeting meeting, Long hostMemberId) {
        return new UpdateMeetingResponse(
                meeting.getId(),
                meeting.getProject().getId(),
                meeting.getTitle(),
                meeting.getStatus(),
                hostMemberId,
                meeting.getCreatedAt(),
                meeting.getUpdatedAt()
        );
    }
}
