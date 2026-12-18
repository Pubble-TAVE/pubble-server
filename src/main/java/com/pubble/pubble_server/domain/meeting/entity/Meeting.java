package com.pubble.pubble_server.domain.meeting.entity;

import com.pubble.pubble_server.domain.meeting.exception.MeetingAlreadyCompletedException;
import com.pubble.pubble_server.domain.project.entity.Project;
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

// 회의 (tb_meeting). 방장은 회의 멤버(mp_meeting_member)의 HOST 행으로 관리
@Entity
@Table(name = "tb_meeting")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Meeting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private MeetingStatus status;

    // 시작 시각 컬럼이 따로 없고 회의는 생성 즉시 시작하므로 생성 시각을 시작 시각으로 쓴다
    @Column(name = "c_date", nullable = false, columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    @Column(name = "u_date", columnDefinition = "DATETIME")
    private LocalDateTime updatedAt;

    @Column(name = "e_date", columnDefinition = "DATETIME")
    private LocalDateTime endedAt;

    @Column(name = "d_date", columnDefinition = "DATETIME")
    private LocalDateTime deletedAt;

    public static Meeting start(Project project, String title, LocalDateTime now) {
        Meeting meeting = new Meeting();
        meeting.project = project;
        meeting.title = title;
        meeting.status = MeetingStatus.IN_PROGRESS;
        meeting.createdAt = now;
        return meeting;
    }

    // 회의 이름 변경. 종료된 회의는 수정할 수 없다
    public void changeTitle(String title, LocalDateTime now) {
        if (isCompleted()) {
            throw new MeetingAlreadyCompletedException();
        }
        this.title = title;
        this.updatedAt = now;
    }

    // soft delete: 행은 남기고 삭제 시각만 기록
    public void delete(LocalDateTime now) {
        this.deletedAt = now;
    }

    public boolean isCompleted() {
        return status == MeetingStatus.COMPLETED;
    }
}
