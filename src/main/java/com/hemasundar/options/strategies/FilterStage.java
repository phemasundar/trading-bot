package com.hemasundar.options.strategies;

/**
 * Canonical catalog of structural filter stage display names used across option strategies
 * and technical screening logs.
 */
public enum FilterStage {

    /** Filter applied to symbols before candidate generation based on technical indicators. */
    TECHNICAL_FILTER("Technical Filter"),
    /** Initial count of option candidates generated before any filtering. */
    GENERATED_CANDIDATES("Generated Candidates"),
    /** Built-in filter on debit paid for debit strategies. */
    DEFAULT_DEBIT_FILTER("Default Debit Filter"),
    /** Filter on the wing width ratio of butterfly-style strategies. */
    WING_WIDTH_RATIO_FILTER("Wing Width Ratio Filter"),
    /** Filter comparing the debit against the underlying price. */
    DEBIT_VS_PRICE_FILTER("Debit vs Price Filter");

    private final String displayName;

    /** Creates a stage with the given display name. */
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
