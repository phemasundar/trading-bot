package com.hemasundar.api;

import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.config.TechnicalFilterChainParser;
import com.hemasundar.dto.CustomExecuteRequest;
import com.hemasundar.dto.CustomScreenerRequest;
import com.hemasundar.dto.ScreenerExecutionResult;
import com.hemasundar.dto.StrategyResult;
import com.hemasundar.options.models.OptionsConfig;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.technical.ScreenerConfig;
import com.hemasundar.technical.ScreenerType;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.utils.FilterParser;
import com.hemasundar.utils.SecuritiesResolver;
import com.hemasundar.utils.WikipediaSecuritiesFetcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Translates custom strategy and custom screener API payloads (and stored Supabase execution records)
 * into executable {@link OptionsConfig} and {@link ScreenerConfig} domain models.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutionRequestMapper {

    private final StrategiesConfigLoader strategiesConfigLoader;
    private final SecuritiesResolver securitiesResolver;
    private final WikipediaSecuritiesFetcher wikipediaFetcher;
    private final TechnicalFilterChainParser technicalFilterChainParser;

    /**
     * Converts a custom options strategy payload into a validated {@link OptionsConfig}.
     *
     * @param request incoming custom strategy request
     * @return resolved {@link OptionsConfig} ready for execution
     * @throws IOException if predefined securities YAML files fail to load
     */
    public OptionsConfig buildOptionsConfig(CustomExecuteRequest request) throws IOException {
        StrategyType type;
        try {
            type = StrategyType.fromString(request.getStrategyType());
        } catch (IllegalArgumentException e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("No enum constant")) {
                throw new IllegalArgumentException("Invalid strategy type: " + request.getStrategyType(), e);
            }
            throw e;
        }

        OptionsStrategyFilter filter = FilterParser.buildFilter(type, request.getFilter());
        List<String> symbols = resolveOptionsTargetSymbols(
                request.getSecuritiesFile(), request.getSecurities(), filter);
        if (filter != null) {
            filter.setStrategyType(type.name());
            filter.setSecuritiesFile(request.getSecuritiesFile());
            filter.setSecurities(request.getSecurities());
        }

        TechnicalFilterChain technicalFilterChain = null;
        if (MapUtils.isNotEmpty(request.getTechnicalFilters())) {
            technicalFilterChain = technicalFilterChainParser.parseTechnicalFilters(request.getTechnicalFilters());
            if (filter != null) {
                filter.setTechnicalFilters(request.getTechnicalFilters());
            }
        }

        return OptionsConfig.builder()
                .alias(request.getAlias())
                .strategy(strategiesConfigLoader.getStrategy(type))
                .securities(symbols)
                .maxTradesToSend(request.getMaxTradesToSend() != null ? request.getMaxTradesToSend() : 30)
                .filter(filter)
                .technicalFilterChain(technicalFilterChain)
                .build();
    }

    /**
     * Reconstructs executable {@link CustomExecuteRequest} payloads from stored custom strategy results.
     *
     * @param recent stored {@link StrategyResult} records fetched from Supabase
     * @return list of valid {@link CustomExecuteRequest} items ready for batch execution
     */
    @SuppressWarnings("unchecked")
    public List<CustomExecuteRequest> loadStoredCustomStrategyBatchRequests(List<StrategyResult> recent) {
        if (CollectionUtils.isEmpty(recent)) {
            throw new IllegalArgumentException("No custom strategies found to execute");
        }
        List<CustomExecuteRequest> executionRequests = new ArrayList<>();
        for (StrategyResult r : recent) {
            if (MapUtils.isEmpty(r.getFilterConfig())) {
                continue;
            }
            try {
                Map<String, Object> filterMap = r.getFilterConfig();
                Long customResultId = parseOptionalId(r.getStrategyId());
                Map<String, Object> tf = filterMap.get("technicalFilters") instanceof Map<?, ?> map
                        ? (Map<String, Object>) map
                        : null;
                executionRequests.add(CustomExecuteRequest.builder()
                        .customResultId(customResultId)
                        .strategyType((String) filterMap.get("strategyType"))
                        .alias(r.getStrategyName())
                        .securitiesFile((String) filterMap.get("securitiesFile"))
                        .securities((String) filterMap.get("securities"))
                        .filter(filterMap)
                        .technicalFilters(tf)
                        .build());
            } catch (Exception e) {
                log.warn("Failed to parse filter config for custom execution {}: {}", r.getStrategyId(), e.getMessage());
            }
        }
        return executionRequests;
    }

    /**
     * Converts a custom technical screener payload into an executable {@link ScreenerConfig}.
     *
     * @param request incoming custom screener request
     * @return resolved {@link ScreenerConfig} ready for screening
     * @throws IOException if predefined securities YAML files fail to load
     */
    public ScreenerConfig buildScreenerConfig(CustomScreenerRequest request) throws IOException {
        ScreenerType screenerType;
        try {
            screenerType = ScreenerType.fromString(request.getScreenerType());
        } catch (IllegalArgumentException e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("No enum constant")) {
                throw new IllegalArgumentException("Invalid screener type: " + request.getScreenerType(), e);
            }
            throw e;
        }

        List<String> symbols = resolveTargetSymbols(request.getSecuritiesFile(), request.getSecurities());
        TechnicalFilterChain technicalFilterChain = MapUtils.isNotEmpty(request.getTechnicalFilters())
                ? technicalFilterChainParser.parseTechnicalFilters(request.getTechnicalFilters())
                : null;

        return ScreenerConfig.builder()
                .screenerType(screenerType)
                .alias(StringUtils.isNotBlank(request.getAlias()) ? request.getAlias() : screenerType.getDisplayName())
                .securities(symbols)
                .filterChain(technicalFilterChain)
                .filterConfig(buildScreenerFilterConfig(request))
                .build();
    }

    /**
     * Builds the serializable {@code filterConfig} map persisted alongside custom screener results.
     *
     * @param request incoming custom screener request
     * @return ordered configuration map suitable for Filter Details display, UI form restoration, and batch re-execution
     */
    public Map<String, Object> buildScreenerFilterConfig(CustomScreenerRequest request) {
        Map<String, Object> filterConfig = new LinkedHashMap<>();
        filterConfig.put("screenerType", request.getScreenerType());
        if (request.getAlias() != null) {
            filterConfig.put("alias", request.getAlias());
        }
        if (request.getSecuritiesFile() != null) {
            filterConfig.put("securitiesFile", request.getSecuritiesFile());
        }
        if (request.getSecurities() != null) {
            filterConfig.put("securities", request.getSecurities());
        }
        if (request.getTechnicalFilters() != null) {
            filterConfig.put("technicalFilters", request.getTechnicalFilters());
        }
        return filterConfig;
    }

    /**
     * Reconstructs executable {@link CustomScreenerRequest} payloads from stored custom screener results.
     *
     * @param recent stored {@link ScreenerExecutionResult} records fetched from Supabase
     * @return list of valid {@link CustomScreenerRequest} items ready for batch execution
     */
    @SuppressWarnings("unchecked")
    public List<CustomScreenerRequest> loadStoredScreenerBatchRequests(List<ScreenerExecutionResult> recent) {
        if (CollectionUtils.isEmpty(recent)) {
            throw new IllegalArgumentException("No custom screeners found to execute");
        }
        List<CustomScreenerRequest> requests = new ArrayList<>();
        for (ScreenerExecutionResult r : recent) {
            if (MapUtils.isEmpty(r.getFilterConfig())) {
                continue;
            }
            Map<String, Object> p = r.getFilterConfig();
            CustomScreenerRequest req = new CustomScreenerRequest();
            req.setCustomResultId(parseOptionalId(r.getScreenerId()));
            req.setScreenerType((String) p.get("screenerType"));
            req.setAlias((String) p.get("alias"));
            req.setSecuritiesFile((String) p.get("securitiesFile"));
            req.setSecurities((String) p.get("securities"));
            if (p.get("technicalFilters") instanceof Map<?, ?> tfMap) {
                req.setTechnicalFilters((Map<String, Object>) tfMap);
            }
            requests.add(req);
        }
        return requests;
    }

    /**
     * Resolves option strategy symbols from watchlists/inline tickers and applies optional
     * {@code includeOnly} whitelist and {@code excludeIf} blacklist filters from {@code filter}.
     *
     * @param securitiesFile   securities YAML file name, may be blank
     * @param inlineSecurities inline ticker list, may be blank
     * @param filter           parsed options strategy filter, may be null
     * @return non-empty filtered list of target ticker symbols
     * @throws IOException              if securities files cannot be loaded
     * @throws IllegalArgumentException if no base symbols or includeOnly list is provided, or all symbols are filtered out
     */
    private List<String> resolveOptionsTargetSymbols(
            String securitiesFile,
            String inlineSecurities,
            OptionsStrategyFilter filter) throws IOException {
        Map<String, List<String>> securitiesMap = StringUtils.isNotBlank(securitiesFile)
                ? securitiesResolver.loadSecuritiesMaps()
                : Collections.emptyMap();
        List<String> baseSymbols = SecuritiesResolver.resolveSymbols(
                securitiesFile, inlineSecurities, securitiesMap, wikipediaFetcher);
        List<String> includeOnly = filter != null ? filter.getIncludeOnly() : null;
        List<String> excludeIf = filter != null ? filter.getExcludeIf() : null;
        boolean hasIncludeOnly = !SecuritiesResolver.applySymbolFilters(
                Collections.emptyList(), includeOnly, null).isEmpty();
        if (CollectionUtils.isEmpty(baseSymbols) && !hasIncludeOnly) {
            throw new IllegalArgumentException("Provide a securities file, inline tickers, or both");
        }
        List<String> filtered = SecuritiesResolver.applySymbolFilters(baseSymbols, includeOnly, excludeIf);
        if (CollectionUtils.isEmpty(filtered)) {
            throw new IllegalArgumentException(
                    "No target securities remain after applying includeOnly/excludeIf filters");
        }
        return filtered;
    }

    /**
     * Resolves the symbols to run against from a securities file and/or inline tickers.
     *
     * @param securitiesFile   securities YAML file name, may be blank
     * @param inlineSecurities inline ticker list, may be blank
     * @return non-empty list of symbols
     * @throws IOException              if securities files cannot be loaded
     * @throws IllegalArgumentException if neither source yields any symbols
     */
    private List<String> resolveTargetSymbols(String securitiesFile, String inlineSecurities) throws IOException {
        Map<String, List<String>> securitiesMap = StringUtils.isNotBlank(securitiesFile)
                ? securitiesResolver.loadSecuritiesMaps()
                : Collections.emptyMap();
        List<String> symbols = SecuritiesResolver.resolveSymbols(
                securitiesFile, inlineSecurities, securitiesMap, wikipediaFetcher);
        if (CollectionUtils.isEmpty(symbols)) {
            throw new IllegalArgumentException("Provide a securities file, inline tickers, or both");
        }
        return symbols;
    }

    /**
     * Parses a numeric record id.
     *
     * @param rawId id text, may be blank
     * @return the id, or null if blank or not a valid number
     */
    private Long parseOptionalId(String rawId) {
        if (StringUtils.isBlank(rawId)) {
            return null;
        }
        try {
            return Long.parseLong(rawId);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
