package com.hemasundar.services;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;

public class ExecutionEventBroadcasterTest {

    @Test
    public void testSubscribeAndBroadcastStatus() {
        ExecutionEventBroadcaster broadcaster = new ExecutionEventBroadcaster();
        SseEmitter emitter = broadcaster.subscribe(Map.of("running", true));
        assertNotNull(emitter);
        assertEquals(broadcaster.getSubscriberCount(), 1);

        broadcaster.broadcastStatus(Map.of("running", false));
        broadcaster.broadcastLogsChanged(0);
        broadcaster.broadcastLogsChanged(5);
        emitter.complete();
    }

    @Test
    public void testBrokenEmitterIsRemovedOnSendError() throws IOException {
        ExecutionEventBroadcaster broadcaster = new ExecutionEventBroadcaster();
        SseEmitter failingEmitter = mock(SseEmitter.class);
        doThrow(new IOException("broken pipe")).when(failingEmitter).send(any(SseEmitter.SseEventBuilder.class));

        broadcaster.subscribe(Map.of("running", false), () -> failingEmitter);
        assertEquals(broadcaster.getSubscriberCount(), 0);

        // No-op when no subscribers remain
        broadcaster.broadcastStatus(Map.of("running", true));
        verify(failingEmitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }
}
