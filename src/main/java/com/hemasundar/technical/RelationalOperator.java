package com.hemasundar.technical;

import java.util.function.BiPredicate;

/**
 * Binary comparison operators supported in dynamic mathematical filter expressions.
 */
public enum RelationalOperator {
    GREATER_THAN_OR_EQUAL(">=", (a, b) -> a >= b),
    LESS_THAN_OR_EQUAL("<=", (a, b) -> a <= b),
    EQUAL("==", (a, b) -> Math.abs(a - b) < 0.0001),
    GREATER_THAN(">", (a, b) -> a > b),
    LESS_THAN("<", (a, b) -> a < b);

    private final String symbol;
    private final BiPredicate<Double, Double> evaluator;

    /**
     * Resolves a relational operator from its symbol (e.g. ">=", "<").
     *
     * @param symbol operator symbol
     * @return matching operator
     * @throws IllegalArgumentException if the symbol is unknown
     */
    public static RelationalOperator fromSymbol(String symbol) {
        for (RelationalOperator op : values()) {
            if (op.symbol.equals(symbol)) {
                return op;
            }
        }
        throw new IllegalArgumentException("Unknown relational operator symbol: " + symbol);
    }

    RelationalOperator(String symbol, BiPredicate<Double, Double> evaluator) {
        this.symbol = symbol;
        this.evaluator = evaluator;
    }

    /**
     * Returns the operator token as written in expression strings (for example {@code >=}).
     *
     * @return string representation of this operator
     */
    public String getSymbol() {
        return symbol;
    }

    /**
     * Evaluates this comparison operator against left-hand and right-hand numeric values.
     *
     * @param actual evaluated left-hand operand value
     * @param target evaluated right-hand operand value
     * @return {@code true} if the comparison holds
     */
    public boolean evaluate(double actual, double target) {
        return evaluator.test(actual, target);
    }
}
