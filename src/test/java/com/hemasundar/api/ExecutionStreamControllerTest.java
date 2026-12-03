package com.hemasundar.api;

import com.hemasundar.services.ExecutionEventBroadcaster;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.StrategyExecutionService;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class ExecutionStreamControllerTest {

    @Mock
    private ExecutionEventBroadcaster broadcaster;
    @Mock
    private StrategyExecutionService executionService;

    private ExecutionStateTracker stateTracker;
    private FilterLogStore filterLogStore;
    private ExecutionStreamController controller;
    private MockMvc mockMvc;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        stateTracker = new ExecutionStateTracker();
        filterLogStore = new FilterLogStore();
        controller = new ExecutionStreamController(broadcaster, stateTracker, executionService, filterLogStore);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @AfterMethod
    public void tearDown() {
        filterLogStore.setChangeListener(null);
    }

    @Test
    public void testStreamEventsAndListeners() throws Exception {
        Map<String, Object> snapshot = Map.of("running", true, "currentTask", "Scanning");
        when(executionService.buildStatusSnapshot()).thenReturn(snapshot);
        when(broadcaster.subscribe(snapshot)).thenReturn(mock(SseEmitter.class));

        controller.registerListeners();
        stateTracker.setCurrentExecutionTask("Updated Task");
        filterLogStore.clear();

        verify(broadcaster).broadcastStatus(snapshot);
        verify(broadcaster).broadcastLogsChanged(0);

        mockMvc.perform(get("/api/events/stream").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isOk());
        verify(broadcaster).subscribe(snapshot);
    }
}
