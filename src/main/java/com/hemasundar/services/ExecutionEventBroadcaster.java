package com.hemasundar.services;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * Manages Server-Sent Events ({@link SseEmitter}) subscribers and broadcasts
 * real-time execution lifecycle status and throttled filter-log change events.
 */
@Slf4j
@Component
public class ExecutionEventBroadcaster {

    private static final long LOG_EVENT_THROTTLE_MS = 200L;

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final AtomicLong lastLogBroadcastMs = new AtomicLong(0L);

    /**
     * Registers a new SSE subscriber, sends an initial {@code status} snapshot,
     * and wires automatic cleanup handlers on completion, timeout, or error.
     *
     * @param initialStatus initial status map matching {@code /api/status}
     * @return active {@link SseEmitter} stream
     */
    public SseEmitter subscribe(Map<String, Object> initialStatus) {
        return subscribe(initialStatus, () -> new SseEmitter(0L));
    }

    /**
     * Registers a subscriber using the supplied emitter factory (allows test injection); behaves
     * like {@link #subscribe(Map)}.
     */
    SseEmitter subscribe(Map<String, Object> initialStatus, Supplier<SseEmitter> emitterFactory) {
        SseEmitter emitter = emitterFactory.get();
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(ex -> emitters.remove(emitter));

        if (initialStatus != null) {
            sendEvent(emitter, "status", initialStatus);
        }
        return emitter;
    }

    /**
     * Broadcasts an execution {@code status} update to all connected subscribers.
     *
     * @param status status payload map matching {@code /api/status}
     */
    public void broadcastStatus(Map<String, Object> status) {
        if (emitters.isEmpty() || status == null) {
            return;
        }
        broadcastEvent("status", status);
    }

    /**
     * Broadcasts a {@code logs} change notification, throttling rapid consecutive bursts
     * while emitting clear events ({@code totalEntries == 0}) immediately.
     *
     * @param totalEntries current number of entries in {@link FilterLogStore}
     */
    public void broadcastLogsChanged(int totalEntries) {
        if (emitters.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        long prev = lastLogBroadcastMs.get();
        if (totalEntries != 0 && (now - prev) < LOG_EVENT_THROTTLE_MS) {
            return;
        }
        if (totalEntries == 0 || lastLogBroadcastMs.compareAndSet(prev, now)) {
            if (totalEntries == 0) {
                lastLogBroadcastMs.set(now);
            }
            broadcastEvent("logs", Map.of("totalEntries", totalEntries));
        }
    }

    /** Returns the number of currently connected SSE subscribers. */
    int getSubscriberCount() {
        return emitters.size();
    }

    /** Sends a named event to every subscriber; failed subscribers are removed. */
    private void broadcastEvent(String eventName, Object data) {
        for (SseEmitter emitter : emitters) {
            sendEvent(emitter, eventName, data);
        }
    }

    /** Sends a named event to one emitter, removing it from the subscriber list if the send fails. */
    private void sendEvent(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data));
        } catch (Exception e) {
            emitters.remove(emitter);
            log.debug("Removed closed SSE subscriber after send failure on '{}': {}", eventName, e.getMessage());
        }
    }
}
