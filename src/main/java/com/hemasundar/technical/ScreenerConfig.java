package com.hemasundar.technical;

import lombok.Builder;
import lombok.Getter;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Map;

/**
 * Configuration for a technical stock screener encapsulating the screener type,
 * target securities universe, indicator/condition filter chain, and UI filter metadata.
 */
@Getter
@Builder
public class ScreenerConfig {

    /**
     * The screener type (enum value).
     */
    private final ScreenerType screenerType;

    /**
     * Optional custom display name.
     */
    private final String alias;

    /**
     * Markdown description file path.
     */
    private final String descriptionFile;

    /**
     * List of stock tickers to run the screener against.
     */
    private final List<String> securities;

    /**
     * Filter chain containing indicators and conditions defining what to screen for.
     */
    private final TechnicalFilterChain filterChain;

    /**
     * Fundamental filter conditions (e.g. Market Cap).
     * Parsed from the {@code fundamentalFilters} block in strategies-config.yml.
     */
    private final FundamentalFilterConditions fundamentalConditions;

    /**
     * Raw filter configuration map (including technicalFilters, securitiesFile, etc.)
     * used to populate filter details in screener results.
     */
    private final Map<String, Object> filterConfig;

    /**
     * Helper to get conditions from the filter chain.
     */
    public TechFilterConditions getConditions() {
        return filterChain != null ? filterChain.getConditions() : null;
    }

    /**
     * Gets the display name from the alias if present, otherwise screener type.
     */
    public String getName() {
        return StringUtils.isNotBlank(alias) ? alias : screenerType.toString();
    }
}
