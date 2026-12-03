package com.hemasundar.api;

import com.hemasundar.services.ExecutionEventBroadcaster;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.StrategyExecutionService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * REST controller exposing a Server-Sent Events (SSE) stream for live execution
 * status transitions and filter-stage log notifications.
 */
@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
public class ExecutionStreamController {

    private final ExecutionEventBroadcaster broadcaster;
    private final ExecutionStateTracker stateTracker;
    private final StrategyExecutionService executionService;
    private final FilterLogStore filterLogStore;

    /**
     * Subscribes {@link ExecutionEventBroadcaster} to state transitions and log updates
     * on application startup.
     */
    @PostConstruct
    public void registerListeners() {
        stateTracker.setStateChangeListener(() ->
                broadcaster.broadcastStatus(executionService.buildStatusSnapshot()));
        filterLogStore.setChangeListener(broadcaster::broadcastLogsChanged);
    }

    /**
     * Opens an authenticated SSE stream emitting {@code status} and {@code logs} events.
     *
     * @return live {@link SseEmitter} initialized with the current status snapshot
     */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamEvents() {
        return broadcaster.subscribe(executionService.buildStatusSnapshot());
    }
}
