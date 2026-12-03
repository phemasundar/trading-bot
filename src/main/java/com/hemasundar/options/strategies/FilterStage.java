package com.hemasundar.options.strategies;

/**
 * Canonical catalog of structural filter stage display names used across option strategies
 * and technical screening logs.
 */
public enum FilterStage {

    TECHNICAL_FILTER("Technical Filter"),
    GENERATED_CANDIDATES("Generated Candidates"),
    DEFAULT_DEBIT_FILTER("Default Debit Filter"),
    WING_WIDTH_RATIO_FILTER("Wing Width Ratio Filter"),
    DEBIT_VS_PRICE_FILTER("Debit vs Price Filter");

    private final String displayName;

    FilterStage(String displayName) {
        this.displayName = displayName;
    }

    /**
     * Returns the human-readable label shown in the Execution Logs UI.
     */
    public String displayName() {
        return displayName;
    }
}
