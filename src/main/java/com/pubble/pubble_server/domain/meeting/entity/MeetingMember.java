package com.pubble.pubble_server.domain.meeting.entity;

import com.pubble.pubble_server.domain.member.entity.Member;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// 회의 멤버 (mp_meeting_member). role이 HOST인 행이 방장
// PK가 (meeting_id, member_id) 순서라 "내가 속한 회의" 조회(member_id 기준)를 위해 (member_id, meeting_id) 인덱스를 둔다
@Entity
@Table(name = "mp_meeting_member",
        indexes = @Index(name = "idx_meeting_member_member_id", columnList = "member_id, meeting_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MeetingMember {

    @EmbeddedId
    private MeetingMemberId id;

    @MapsId("meetingId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_id")
    private Meeting meeting;

    @MapsId("memberId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private Member member;

    // 임시: 메시지 엔티티가 아직 없어 ID 값만 매핑. 메시지 구현 시 연관관계로 변경 검토
    @Column(name = "last_read_message_id")
    private Long lastReadMessageId;

    @Column(name = "c_date", columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private MeetingRole role;

    public static MeetingMember host(Meeting meeting, Member member, LocalDateTime now) {
        return create(meeting, member, MeetingRole.HOST, now);
    }

    public static MeetingMember member(Meeting meeting, Member member, LocalDateTime now) {
        return create(meeting, member, MeetingRole.MEMBER, now);
    }

    private static MeetingMember create(Meeting meeting, Member member, MeetingRole role, LocalDateTime now) {
        MeetingMember meetingMember = new MeetingMember();
        meetingMember.id = new MeetingMemberId(meeting.getId(), member.getId());
        meetingMember.meeting = meeting;
        meetingMember.member = member;
        meetingMember.role = role;
        meetingMember.createdAt = now;
        return meetingMember;
    }

    public Long getMeetingId() {
        return id.getMeetingId();
    }

    public Long getMemberId() {
        return id.getMemberId();
    }

    public boolean isHost() {
        return role == MeetingRole.HOST;
    }
}
