package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;

import java.time.LocalDateTime;

public record CreateMeetingResponse(
        Long meetingId,
        Long projectId,
        String title,
        Long hostMemberId,
        MeetingStatus status,
        LocalDateTime startedAt,
        AgendaResponse agenda
) {

    public static CreateMeetingResponse of(Meeting meeting, Long hostMemberId, Agenda agenda) {
        return new CreateMeetingResponse(
                meeting.getId(),
                meeting.getProject().getId(),
                meeting.getTitle(),
                hostMemberId,
                meeting.getStatus(),
                meeting.getCreatedAt(),
                AgendaResponse.from(agenda)
        );
    }

    public record AgendaResponse(Long agendaId, String title, AgendaStatus status, LocalDateTime startedAt) {

        static AgendaResponse from(Agenda agenda) {
            return new AgendaResponse(agenda.getId(), agenda.getTitle(), agenda.getStatus(), agenda.getCreatedAt());
        }
    }
}
