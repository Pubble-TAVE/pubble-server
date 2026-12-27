package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.agenda.entity.Agenda;
import com.pubble.pubble_server.domain.agenda.entity.AgendaStatus;
import com.pubble.pubble_server.domain.agenda.repository.AgendaRepository;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.CreateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.DeleteMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.EndMeetingResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingDetailResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingListResponse;
import com.pubble.pubble_server.domain.meeting.dto.MeetingListResponse.MeetingSummary;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingRequest;
import com.pubble.pubble_server.domain.meeting.dto.UpdateMeetingResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostOnlyException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.exception.NotProjectMemberIncludedException;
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
import com.pubble.pubble_server.global.exception.NoFieldsToUpdateException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

// 회의 생성·조회·수정·종료·삭제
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
    private final MeetingAccessValidator meetingAccessValidator;

    // 회의 생성: 프로젝트 확인 → 멤버 확인 → 회의 멤버 결정·검증 → 회의·방장·멤버·첫 안건을 한 트랜잭션으로 저장
    // 회의 멤버 검증을 저장보다 먼저 해서, 팀원이 아닌 회원이 있으면 아무것도 저장하지 않는다
    @Transactional
    public CreateMeetingResponse createMeeting(Long memberId, Long projectId, CreateMeetingRequest request) {
        Project project = findActiveProject(projectId);
        validateProjectMember(projectId, memberId);
        List<Long> participantIds = resolveParticipantIds(projectId, memberId, request.memberIds());

        LocalDateTime now = now();
        Meeting meeting = meetingRepository.save(Meeting.start(project, request.title(), now));
        Member host = memberRepository.getReferenceById(memberId);
        meetingMemberRepository.save(MeetingMember.host(meeting, host, now));
        meetingMemberRepository.saveAll(participantIds.stream()
                .map(id -> MeetingMember.member(meeting, memberRepository.getReferenceById(id), now))
                .toList());
        Agenda agenda = agendaRepository.save(Agenda.startFirst(meeting, request.agenda().title(), now));

        return CreateMeetingResponse.of(meeting, memberId, participantIds.size() + 1, agenda);
    }

    // 회의 목록(내가 회의 멤버인 회의만): size+1개를 조회해 다음 페이지 여부를 판단하고, 방장·진행 중 안건은 한 번에 모아 조회
    public MeetingListResponse getMeetings(Long memberId, Long projectId, Long cursor, int size) {
        findActiveProject(projectId);
        validateProjectMember(projectId, memberId);

        List<Meeting> fetched = meetingRepository.findMeetingPage(projectId, memberId, cursor, PageRequest.of(0, size + 1));
        boolean hasNext = fetched.size() > size;
        List<Meeting> meetings = hasNext ? fetched.subList(0, size) : fetched;
        if (meetings.isEmpty()) {
            return new MeetingListResponse(List.of(), false, null);
        }

        List<Long> meetingIds = meetings.stream().map(Meeting::getId).toList();
        Map<Long, Agenda> currentAgendas = agendaRepository.findByMeeting_IdInAndStatus(meetingIds, AgendaStatus.IN_PROGRESS)
                .stream()
                .collect(Collectors.toMap(Agenda::getMeetingId, Function.identity(), (first, second) -> first));
        Map<Long, Long> hostIds = meetingMemberRepository.findByIdMeetingIdInAndRole(meetingIds, MeetingRole.HOST)
                .stream()
                .collect(Collectors.toMap(MeetingMember::getMeetingId, MeetingMember::getMemberId, (first, second) -> first));

        List<MeetingSummary> summaries = meetings.stream()
                .map(meeting -> MeetingSummary.of(meeting, hostIds.get(meeting.getId()), currentAgendas.get(meeting.getId())))
                .toList();
        Long nextCursor = hasNext ? meetings.get(meetings.size() - 1).getId() : null;
        return new MeetingListResponse(summaries, hasNext, nextCursor);
    }

    // 회의 조회(입장): 회의를 먼저 찾은 뒤 회의 멤버인지 확인. 같은 프로젝트 팀원이어도 회의 멤버가 아니면 볼 수 없다
    public MeetingDetailResponse getMeeting(Long memberId, Long meetingId) {
        Meeting meeting = findActiveMeeting(meetingId);
        MeetingMember me = meetingAccessValidator.validateMember(meetingId, memberId);

        Long hostMemberId = meetingMemberRepository.findFirstByIdMeetingIdAndRole(meetingId, MeetingRole.HOST)
                .map(MeetingMember::getMemberId)
                .orElse(null);
        Agenda currentAgenda = agendaRepository.findFirstByMeeting_IdAndStatusOrderByIdAsc(meetingId, AgendaStatus.IN_PROGRESS)
                .orElse(null);

        return MeetingDetailResponse.of(meeting, hostMemberId, me.getLastReadMessageId(), me.getRole(), currentAgenda);
    }

    // 회의 수정: 수정할 필드 확인 → 회의 확인 → 방장 확인 → (엔티티에서) 종료 여부 확인 후 변경
    @Transactional
    public UpdateMeetingResponse updateMeeting(Long memberId, Long meetingId, UpdateMeetingRequest request) {
        if (request.hasNoFields()) {
            throw new NoFieldsToUpdateException();
        }
        Meeting meeting = findActiveMeetingForUpdate(meetingId);
        meetingAccessValidator.validateHost(meetingId, memberId, MeetingHostOnlyException::forUpdate);

        meeting.changeTitle(request.title(), now());
        return UpdateMeetingResponse.of(meeting, memberId);
    }

    // 회의 종료: 회의를 잠그고 조회 → 방장 확인 → 진행 중인 안건 확인 → (엔티티에서) 종료 가능 여부 확인 후 종료
    @Transactional
    public EndMeetingResponse endMeeting(Long memberId, Long meetingId) {
        Meeting meeting = findActiveMeetingForUpdate(meetingId);
        meetingAccessValidator.validateHost(meetingId, memberId, MeetingHostOnlyException::forEnd);

        boolean hasActiveAgenda = agendaRepository.existsByMeeting_IdAndStatus(meetingId, AgendaStatus.IN_PROGRESS);
        meeting.end(hasActiveAgenda, now());
        return EndMeetingResponse.from(meeting);
    }

    // 회의 삭제(soft delete): 삭제 시각만 기록하고, 이후 조회에서 삭제된 회의는 제외된다
    @Transactional
    public DeleteMeetingResponse deleteMeeting(Long memberId, Long meetingId) {
        Meeting meeting = findActiveMeetingForUpdate(meetingId);
        meetingAccessValidator.validateHost(meetingId, memberId, MeetingHostOnlyException::forDelete);

        meeting.delete(now());
        return DeleteMeetingResponse.from(meeting);
    }

    // 방장 외 회의 멤버(MEMBER) 결정: memberIds를 생략하면 프로젝트 팀원 전원, 있으면 중복 제거
    // 요청자는 방장으로 따로 저장하므로 뺀다. 팀원이 아닌 ID가 하나라도 있으면 NOT_PROJECT_MEMBER_INCLUDED
    private List<Long> resolveParticipantIds(Long projectId, Long requesterId, List<Long> memberIds) {
        List<Long> projectMemberIds = projectMemberRepository.findMemberIdsByProjectId(projectId);
        List<Long> candidates = memberIds == null ? projectMemberIds : memberIds.stream().distinct().toList();

        Set<Long> projectMemberIdSet = new HashSet<>(projectMemberIds);
        List<Long> invalidMemberIds = candidates.stream()
                .filter(id -> !projectMemberIdSet.contains(id))
                .toList();
        if (!invalidMemberIds.isEmpty()) {
            throw new NotProjectMemberIncludedException(invalidMemberIds);
        }
        return candidates.stream()
                .filter(id -> !id.equals(requesterId))
                .toList();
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

    private Meeting findActiveMeeting(Long meetingId) {
        return meetingRepository.findByIdAndDeletedAtIsNull(meetingId)
                .orElseThrow(MeetingNotFoundException::new);
    }

    // 종료·수정·삭제가 겹쳐 종료 상태가 덮어써지지 않도록 회의 행을 잠근다
    // 잠금을 기다린 뒤 최신 데이터를 읽도록 트랜잭션의 첫 조회로 호출한다
    private Meeting findActiveMeetingForUpdate(Long meetingId) {
        return meetingRepository.findActiveByIdForUpdate(meetingId)
                .orElseThrow(MeetingNotFoundException::new);
    }

    // DB 컬럼이 초 단위 DATETIME이라 앱에서도 초 단위로 맞춘다 (MySQL 반올림으로 응답과 저장값이 어긋나는 것 방지)
    private LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
