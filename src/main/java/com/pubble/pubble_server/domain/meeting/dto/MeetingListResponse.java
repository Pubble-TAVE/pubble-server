package com.pubble.pubble_server.domain.meeting.dto;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingStatus;

import java.time.LocalDateTime;
import java.util.List;

public record MeetingListResponse(
        List<MeetingSummary> meetings,
        boolean hasNext,
        Long nextCursor
) {

    public record MeetingSummary(
            Long meetingId,
            String title,
            MeetingStatus status,
            Long hostMemberId,
            LocalDateTime startedAt,
            LocalDateTime endedAt,
            Long unreadCount,
            CurrentAgenda currentAgenda
    ) {

        // 임시: 메시지 기능 구현 전이라 unreadCount는 null. 메시지 구현 시 last_read_message_id 기준으로 계산
        public static MeetingSummary of(Meeting meeting, Long hostMemberId, Agenda currentAgenda) {
            return new MeetingSummary(
                    meeting.getId(),
                    meeting.getTitle(),
                    meeting.getStatus(),
                    hostMemberId,
                    meeting.getCreatedAt(),
                    meeting.getEndedAt(),
                    null,
                    currentAgenda == null ? null : CurrentAgenda.from(currentAgenda)
            );
        }
    }

    public record CurrentAgenda(Long agendaId, String title, AgendaStatus status) {

        static CurrentAgenda from(Agenda agenda) {
            return new CurrentAgenda(agenda.getId(), agenda.getTitle(), agenda.getStatus());
        }
    }
}
