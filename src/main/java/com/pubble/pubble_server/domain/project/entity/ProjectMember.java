package com.pubble.pubble_server.domain.project.entity;

import com.pubble.pubble_server.domain.member.entity.Member;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

// 프로젝트 멤버 (mp_project_member)
@Entity
@Table(name = "mp_project_member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProjectMember {

    @EmbeddedId
    private ProjectMemberId id;

    @MapsId("projectId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "project_id")
    private Project project;

    @MapsId("memberId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "member_id")
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false)
    private ProjectMemberRole role;

    @Column(name = "c_date", columnDefinition = "DATETIME")
    private LocalDateTime createdAt;

    // project, member 둘 다 id가 있는(저장된) 상태여야 함
    public static ProjectMember create(Project project, Member member, ProjectMemberRole role, LocalDateTime now) {
        ProjectMember projectMember = new ProjectMember();
        projectMember.id = new ProjectMemberId(project.getId(), member.getId());
        projectMember.project = project;
        projectMember.member = member;
        projectMember.role = role;
        projectMember.createdAt = now;
        return projectMember;
    }

    public boolean isLeader() {
        return this.role == ProjectMemberRole.LEADER;
    }
}
