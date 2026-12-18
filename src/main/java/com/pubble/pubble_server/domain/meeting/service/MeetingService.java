package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.entity.Project;
import com.pubble.pubble_server.domain.project.entity.ProjectMemberId;
import com.pubble.pubble_server.domain.project.exception.ProjectAccessDeniedException;
import com.pubble.pubble_server.domain.project.exception.ProjectNotFoundException;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

// 회의 생성·조회·수정·삭제
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeetingService {

    private final ProjectRepository projectRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final MemberRepository memberRepository;
    private final MeetingRepository meetingRepository;
    private final MeetingMemberRepository meetingMemberRepository;
    private final AgendaRepository agendaRepository;

    // 회의 생성: 프로젝트 확인 → 멤버 확인 → 회의·방장·첫 안건을 한 트랜잭션으로 저장
    @Transactional
    public CreateMeetingResponse createMeeting(Long memberId, Long projectId, CreateMeetingRequest request) {
        Project project = findActiveProject(projectId);
        validateProjectMember(projectId, memberId);

        LocalDateTime now = now();
        Meeting meeting = meetingRepository.save(Meeting.start(project, request.title(), now));
        Member host = memberRepository.getReferenceById(memberId);
        meetingMemberRepository.save(MeetingMember.host(meeting, host, now));
        Agenda agenda = agendaRepository.save(Agenda.startFirst(meeting, request.agenda().title(), now));

        return CreateMeetingResponse.of(meeting, memberId, agenda);
    }

    private Project findActiveProject(Long projectId) {
        return projectRepository.findByIdAndDeletedAtIsNull(projectId)
                .orElseThrow(ProjectNotFoundException::new);
    }

    private void validateProjectMember(Long projectId, Long memberId) {
        if (!isProjectMember(projectId, memberId)) {
            throw new ProjectAccessDeniedException();
        }
    }

    private boolean isProjectMember(Long projectId, Long memberId) {
        return projectMemberRepository.existsById(new ProjectMemberId(projectId, memberId));
    }

    // DB 컬럼이 초 단위 DATETIME이라 앱에서도 초 단위로 맞춘다 (MySQL 반올림으로 응답과 저장값이 어긋나는 것 방지)
    private LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
