package com.hemasundar.apis;

import com.hemasundar.config.properties.FinnHubConfig;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.BaseURLs;
import com.hemasundar.utils.EarningsCacheManager;
import com.hemasundar.utils.JavaUtils;
import lombok.extern.slf4j.Slf4j;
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

    private final FinnHubConfig finnhubConfig;
    private final ApiErrorHandler apiErrorHandler;
    private final EarningsCacheManager earningsCacheManager;
    private final RestClient restClient;

    /**
     * Initializes the FinnHub API client with default {@link JdkClientHttpRequestFactory} transport.
     *
     * @param finnhubConfig        FinnHub API configuration
     * @param apiErrorHandler      shared client 4xx/error logger
     * @param earningsCacheManager disk-backed earnings cache manager
     */
    @Autowired
    public FinnHubAPIs(
            FinnHubConfig finnhubConfig,
            ApiErrorHandler apiErrorHandler,
            EarningsCacheManager earningsCacheManager) {
        this(finnhubConfig, apiErrorHandler, earningsCacheManager,
                RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    FinnHubAPIs(
            FinnHubConfig finnhubConfig,
            ApiErrorHandler apiErrorHandler,
            EarningsCacheManager earningsCacheManager,
            RestClient.Builder restClientBuilder) {
        this.finnhubConfig = finnhubConfig;
        this.apiErrorHandler = apiErrorHandler;
        this.earningsCacheManager = earningsCacheManager;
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
        if (!forceRefresh) {
            List<EarningsCalendarResponse.EarningCalendar> cachedEarnings = earningsCacheManager
                    .getEarningsFromCache(ticker, toDate);

            if (cachedEarnings != null) {
                List<EarningsCalendarResponse.EarningCalendar> filteredCached = cachedEarnings.stream()
                        .filter(e -> e.getDate() != null && !e.getDate().isAfter(toDate))
                        .toList();
                return new EarningsCalendarResponse(filteredCached);
            }
        }

        log.debug("Fetching fresh earnings for: {} (forceRefresh={})", ticker, forceRefresh);

        LocalDate oneYearFromNow = LocalDate.now().plusYears(1);
        LocalDate fetchUntilDate = toDate.isAfter(oneYearFromNow) ? toDate : oneYearFromNow;

        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.FINNHUB_BASE_URL + "/calendar/earnings")
                .queryParam("symbol", ticker)
                .queryParam("from", LocalDate.now().toString())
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
                        ticker, attempt, maxAttempts);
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
                apiErrorHandler.handle400Error("FinnHub Earnings API", ticker, body);
                return new EarningsCalendarResponse(List.of());
            }
            throw new RuntimeException("Error fetching earnings: " + response.getStatusCode() + " - " + body);
        }
        log.debug("Earnings response for {}: {}", ticker, body);

        EarningsCalendarResponse result = JavaUtils.convertJsonToPojo(body, EarningsCalendarResponse.class);
        if (result != null && result.getEarningsCalendar() != null) {
            for (var earning : result.getEarningsCalendar()) {
                if (earning != null) {
                    earning.setSymbol(ticker);
                }
            }
            earningsCacheManager.updateCache(ticker, result.getEarningsCalendar());

            List<EarningsCalendarResponse.EarningCalendar> filteredFresh = result.getEarningsCalendar().stream()
                    .filter(e -> e.getDate() != null && !e.getDate().isAfter(toDate))
                    .toList();
            return new EarningsCalendarResponse(filteredFresh);
        }

        return result;
    }
}
