package com.hemasundar.technical;

/**
 * Base interface for all technical analysis indicator descriptors.
 * Implementations can be combined using {@link TechnicalFilterChain}.
 */
public interface TechnicalFilter {

    /**
     * @return The name of this filter for logging/display purposes
     */
    String getFilterName();
}
