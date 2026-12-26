package com.hemasundar.apis;

import com.hemasundar.options.models.ExpirationChainResponse;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.BaseURLs;
import com.hemasundar.utils.JavaUtils;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.TokenProvider;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Spring-managed client for the Schwab Market Data API using Spring {@link RestClient}.
 */
@Slf4j
@Component
public class ThinkOrSwimAPIs {

    private final TokenProvider tokenProvider;
    private final ApiErrorHandler apiErrorHandler;
    private final SchwabApiExecutor schwabApiExecutor;
    private final RestClient restClient;

    /**
     * Initializes the Schwab market data API client with default {@link JdkClientHttpRequestFactory} transport.
     *
     * @param tokenProvider     OAuth bearer token provider
     * @param apiErrorHandler   shared client error handler
     * @param schwabApiExecutor retry/auth executor
     */
    @Autowired
    public ThinkOrSwimAPIs(
            TokenProvider tokenProvider,
            ApiErrorHandler apiErrorHandler,
            SchwabApiExecutor schwabApiExecutor) {
        this(tokenProvider, apiErrorHandler, schwabApiExecutor,
                RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    /**
     * Package-private constructor allowing a custom {@link RestClient.Builder} (e.g. mock server in tests).
     * Non-2xx statuses are not thrown; callers inspect the status code.
     */
    ThinkOrSwimAPIs(
            TokenProvider tokenProvider,
            ApiErrorHandler apiErrorHandler,
            SchwabApiExecutor schwabApiExecutor,
            RestClient.Builder restClientBuilder) {
        this.tokenProvider = tokenProvider;
        this.apiErrorHandler = apiErrorHandler;
        this.schwabApiExecutor = schwabApiExecutor;
        this.restClient = restClientBuilder
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();
    }

    /**
     * Fetches quotes for multiple symbols in a single API call.
     *
     * @param symbols    ticker symbols to query
     * @param fields     optional fields filter
     * @param indicative optional indicative quotes flag
     * @return map of canonical symbol (e.g. {@code BRK.B}) to quote payload
     */
    public Map<String, QuotesResponse.QuoteData> getQuotes(
            List<String> symbols, String fields, Boolean indicative) {
        List<String> schwabSymbols = symbols.stream()
                .map(ThinkOrSwimAPIs::toSchwabSymbol)
                .toList();
        return schwabApiExecutor.executeWithRetry("Quotes API", () -> {
            UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/quotes")
                    .queryParam("symbols", String.join(",", schwabSymbols));
            if (StringUtils.isNotBlank(fields)) {
                builder.queryParam("fields", fields);
            }
            if (indicative != null) {
                builder.queryParam("indicative", indicative);
            }

            ResponseEntity<String> response = executeGet(builder.build().encode().toUri());
            String body = StringUtils.defaultString(response.getBody());
            int statusCode = response.getStatusCode().value();
            if (statusCode != 200) {
                throw new RuntimeException("Quotes API failed: " + statusCode + " - " + body);
            }
            Map<String, QuotesResponse.QuoteData> rawMap = JavaUtils.convertJsonToMap(body, QuotesResponse.QuoteData.class);
            Map<String, QuotesResponse.QuoteData> normalizedMap = new LinkedHashMap<>();
            rawMap.forEach((key, value) -> {
                String canonicalKey = SecuritiesResolver.normalizeSymbol(key);
                if (value != null && StringUtils.isNotBlank(value.getSymbol())) {
                    value.setSymbol(SecuritiesResolver.normalizeSymbol(value.getSymbol()));
                }
                normalizedMap.put(canonicalKey, value);
            });
            return normalizedMap;
        });
    }

    /**
     * Fetches quotes for multiple symbols with all available fields.
     *
     * @param symbols ticker symbols to query
     * @return map of symbol to quote payload
     */
    public Map<String, QuotesResponse.QuoteData> getQuotes(List<String> symbols) {
        return getQuotes(symbols, null, null);
    }

    /**
     * Fetches quote details for a single symbol.
     *
     * @param symbol ticker symbol
     * @param fields optional fields parameter
     * @return {@link QuotesResponse.QuoteData} or {@code null} on 400/404
     */
    public QuotesResponse.QuoteData getQuote(String symbol, String fields) {
        String canonicalSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        String schwabSymbol = toSchwabSymbol(symbol);
        return schwabApiExecutor.executeWithRetry(canonicalSymbol, () -> {
            UriComponentsBuilder builder = UriComponentsBuilder
                    .fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/{symbol}/quotes");
            if (fields != null) {
                builder.queryParam("fields", fields);
            }
            URI uri = builder.encode().buildAndExpand(schwabSymbol).toUri();

            ResponseEntity<String> response = executeGet(uri);
            String body = StringUtils.defaultString(response.getBody());
            int statusCode = response.getStatusCode().value();
            if (statusCode != 200) {
                if (statusCode == 400 || statusCode == 404) {
                    apiErrorHandler.handle400Error("Quote API", canonicalSymbol, body);
                    return null;
                }
                throw new RuntimeException("Quote API failed for " + canonicalSymbol + ": " + statusCode + " - " + body);
            }
            Map<String, QuotesResponse.QuoteData> result = JavaUtils.convertJsonToMap(body, QuotesResponse.QuoteData.class);
            QuotesResponse.QuoteData data = result.getOrDefault(schwabSymbol, result.get(canonicalSymbol));
            if (data != null && StringUtils.isNotBlank(data.getSymbol())) {
                data.setSymbol(canonicalSymbol);
            }
            return data;
        });
    }

    /**
     * Fetches quote details for a single symbol with default fields.
     *
     * @param symbol ticker symbol
     * @return {@link QuotesResponse.QuoteData}
     */
    public QuotesResponse.QuoteData getQuote(String symbol) {
        return getQuote(symbol, null);
    }

    /** Signals a Schwab 502 "Body buffer overflow" so callers can retry with a smaller request. */
    private static class BodyBufferOverflowException extends Exception {
    }

    /**
     * Fetches the full option chain for {@code symbol}, automatically falling back to
     * separate {@code CALL} and {@code PUT} requests and reduced {@code strikeCount}
     * windows if Schwab responds with a 502 body-buffer overflow.
     *
     * @param symbol underlying stock ticker
     * @return sanitized {@link OptionChainResponse}
     */
    public OptionChainResponse getOptionChain(String symbol) {
        String normalizedSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        try {
            OptionChainResponse response = fetchChain(normalizedSymbol, "ALL", null);
            if (response != null) {
                response.removeInvalidOptions();
                log.debug("[{}] Current Market Price: {}", normalizedSymbol, response.getUnderlyingPrice());
            }
            return response;
        } catch (BodyBufferOverflowException e) {
            log.warn("Option Chain API failed for {} with 502 (ALL). Splitting request into CALL and PUT to avoid data loss...", normalizedSymbol);
            try {
                OptionChainResponse callChain = fetchChain(normalizedSymbol, "CALL", null);
                OptionChainResponse putChain = fetchChain(normalizedSymbol, "PUT", null);

                if (callChain != null && putChain != null) {
                    callChain.setPutExpDateMap(putChain.getPutExpDateMap());
                    callChain.removeInvalidOptions();
                    log.debug("[{}] Current Market Price: {}", normalizedSymbol, callChain.getUnderlyingPrice());
                }
                return callChain;
            } catch (BodyBufferOverflowException e2) {
                log.warn("Option Chain API failed for {} with 502 even when split. Falling back to strikeCount reduction...", normalizedSymbol);
                return fetchWithStrikeCountFallback(normalizedSymbol);
            }
        }
    }

    /**
     * Last-resort option chain fetch: retries with {@code strikeCount} starting at 200, reducing by 50
     * on each 502 overflow.
     *
     * @throws RuntimeException if the request still overflows once {@code strikeCount} drops below 50
     */
    private OptionChainResponse fetchWithStrikeCountFallback(String symbol) {
        int strikeCount = 200;
        while (true) {
            try {
                OptionChainResponse response = fetchChain(symbol, "ALL", strikeCount);
                if (response != null) {
                    response.removeInvalidOptions();
                    log.debug("[{}] Current Market Price: {}", symbol, response.getUnderlyingPrice());
                }
                return response;
            } catch (BodyBufferOverflowException e) {
                strikeCount -= 50;
                if (strikeCount < 50) {
                    log.error("Option Chain API failed for {} with 502. strikeCount = {}, giving up.", symbol, strikeCount);
                    throw new RuntimeException("Option Chain API failed for " + symbol + " due to 502 Body buffer overflow");
                }
                log.warn("Option Chain API failed for {} with 502. Retrying with strikeCount = {}", symbol, strikeCount);
            }
        }
    }

    /**
     * Performs a single {@code /chains} request.
     *
     * @param contractType {@code ALL}, {@code CALL} or {@code PUT}
     * @param strikeCount  optional strike window; {@code null} for the API default
     * @return parsed chain with a normalized symbol, or {@code null} on HTTP 400
     * @throws BodyBufferOverflowException on 502 body-buffer overflow
     */
    private OptionChainResponse fetchChain(
            String symbol, String contractType, Integer strikeCount) throws BodyBufferOverflowException {
        String schwabSymbol = toSchwabSymbol(symbol);
        UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/chains")
                .queryParam("symbol", "{symbol}")
                .queryParam("strategy", "SINGLE")
                .queryParam("contractType", contractType);
        if (strikeCount != null) {
            builder.queryParam("strikeCount", strikeCount);
        }

        ResponseEntity<String> response = executeGet(builder.encode().buildAndExpand(schwabSymbol).toUri());
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());

        if (statusCode == 200) {
            OptionChainResponse chain = JavaUtils.convertJsonToPojo(body, OptionChainResponse.class);
            if (chain != null && StringUtils.isNotBlank(chain.getSymbol())) {
                chain.setSymbol(SecuritiesResolver.normalizeSymbol(chain.getSymbol()));
            }
            return chain;
        }
        if (statusCode == 502 && body.contains("Body buffer overflow")) {
            throw new BodyBufferOverflowException();
        }
        if (statusCode == 400) {
            apiErrorHandler.handle400Error("Option Chain API", symbol, body);
            return null;
        }
        throw new RuntimeException("Option Chain API failed for " + symbol + ": " + statusCode + " - " + body);
    }

    /**
     * Fetches the option expiration chain for a symbol.
     *
     * @param symbol ticker symbol
     * @return {@link ExpirationChainResponse} or {@code null} on 400
     */
    public ExpirationChainResponse getExpirationChain(String symbol) {
        String canonicalSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        String schwabSymbol = toSchwabSymbol(symbol);
        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/expirationchain")
                .queryParam("symbol", "{symbol}")
                .encode()
                .buildAndExpand(schwabSymbol)
                .toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());

        if (statusCode != 200) {
            if (statusCode == 400) {
                apiErrorHandler.handle400Error("Expiration Chain API", canonicalSymbol, body);
                return null;
            }
            throw new RuntimeException("Expiration Chain API failed for " + canonicalSymbol + ": " + statusCode + " - " + body);
        }
        return JavaUtils.convertJsonToPojo(body, ExpirationChainResponse.class);
    }

    /**
     * Fetches historical price candles from the Schwab API with full parameter control.
     */
    public PriceHistoryResponse getPriceHistory(
            String symbol,
            String periodType,
            int period,
            String frequencyType,
            int frequency,
            Long startDate,
            Long endDate,
            boolean needExtendedHoursData,
            boolean needPreviousClose) {

        String canonicalSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        String schwabSymbol = toSchwabSymbol(symbol);
        return schwabApiExecutor.executeWithRetry("Price History API - " + canonicalSymbol, () -> {
            UriComponentsBuilder builder = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/pricehistory")
                    .queryParam("symbol", "{symbol}")
                    .queryParam("periodType", periodType)
                    .queryParam("period", period)
                    .queryParam("frequencyType", frequencyType)
                    .queryParam("frequency", frequency)
                    .queryParam("needExtendedHoursData", needExtendedHoursData)
                    .queryParam("needPreviousClose", needPreviousClose);
            if (startDate != null) {
                builder.queryParam("startDate", startDate);
            }
            if (endDate != null) {
                builder.queryParam("endDate", endDate);
            }

            ResponseEntity<String> response = executeGet(builder.encode().buildAndExpand(schwabSymbol).toUri());
            int statusCode = response.getStatusCode().value();
            String body = StringUtils.defaultString(response.getBody());
            if (statusCode != 200) {
                if (statusCode == 400) {
                    apiErrorHandler.handle400Error("Price History API", canonicalSymbol, body);
                    return null;
                }
                throw new RuntimeException("Price History API failed: " + statusCode + " - " + body);
            }
            PriceHistoryResponse history = JavaUtils.convertJsonToPojo(body, PriceHistoryResponse.class);
            if (history != null && StringUtils.isNotBlank(history.getSymbol())) {
                history.setSymbol(SecuritiesResolver.normalizeSymbol(history.getSymbol()));
            }
            return history;
        });
    }

    /**
     * Simplified helper to fetch yearly price history with daily candle frequency.
     *
     * @param symbol ticker symbol
     * @param years  number of years of history
     * @return {@link PriceHistoryResponse}
     */
    public PriceHistoryResponse getYearlyPriceHistory(String symbol, int years) {
        return getPriceHistory(symbol, "year", years, "daily", 1, null, null, false, true);
    }

    /**
     * Fetches current market hours and session statuses for Equities and Options.
     *
     * @return {@link MarketHoursResponse}
     */
    public MarketHoursResponse getMarketHours() {
        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/markets")
                .queryParam("markets", "equity", "option")
                .build()
                .encode()
                .toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            throw new RuntimeException("Market Hours API failed: " + statusCode + " - " + body);
        }
        return JavaUtils.convertJsonToPojo(body, MarketHoursResponse.class);
    }

    /**
     * Fetches market hours JSON payload for a single market identifier.
     *
     * @param marketId market identifier (e.g., {@code equity})
     * @param date     optional ISO date string
     * @return raw JSON market hours payload
     */
    public String getMarketHour(String marketId, String date) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/markets/{marketId}");
        if (StringUtils.isNotBlank(date)) {
            builder.queryParam("date", date);
        }
        URI uri = builder.buildAndExpand(marketId).encode().toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            throw new RuntimeException("Market Hour API failed for " + marketId + ": " + statusCode + " - " + body);
        }
        return body;
    }

    /**
     * Fetches top market movers for an index symbol.
     *
     * @param indexSymbol index symbol (e.g., {@code $SPX})
     * @param sort        optional sort mode
     * @param frequency   optional lookback frequency
     * @return raw JSON movers payload or {@code null} on 400/404
     */
    public String getMovers(String indexSymbol, String sort, Integer frequency) {
        UriComponentsBuilder builder = UriComponentsBuilder
                .fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/movers/{indexSymbol}");
        if (StringUtils.isNotBlank(sort)) {
            builder.queryParam("sort", sort);
        }
        if (frequency != null) {
            builder.queryParam("frequency", frequency);
        }
        URI uri = builder.buildAndExpand(indexSymbol).encode().toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            if (statusCode == 400 || statusCode == 404) {
                apiErrorHandler.handle400Error("Movers API", indexSymbol, body);
                return null;
            }
            throw new RuntimeException("Movers API failed for " + indexSymbol + ": " + statusCode + " - " + body);
        }
        return body;
    }

    /**
     * Searches for instruments by symbol and projection type.
     *
     * @param symbol     ticker query
     * @param projection projection type
     * @return raw JSON instruments payload or {@code null} on 400
     */
    public String getInstruments(String symbol, String projection) {
        String canonicalSymbol = SecuritiesResolver.normalizeSymbol(symbol);
        String schwabSymbol = toSchwabSymbol(symbol);
        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/instruments")
                .queryParam("symbol", "{symbol}")
                .queryParam("projection", projection)
                .encode()
                .buildAndExpand(schwabSymbol)
                .toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            if (statusCode == 400) {
                apiErrorHandler.handle400Error("Instruments API", canonicalSymbol, body);
                return null;
            }
            throw new RuntimeException("Instruments API failed for " + canonicalSymbol + ": " + statusCode + " - " + body);
        }
        return body;
    }

    /**
     * Fetches basic instrument details by CUSIP identifier.
     *
     * @param cusipId CUSIP identifier
     * @return raw JSON payload or {@code null} on 400/404
     */
    public String getInstrumentByCusip(String cusipId) {
        URI uri = UriComponentsBuilder.fromHttpUrl(BaseURLs.SCHWAB_BASE_URL + "/instruments/{cusipId}")
                .buildAndExpand(cusipId)
                .encode()
                .toUri();

        ResponseEntity<String> response = executeGet(uri);
        int statusCode = response.getStatusCode().value();
        String body = StringUtils.defaultString(response.getBody());
        if (statusCode != 200) {
            if (statusCode == 400) {
                apiErrorHandler.handle400Error("Instruments CUSIP API", cusipId, body);
                return null;
            }
            if (statusCode == 404) {
                log.warn("Instrument not found for CUSIP: {}", cusipId);
                return null;
            }
            throw new RuntimeException("Instruments CUSIP API failed for " + cusipId + ": " + statusCode + " - " + body);
        }
        return body;
    }

    /**
     * Converts a canonical ticker symbol (e.g. {@code BRK.B}) to Schwab's slash format ({@code BRK/B}).
     */
    private static String toSchwabSymbol(String symbol) {
        String canonical = SecuritiesResolver.normalizeSymbol(symbol);
        return canonical != null ? canonical.replace('.', '/') : null;
    }

    /** Executes an authenticated JSON GET with the current bearer token; returns the raw response regardless of status. */
    private ResponseEntity<String> executeGet(URI uri) {
        return restClient.get()
                .uri(uri)
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenProvider.getAccessToken())
                .retrieve()
                .toEntity(String.class);
    }
}
