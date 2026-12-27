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
    public void testSubscribeAndBroadcastStatus() throws IOException {
        ExecutionEventBroadcaster broadcaster = new ExecutionEventBroadcaster();
        SseEmitter emitter = mock(SseEmitter.class);
        SseEmitter returned = broadcaster.subscribe(Map.of("running", true), () -> emitter);
        assertNotNull(returned);

        broadcaster.broadcastStatus(Map.of("running", false));
        broadcaster.broadcastLogsChanged(0);
        broadcaster.broadcastLogsChanged(5);
        verify(emitter, times(3)).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    public void testBrokenEmitterIsRemovedOnSendError() throws IOException {
        ExecutionEventBroadcaster broadcaster = new ExecutionEventBroadcaster();
        SseEmitter failingEmitter = mock(SseEmitter.class);
        doThrow(new IOException("broken pipe")).when(failingEmitter).send(any(SseEmitter.SseEventBuilder.class));

        broadcaster.subscribe(Map.of("running", false), () -> failingEmitter);

        // Second broadcast must not touch the removed broken emitter
        broadcaster.broadcastStatus(Map.of("running", true));
        verify(failingEmitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
    }
}
