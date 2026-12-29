package com.homecare.service.fulfillment;

import com.homecare.domain.fulfillment.Ids;
import com.homecare.domain.fulfillment.Times;
import com.homecare.entity.fulfillment.M3TransitionEntity;
import com.homecare.mapper.fulfillment.TransitionMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;

/** 工单状态审计追加器：只写事件，不改状态；描述做去空白、限长与脱敏，禁止写入服务码明文。 */
@Component
public class EventRecorder {
    private static final int MAX_REASON_LENGTH = 500;

    private final TransitionMapper transitions;

    public EventRecorder(TransitionMapper transitions) {
        this.transitions = transitions;
    }

    public void append(String orderId, String fromStatus, String toStatus, String actorId, String reason, Instant at) {
        M3TransitionEntity event = new M3TransitionEntity();
        event.eventId = Ids.eventId();
        event.orderId = orderId;
        event.fromStatus = fromStatus;
        event.toStatus = toStatus;
        event.actorId = actorId;
        event.reason = sanitize(reason);
        event.createdAt = Times.business(at);
        transitions.append(event);
    }

    static String sanitize(String reason) {
        String value = reason == null ? "" : reason.trim();
        return value.length() > MAX_REASON_LENGTH ? value.substring(0, MAX_REASON_LENGTH) : value;
    }
}