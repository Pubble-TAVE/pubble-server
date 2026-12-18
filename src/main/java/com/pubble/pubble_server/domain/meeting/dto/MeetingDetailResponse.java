package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;

import java.time.LocalDateTime;

public record MeetingDetailResponse(
        Long meetingId,
        Long projectId,
        String title,
        MeetingStatus status,
        Long hostMemberId,
        Long lastReadMessageId,
        LocalDateTime startedAt,
        LocalDateTime endedAt,
        MeetingRole myRole,
        CurrentAgenda currentAgenda
) {

    public static MeetingDetailResponse of(Meeting meeting, Long hostMemberId, Long lastReadMessageId,
                                           MeetingRole myRole, Agenda currentAgenda) {
        return new MeetingDetailResponse(
                meeting.getId(),
                meeting.getProject().getId(),
                meeting.getTitle(),
                meeting.getStatus(),
                hostMemberId,
                lastReadMessageId,
                meeting.getCreatedAt(),
                meeting.getEndedAt(),
                myRole,
                currentAgenda == null ? null : CurrentAgenda.from(currentAgenda)
        );
    }

    public record CurrentAgenda(Long agendaId, String title, AgendaStatus status, LocalDateTime startedAt) {

        static CurrentAgenda from(Agenda agenda) {
            return new CurrentAgenda(agenda.getId(), agenda.getTitle(), agenda.getStatus(), agenda.getCreatedAt());
        }
    }
}
