package com.pubble.pubble_server.domain.meeting.event;

import com.pubble.pubble_server.global.websocket.MeetingSubscriptionManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 멤버 제거가 커밋된 뒤 그 회원의 회의 구독을 해제한다. 롤백되면 실행되지 않아 구독이 유지된다
@Component
@RequiredArgsConstructor
public class MeetingMemberRemovedEventListener {

    private final MeetingSubscriptionManager meetingSubscriptionManager;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMeetingMemberRemoved(MeetingMemberRemovedEvent event) {
        meetingSubscriptionManager.unsubscribe(event.meetingId(), event.memberId());
    }
}
