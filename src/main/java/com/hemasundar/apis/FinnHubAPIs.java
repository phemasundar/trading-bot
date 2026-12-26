package com.hemasundar.apis;

import com.hemasundar.config.properties.FinnHubConfig;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.supabase.EarningsRepository;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.BaseURLs;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SecuritiesResolver;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

/**
 * Spring-managed client for the FinnHub Earnings Calendar API backed by Spring {@link RestClient}.
 */
@Slf4j
@Component
public class FinnHubAPIs {

    /** Lookback window (in days) queried alongside future dates so reported actuals backfill automatically. */
    static final int EARNINGS_LOOKBACK_DAYS = 30;

    private final FinnHubConfig finnhubConfig;
    private final ApiErrorHandler apiErrorHandler;
    private final EarningsRepository earningsRepository;
    private final RestClient restClient;

    /**
     * Initializes the FinnHub API client with default {@link JdkClientHttpRequestFactory} transport.
     *
     * @param finnhubConfig      FinnHub API configuration
     * @param apiErrorHandler    shared client 4xx/error logger
     * @param earningsRepository Supabase + Caffeine earnings cache repository
     */
    @Autowired
    public FinnHubAPIs(
            FinnHubConfig finnhubConfig,
            ApiErrorHandler apiErrorHandler,
            EarningsRepository earningsRepository) {
        this(finnhubConfig, apiErrorHandler, earningsRepository,
                RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    /**
     * Package-private constructor allowing a custom {@link RestClient.Builder} (e.g. mock server in tests).
     * Non-2xx statuses are not thrown; callers inspect the status code.
     */
    FinnHubAPIs(
            FinnHubConfig finnhubConfig,
            ApiErrorHandler apiErrorHandler,
            EarningsRepository earningsRepository,
            RestClient.Builder restClientBuilder) {
        this.finnhubConfig = finnhubConfig;
        this.apiErrorHandler = apiErrorHandler;
        this.earningsRepository = earningsRepository;
        this.restClient = restClientBuilder
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();
    }

    /**
     * Fetches the Earnings Calendar for a specific ticker, using cached data if fresh.
     *
     * @param ticker the stock ticker symbol
     * @param toDate the upper bound date for returned earnings events
     * @return {@link EarningsCalendarResponse} filtered up to {@code toDate}
     */
    public EarningsCalendarResponse getEarningsByTicker(String ticker, LocalDate toDate) {
        return getEarningsByTicker(ticker, toDate, false);
    }

    /**
     * Fetches the Earnings Calendar for a specific ticker, optionally bypassing the local cache.
     *
     * @param ticker       the stock ticker symbol
     * @param toDate       the upper bound date for returned earnings events
     * @param forceRefresh true to force an API call regardless of cache age
     * @return {@link EarningsCalendarResponse} filtered up to {@code toDate}
     */
    public EarningsCalendarResponse getEarningsByTicker(String ticker, LocalDate toDate, boolean forceRefresh) {
        String normalizedTicker = SecuritiesResolver.normalizeSymbol(ticker);
        if (!forceRefresh) {
            List<EarningsCalendarResponse.EarningCalendar> cachedEarnings = earningsRepository
                    .getEarningsFromCache(normalizedTicker, toDate);

            if (cachedEarnings != null) {
                List<EarningsCalendarResponse.EarningCalendar> filteredCached = cachedEarnings.stream()
                        .filter(e -> e.getDate() != null && !e.getDate().isAfter(toDate))
                        .toList();
                return new EarningsCalendarResponse(filteredCached);
            }
        }

        log.debug("Fetching fresh earnings for: {} (forceRefresh={})", normalizedTicker, forceRefresh);

        LocalDate today = LocalDate.now(JavaUtils.APP_ZONE);
        LocalDate fromDate = today.minusDays(EARNINGS_LOOKBACK_DAYS);
        LocalDate oneYearFromNow = today.plusYears(1);
        LocalDate fetchUntilDate = toDate.isAfter(oneYearFromNow) ? toDate : oneYearFromNow;

        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.FINNHUB_BASE_URL + "/calendar/earnings")
                .queryParam("symbol", normalizedTicker)
                .queryParam("from", fromDate.toString())
                .queryParam("to", fetchUntilDate.toString())
                .queryParam("token", finnhubConfig.getApiKey())
                .build()
                .encode()
                .toUri();

        ResponseEntity<String> response = null;
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            response = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .toEntity(String.class);

            if (response.getStatusCode().value() == 429 && attempt < maxAttempts) {
                log.warn("FinnHub rate limit (429) hit for {} (attempt {}/{}), waiting before retry...",
                        normalizedTicker, attempt, maxAttempts);
                try {
                    Thread.sleep(2000L * attempt);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                continue;
            }
            break;
        }

        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            if (statusCode == 400) {
                apiErrorHandler.handle400Error("FinnHub Earnings API", normalizedTicker, body);
                return new EarningsCalendarResponse(List.of());
            }
            throw new RuntimeException("Error fetching earnings: " + response.getStatusCode() + " - " + body);
        }
        log.debug("Earnings response for {}: {}", normalizedTicker, body);

        EarningsCalendarResponse result = JavaUtils.convertJsonToPojo(body, EarningsCalendarResponse.class);
        if (result != null) {
            List<EarningsCalendarResponse.EarningCalendar> fetched = result.getEarningsCalendar() != null
                    ? result.getEarningsCalendar()
                    : List.of();
            for (var earning : fetched) {
                if (earning != null) {
                    earning.setSymbol(normalizedTicker);
                }
            }
            earningsRepository.updateCache(normalizedTicker, fromDate, fetched);

            List<EarningsCalendarResponse.EarningCalendar> filteredFresh = fetched.stream()
                    .filter(e -> e != null && e.getDate() != null && !e.getDate().isAfter(toDate))
                    .toList();
            return new EarningsCalendarResponse(filteredFresh);
        }

        return result;
    }

    /**
     * Pulls earnings data for all given symbols, honoring cooperative cancellation/auth-failure
     * checkpoints and updating live task progress when {@code forceRefresh} is enabled.
     *
     * @param symbols      stock symbols to refresh
     * @param forceRefresh true to bypass cache freshness checks and fetch directly from FinnHub
     * @param stateTracker optional tracker for stopping checks and live task progress updates
     */
    public void pullEarningsForSymbols(
            List<String> symbols, boolean forceRefresh, ExecutionStateTracker stateTracker) {
        if (CollectionUtils.isEmpty(symbols)) {
            return;
        }
        LocalDate oneYearAhead = LocalDate.now(JavaUtils.APP_ZONE).plusYears(1);
        for (int i = 0; i < symbols.size(); i++) {
            if (stateTracker != null && stateTracker.isStopping()) {
                break;
            }
            String symbol = symbols.get(i);
            if (forceRefresh && stateTracker != null) {
                stateTracker.setCurrentExecutionTask(
                        String.format("Refreshing Earnings: %s (%d/%d)", symbol, i + 1, symbols.size()));
            }
            try {
                if (forceRefresh) {
                    getEarningsByTicker(symbol, oneYearAhead, true);
                } else {
                    getEarningsByTicker(symbol, oneYearAhead);
                }
            } catch (Exception e) {
                log.warn("Failed to pull earnings for {}: {}", symbol, e.getMessage());
            }
        }
    }
}
