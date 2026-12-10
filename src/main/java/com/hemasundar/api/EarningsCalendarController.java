package com.hemasundar.api;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.dto.AlertMessages;
import com.hemasundar.dto.ExecutionAlert;
import com.hemasundar.pojos.EarningsCache;
import com.hemasundar.pojos.EarningsCalendarResponse.EarningCalendar;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.EarningsRepository;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * REST controller serving cached corporate earnings calendars and triggering asynchronous calendar refreshes.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class EarningsCalendarController {

    private final FinnHubAPIs finnHubAPIs;
    private final EarningsRepository earningsRepository;
    private final SecuritiesResolver securitiesResolver;
    private final ExecutionStateTracker stateTracker;
    private final FilterLogStore filterLogStore;
    private final TaskExecutor applicationTaskExecutor;

    /**
     * Returns cached earnings calendar events grouped by date and cache timestamps.
     *
     * @return earnings calendar payload with {@code events}, {@code lastUpdated}, and job status
     */
    @GetMapping("/earnings-calendar")
    public ResponseEntity<Map<String, Object>> getEarningsCalendar() {
        EarningsCache cache = earningsRepository.getEarningsCache();
        Map<String, List<Map<String, Object>>> eventsByDate = new TreeMap<>();
        if (cache != null && MapUtils.isNotEmpty(cache.getCache())) {
            Map<String, Map<String, Map<String, Object>>> dateEventsMap = new TreeMap<>();
            cache.getCache().forEach((symbol, entry) -> {
                if (entry.getEarnings() == null) {
                    return;
                }
                for (EarningCalendar earning : entry.getEarnings()) {
                    if (earning.getDate() == null) {
                        continue;
                    }
                    String dateKey = earning.getDate().toString();
                    String sym = StringUtils.isNotBlank(symbol) ? symbol : earning.getSymbol();
                    if (StringUtils.isBlank(sym)) {
                        continue;
                    }
                    String normalizedSym = SecuritiesResolver.normalizeSymbol(sym);
                    String canonicalSymbol = "GOOGL".equals(normalizedSym) ? "GOOG" : normalizedSym;

                    Map<String, Object> event = new LinkedHashMap<>();
                    event.put("symbol", canonicalSymbol);
                    event.put("date", dateKey);
                    event.put("quarter", earning.getQuarter());
                    event.put("year", earning.getYear());
                    event.put("hour", earning.getHour());
                    event.put("epsEstimate", earning.getEpsEstimate());
                    event.put("epsActual", earning.getEpsActual());
                    event.put("revenueEstimate", earning.getRevenueEstimate());
                    event.put("revenueActual", earning.getRevenueActual());
                    event.put("lastFetched", entry.getLastFetched());

                    Map<String, Map<String, Object>> dayMap = dateEventsMap.computeIfAbsent(dateKey, k -> new LinkedHashMap<>());
                    dayMap.merge(canonicalSymbol, event, (existing, replacement) ->
                            (existing.get("epsEstimate") != null || existing.get("revenueEstimate") != null)
                                    ? existing : replacement);
                }
            });

            dateEventsMap.forEach((dateKey, dayMap) -> {
                List<Map<String, Object>> dayEvents = new ArrayList<>(dayMap.values());
                dayEvents.sort(Comparator.comparing(e -> (String) e.get("symbol")));
                eventsByDate.put(dateKey, dayEvents);
            });
        }

        Map<String, Object> responseBody = new LinkedHashMap<>();
        responseBody.put("events", eventsByDate);
        responseBody.put("lastUpdated", cache != null ? cache.getLastUpdated() : null);
        responseBody.put("refreshing", stateTracker.isExecutionRunning());
        responseBody.put("currentTask", stateTracker.getCurrentExecutionTask());
        return ResponseEntity.ok(responseBody);
    }

    /**
     * Triggers an asynchronous forced refresh of earnings data across all unique symbols
     * in predefined securities YAML files.
     *
     * @return refresh initiation response
     * @throws IOException if loading static securities maps fails
     */
    @PostMapping("/earnings-calendar/refresh")
    public ResponseEntity<Map<String, Object>> refreshEarningsCalendar() throws IOException {
        if (stateTracker.isExecutionRunning()) {
            throw new IllegalArgumentException("An execution is already running");
        }

        List<String> symbols = securitiesResolver.loadSecuritiesMaps().values().stream()
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(StringUtils::isNotBlank)
                .map(SecuritiesResolver::normalizeSymbol)
                .distinct()
                .toList();
        if (CollectionUtils.isEmpty(symbols)) {
            throw new IllegalArgumentException("No securities found in predefined YAML files");
        }
        AsyncExecutionHelper.submitExecution(applicationTaskExecutor, stateTracker, filterLogStore,
                "Refreshing Earnings...", () -> {
                    try {
                        finnHubAPIs.pullEarningsForSymbols(symbols, true, stateTracker);
                    } catch (Exception e) {
                        log.error("Earnings refresh failed", e);
                        stateTracker.addAlert(ExecutionAlert.Severity.ERROR, AlertMessages.SRC_EXECUTION,
                                String.format(AlertMessages.UNEXPECTED_FAILURE_FMT, e.getMessage()));
                    }
                });
        return ResponseEntity.ok(Map.of(
                "status", "started",
                "refreshing", true,
                "totalSymbols", symbols.size(),
                "message", "Started refreshing earnings for " + symbols.size() + " stocks"));
    }
}
