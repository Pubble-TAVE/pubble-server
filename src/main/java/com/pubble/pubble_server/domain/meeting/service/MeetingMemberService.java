package com.pubble.pubble_server.domain.meeting.service;

import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersRequest;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.dto.AddMeetingMembersResponse.AddedMember;
import com.pubble.pubble_server.domain.meeting.dto.MeetingMembersResponse;
import com.pubble.pubble_server.domain.meeting.entity.Meeting;
import com.pubble.pubble_server.domain.meeting.entity.MeetingMember;
import com.pubble.pubble_server.domain.meeting.entity.MeetingRole;
import com.pubble.pubble_server.domain.meeting.event.MeetingMemberRemovedEvent;
import com.pubble.pubble_server.domain.meeting.exception.MeetingAccessDeniedException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostCannotBeRemovedException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostCannotLeaveException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingHostOnlyException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingMemberNotFoundException;
import com.pubble.pubble_server.domain.meeting.exception.MeetingNotFoundException;
import com.pubble.pubble_server.domain.meeting.exception.NotProjectMemberIncludedException;
import com.pubble.pubble_server.domain.meeting.repository.MeetingMemberRepository;
import com.pubble.pubble_server.domain.meeting.repository.MeetingRepository;
import com.pubble.pubble_server.domain.member.entity.Member;
import com.pubble.pubble_server.domain.member.repository.MemberRepository;
import com.pubble.pubble_server.domain.project.repository.ProjectMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

// 회의 멤버 목록·추가·내보내기·나가기. 회의 상태(진행 중·종료)는 확인하지 않는다
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MeetingMemberService {

    private final MeetingRepository meetingRepository;
    private final MeetingMemberRepository meetingMemberRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final MemberRepository memberRepository;
    private final MeetingAccessValidator meetingAccessValidator;
    private final ApplicationEventPublisher eventPublisher;

    // 회의 멤버 목록: 회의 확인 → 회의 멤버 확인 → 회원 이름과 함께 한 번에 조회
    public MeetingMembersResponse getMeetingMembers(Long memberId, Long meetingId) {
        findActiveMeeting(meetingId);
        meetingAccessValidator.validateMember(meetingId, memberId);

        return MeetingMembersResponse.of(meetingId, meetingMemberRepository.findAllWithMemberByMeetingId(meetingId), memberId);
    }

    // 회의 멤버 추가: 회의 확인 → 방장 확인 → 중복 제거 → 모두 프로젝트 팀원인지 확인 → 한 명씩 INSERT IGNORE
    // 삽입된 행이 0이면 이미 멤버(동시 요청으로 먼저 추가된 경우 포함)로 보고 alreadyMemberIds에 담는다
    // 여러 요청이 서로 다른 순서로 같은 회원들을 넣을 때 락 순서가 엇갈리지 않도록 회원 ID 오름차순으로 넣는다
    @Transactional
    public AddMeetingMembersResponse addMeetingMembers(Long memberId, Long meetingId, AddMeetingMembersRequest request) {
        Meeting meeting = findActiveMeeting(meetingId);
        meetingAccessValidator.validateHost(meetingId, memberId, MeetingHostOnlyException::forAddMember);

        List<Long> targetIds = request.memberIds().stream().distinct().sorted().toList();
        validateProjectMembers(meeting.getProject().getId(), targetIds);

        LocalDateTime now = now();
        List<Long> addedIds = new ArrayList<>();
        List<Long> alreadyMemberIds = new ArrayList<>();
        for (Long targetId : targetIds) {
            boolean inserted = meetingMemberRepository.insertMemberIfAbsent(meetingId, targetId, now) == 1;
            (inserted ? addedIds : alreadyMemberIds).add(targetId);
        }

        return new AddMeetingMembersResponse(meetingId, toAddedMembers(addedIds, now), alreadyMemberIds);
    }

    // 회의 멤버 내보내기: 회의 확인 → 방장 확인 → 대상이 방장(=요청자)인지 확인 → 삭제
    // 삭제된 행 수로 대상이 멤버였는지 판단해, 동시에 두 번 내보내면 뒤 요청은 404가 된다
    @Transactional
    public void removeMeetingMember(Long memberId, Long meetingId, Long targetMemberId) {
        findActiveMeeting(meetingId);
        meetingAccessValidator.validateHost(meetingId, memberId, MeetingHostOnlyException::forRemoveMember);
        if (targetMemberId.equals(memberId)) {
            throw new MeetingHostCannotBeRemovedException();
        }

        if (meetingMemberRepository.deleteMember(meetingId, targetMemberId, MeetingRole.MEMBER) == 0) {
            throw new MeetingMemberNotFoundException();
        }
        eventPublisher.publishEvent(new MeetingMemberRemovedEvent(meetingId, targetMemberId));
    }

    // 회의 나가기: 회의 확인 → 회의 멤버 확인 → 방장은 나갈 수 없음 → 내 행 삭제
    // 그사이 내보내져 삭제된 행이 없으면 더 이상 회의 멤버가 아니므로 403
    @Transactional
    public void leaveMeeting(Long memberId, Long meetingId) {
        findActiveMeeting(meetingId);
        MeetingMember me = meetingAccessValidator.validateMember(meetingId, memberId);
        if (me.isHost()) {
            throw new MeetingHostCannotLeaveException();
        }

        if (meetingMemberRepository.deleteMember(meetingId, memberId, MeetingRole.MEMBER) == 0) {
            throw new MeetingAccessDeniedException();
        }
        eventPublisher.publishEvent(new MeetingMemberRemovedEvent(meetingId, memberId));
    }

    // 프로젝트에서 빠진 회원을 그 프로젝트의 회의에서 제거 (프로젝트 나가기·내보내기에서 호출하는 내부 메서드)
    // 방장인 회의와 삭제된 회의는 그대로 두고, 그사이 이미 빠진 회의는 건너뛴다
    // 팀원 삭제와 함께 커밋·롤백되도록 호출한 쪽의 트랜잭션이 반드시 있어야 한다
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeMemberFromProjectMeetings(Long projectId, Long memberId) {
        // deleteMember가 영속성 컨텍스트를 비우므로, 호출한 쪽이 아직 DB에 반영하지 않은 변경(팀원 삭제 등)을 먼저 반영한다
        meetingMemberRepository.flush();
        List<Long> meetingIds = meetingMemberRepository.findActiveMeetingIdsInProject(projectId, memberId, MeetingRole.MEMBER);
        for (Long meetingId : meetingIds) {
            if (meetingMemberRepository.deleteMember(meetingId, memberId, MeetingRole.MEMBER) == 1) {
                eventPublisher.publishEvent(new MeetingMemberRemovedEvent(meetingId, memberId));
            }
        }
    }

    // 추가할 회원이 모두 회의가 속한 프로젝트의 팀원인지 확인. 하나라도 아니면 아무도 추가하지 않는다
    private void validateProjectMembers(Long projectId, List<Long> targetIds) {
        Set<Long> projectMemberIds = new HashSet<>(projectMemberRepository.findMemberIdsByProjectId(projectId));
        List<Long> invalidMemberIds = targetIds.stream()
                .filter(id -> !projectMemberIds.contains(id))
                .toList();
        if (!invalidMemberIds.isEmpty()) {
            throw new NotProjectMemberIncludedException(invalidMemberIds);
        }
    }

    private List<AddedMember> toAddedMembers(List<Long> addedIds, LocalDateTime addedAt) {
        if (addedIds.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = memberRepository.findAllById(addedIds).stream()
                .collect(Collectors.toMap(Member::getId, Member::getName));
        return addedIds.stream()
                .map(id -> new AddedMember(id, names.get(id), MeetingRole.MEMBER, addedAt))
                .toList();
    }

    private Meeting findActiveMeeting(Long meetingId) {
        return meetingRepository.findByIdAndDeletedAtIsNull(meetingId)
                .orElseThrow(MeetingNotFoundException::new);
    }

    // DB 컬럼이 초 단위 DATETIME이라 앱에서도 초 단위로 맞춘다
    private LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }
}
