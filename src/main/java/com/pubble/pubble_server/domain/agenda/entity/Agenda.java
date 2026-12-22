package com.pubble.pubble_server.domain.agenda.entity;

import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// 안건 (tb_agenda)
@Entity
@Table(name = "tb_agenda")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agenda {

    private static final int FIRST_SORT_ORDER = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "meeting_id", nullable = false)
    private Meeting meeting;

    @Column(name = "title", nullable = false, length = 100)
    private String title;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private AgendaStatus status;

    // 시작 시각 컬럼이 따로 없어 생성 시각을 시작 시각으로 쓴다
    @Column(name = "c_date", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    // 임시: 사용처(AI 진행 상태) 미구현. ERD 스키마를 맞추기 위해 매핑만 둔다
    @Column(name = "state", columnDefinition = "JSON")
    private String state;

    // 회의 생성과 함께 만드는 첫 안건. 바로 진행 중으로 시작한다
    public static Agenda startFirst(Meeting meeting, String title, LocalDateTime now) {
        Agenda agenda = new Agenda();
        agenda.meeting = meeting;
        agenda.title = title;
        agenda.sortOrder = FIRST_SORT_ORDER;
        agenda.status = AgendaStatus.IN_PROGRESS;
        agenda.createdAt = now;
        return agenda;
    }

    public Long getMeetingId() {
        return meeting.getId();
    }
}
