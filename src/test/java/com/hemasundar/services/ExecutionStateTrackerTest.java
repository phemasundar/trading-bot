package com.hemasundar.services;

import com.hemasundar.dto.ExecutionAlert;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class ExecutionStateTrackerTest {

    private ExecutionStateTracker tracker;

    @BeforeMethod
    public void setUp() {
        tracker = new ExecutionStateTracker();
    }

    @Test
    public void testInitialState() {
        Assert.assertFalse(tracker.isExecutionRunning());
        Assert.assertFalse(tracker.isCancellationRequested());
        Assert.assertFalse(tracker.isAuthFailed());
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "");
        Assert.assertEquals(tracker.getExecutionStartTimeMs(), 0L);
    }

    @Test
    public void testStartGlobalExecution() {
        tracker.startGlobalExecution("Running Bullish ZEBRA");
        Assert.assertTrue(tracker.isExecutionRunning());
        Assert.assertFalse(tracker.isCancellationRequested());
        Assert.assertFalse(tracker.isAuthFailed());
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "Running Bullish ZEBRA");
        Assert.assertTrue(tracker.getExecutionStartTimeMs() > 0);
    }

    @Test
    public void testStartGlobalExecutionNullTask() {
        tracker.startGlobalExecution(null);
        Assert.assertTrue(tracker.isExecutionRunning());
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "");
    }

    @Test
    public void testRequestCancellation() {
        tracker.requestCancellation();
        Assert.assertTrue(tracker.isCancellationRequested());
    }

    @Test
    public void testAuthFailed() {
        tracker.setAuthFailed(true);
        Assert.assertTrue(tracker.isAuthFailed());

        tracker.setAuthFailed(false);
        Assert.assertFalse(tracker.isAuthFailed());
    }

    @Test
    public void testSetCurrentExecutionTask() {
        tracker.setCurrentExecutionTask("Task A");
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "Task A");

        tracker.setCurrentExecutionTask(null);
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "");
    }

    @Test
    public void testFinishGlobalExecution() {
        tracker.startGlobalExecution("Initial Task");
        tracker.requestCancellation();
        Assert.assertTrue(tracker.isExecutionRunning());

        tracker.finishGlobalExecution();
        Assert.assertFalse(tracker.isExecutionRunning());
        Assert.assertFalse(tracker.isCancellationRequested());
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "");
    }

    @Test
    public void testTryStartGlobalExecution_SingleWinnerAndReset() throws Exception {
        AtomicInteger callbackCount = new AtomicInteger(0);
        int contenders = 8;
        CountDownLatch ready = new CountDownLatch(contenders);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor();
        List<Future<Boolean>> futures = new ArrayList<>();

        for (int i = 0; i < contenders; i++) {
            final int id = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                go.await(2, TimeUnit.SECONDS);
                return tracker.tryStartGlobalExecution("Task-" + id, callbackCount::incrementAndGet);
            }));
        }

        Assert.assertTrue(ready.await(2, TimeUnit.SECONDS));
        go.countDown();

        int winners = 0;
        for (Future<Boolean> future : futures) {
            if (Boolean.TRUE.equals(future.get(2, TimeUnit.SECONDS))) {
                winners++;
            }
        }
        pool.shutdown();

        Assert.assertEquals(winners, 1);
        Assert.assertEquals(callbackCount.get(), 1);
        Assert.assertTrue(tracker.isExecutionRunning());
        Assert.assertFalse(tracker.tryStartGlobalExecution("Blocked"));

        tracker.finishGlobalExecution();
        Assert.assertTrue(tracker.tryStartGlobalExecution("Next Run"));
        Assert.assertEquals(tracker.getCurrentExecutionTask(), "Next Run");
    }

    @Test
    public void testAlertsStatusSnapshotAndCancelExecution() {
        Assert.assertFalse(tracker.isStopping());
        tracker.cancelExecution();
        Assert.assertFalse(tracker.isCancellationRequested());

        Map<String, Object> idle = tracker.buildStatusSnapshot();
        Assert.assertEquals(idle.get("running"), false);
        Assert.assertNull(idle.get("alerts"));

        tracker.startGlobalExecution("Batch Task");
        tracker.addAlert(ExecutionAlert.Severity.ERROR, "AAPL", "Bad chain");
        tracker.addAlert(ExecutionAlert.Severity.ERROR, "AAPL", "Bad chain");
        tracker.addAlert(ExecutionAlert.Severity.ERROR, "MSFT", "Bad chain");
        tracker.addAlert(ExecutionAlert.Severity.ERROR, "NVDA", "Bad chain");
        tracker.addAlert(ExecutionAlert.Severity.ERROR, "TSLA", "Bad chain");
        tracker.addAlert(ExecutionAlert.Severity.WARNING, "FINNHUB", "Rate limited");

        Map<String, Object> running = tracker.buildStatusSnapshot();
        Assert.assertEquals(running.get("running"), true);
        Assert.assertEquals(running.get("currentTask"), "Batch Task");
        List<?> alerts = (List<?>) running.get("alerts");
        Assert.assertEquals(alerts.size(), 2);
        ExecutionAlert grouped = (ExecutionAlert) alerts.get(0);
        Assert.assertTrue(grouped.getSource().contains("(+1 more)"));

        tracker.cancelExecution();
        Assert.assertTrue(tracker.isCancellationRequested());
        Assert.assertTrue(tracker.isStopping());

        tracker.clearAlerts();
        Assert.assertTrue(tracker.getAlerts().isEmpty());

        tracker.finishGlobalExecution();
        Assert.assertFalse(tracker.isExecutionRunning());
    }
}
