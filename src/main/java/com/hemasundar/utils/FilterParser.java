package com.hemasundar.utils;

import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionFilterValueResolver;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.technical.MathExpression;
import lombok.experimental.UtilityClass;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Parses generic API/YAML filter maps into strongly-typed {@link OptionsStrategyFilter}
 * subclasses and compiles mathematical filter expressions for strategy, earnings, and leg scopes.
 */
@UtilityClass
public class FilterParser {

    private static final Set<String> INT_FIELDS = Set.of(
            "targetDTE", "topTradesCount");

    private static final Set<String> DOUBLE_FIELDS = Set.of(
            "priceVsMaxDebitRatio", "marginInterestRate", "savingsInterestRate");

    private static final Set<String> STRING_LIST_FIELDS = Set.of(
            "conditions", "includeOnly", "excludeIf", "relaxationPriority", "sortPriority");

    private static final Set<String> LEG_KEYS = Set.of(
            "shortLeg", "shortPut", "shortCall", "longLeg", "longPut", "longCall",
            "putShortLeg", "putLongLeg", "callShortLeg", "callLongLeg",
            "leg1Long", "leg2Short", "leg3Long");

    /**
     * Converts a raw JSON/request filter map into the strategy-specific {@link OptionsStrategyFilter}
     * subclass and initializes compiled root, earnings, and leg expressions.
     *
     * @param type      target strategy type (determines concrete filter subclass)
     * @param filterMap raw request or YAML filter properties
     * @return populated and expression-initialized {@link OptionsStrategyFilter}
     * @throws NumberFormatException if any numeric filter field contains an unparseable string
     */
    public static OptionsStrategyFilter buildFilter(StrategyType type, Map<String, Object> filterMap) {
        Class<? extends OptionsStrategyFilter> targetClass = type != null
                ? type.createFilter().getClass()
                : OptionsStrategyFilter.class;
        if (MapUtils.isEmpty(filterMap)) {
            return JavaUtils.convertValue(Map.of(), targetClass);
        }

        Map<String, Object> normalized = normalizeMap(filterMap, false);
        OptionsStrategyFilter filter = JavaUtils.convertValue(normalized, targetClass);
        initFilterExpressions(filter);
        return filter;
    }

    /**
     * Initializes mathematical filter expressions, earnings expressions, and leg expressions
     * on the given filter from its configured string conditions.
     *
     * @param filter the options strategy filter to initialize
     */
    public static void initFilterExpressions(OptionsStrategyFilter filter) {
        if (filter == null) {
            return;
        }

        if (CollectionUtils.isNotEmpty(filter.getConditions())) {
            List<MathExpression> parsed = parseAndValidate(filter.getConditions(), false, "filter conditions");
            if (CollectionUtils.isEmpty(filter.getFilterExpressions())) {
                filter.setFilterExpressions(parsed);
            } else {
                appendUnique(filter.getFilterExpressions(), parsed);
            }
        }

        if (filter.getEarningsFilters() != null) {
            for (String key : filter.getEarningsFilters().keySet()) {
                if (!"conditions".equals(key)) {
                    throw new IllegalArgumentException(
                            "Unsupported filter parameter in earningsFilters: '" + key + "'");
                }
            }
            Object earningsConditions = filter.getEarningsFilters().get("conditions");
            if (earningsConditions != null) {
                List<String> stringRules = toStringList(earningsConditions);
                if (CollectionUtils.isNotEmpty(stringRules)) {
                    List<MathExpression> parsed = parseAndValidate(stringRules, false, "earnings filter conditions");
                    if (CollectionUtils.isEmpty(filter.getEarningsFilterExpressions())) {
                        filter.setEarningsFilterExpressions(parsed);
                    } else {
                        appendUnique(filter.getEarningsFilterExpressions(), parsed);
                    }
                }
            }
        }

        if (filter.getFilterExpressions() != null) {
            if (filter.getEarningsFilterExpressions() == null) {
                filter.setEarningsFilterExpressions(new ArrayList<>());
            }
            for (MathExpression expr : filter.getFilterExpressions()) {
                String left = StringUtils.defaultString(expr.getLeftVariable()).toUpperCase();
                String right = StringUtils.defaultString(expr.getRightVariable()).toUpperCase();
                if ((left.contains("EARNINGS") || right.contains("EARNINGS"))
                        && !filter.getEarningsFilterExpressions().contains(expr)) {
                    filter.getEarningsFilterExpressions().add(expr);
                }
            }
        }

        filter.initLegs((leg, name) -> {
            setLegNameIfPresent(leg, name);
            initLegExpressions(leg);
        });

        routeLegExpressions(filter);
    }

    @SuppressWarnings("unchecked")
    /**
     * Normalizes a raw filter map: drops null values, coerces known int/double/string-list fields,
     * and recursively normalizes leg sub-maps (tagging each with its {@code legName}).
     *
     * @param source     raw filter properties
     * @param isLegScope true when normalizing the contents of a leg map (nested leg keys are not expanded)
     * @return new ordered map with normalized values
     */
    private static Map<String, Object> normalizeMap(Map<String, Object> source, boolean isLegScope) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : source.entrySet()) {
            String key = entry.getKey();
            Object val = entry.getValue();
            if (val == null) {
                continue;
            }
            if (!isLegScope && LEG_KEYS.contains(key)) {
                if (!(val instanceof Map<?, ?> legMap)) {
                    throw new IllegalArgumentException(
                            "Invalid leg filter '" + key + "': expected an object with 'conditions'");
                }
                Map<String, Object> normalizedLeg = normalizeMap((Map<String, Object>) legMap, true);
                normalizedLeg.putIfAbsent("legName", key);
                result.put(key, normalizedLeg);
                continue;
            }
            if (STRING_LIST_FIELDS.contains(key)) {
                result.put(key, toStringList(val));
            } else if (INT_FIELDS.contains(key)) {
                result.put(key, toInt(key, val));
            } else if (DOUBLE_FIELDS.contains(key)) {
                result.put(key, toDouble(key, val));
            } else {
                result.put(key, val);
            }
        }
        return result;
    }

    /**
     * Parses condition strings into {@link MathExpression}s and validates their variables.
     *
     * @param rules           condition strings to parse
     * @param isLegCondition  true to validate against leg-scoped variables
     * @param scope           human-readable scope name used in error messages
     * @return parsed expressions, one per rule
     * @throws IllegalStateException    if any rule fails to parse
     * @throws IllegalArgumentException if an expression references an unknown variable
     */
    private static List<MathExpression> parseAndValidate(List<String> rules, boolean isLegCondition, String scope) {
        for (String rule : rules) {
            if (StringUtils.isBlank(rule)) {
                throw new IllegalArgumentException("Condition in " + scope + " cannot be blank");
            }
        }
        List<MathExpression> parsed = MathExpressionParser.parseRules(rules);
        if (parsed.size() != rules.size()) {
            throw new IllegalArgumentException(String.format(
                    "Failed to parse all %s: expected %d expressions from %s, but got %d",
                    scope, rules.size(), rules, parsed.size()));
        }
        for (int i = 0; i < parsed.size(); i++) {
            validateConditionVariables(parsed.get(i), rules.get(i), isLegCondition);
        }
        return parsed;
    }

    /** Appends each parsed expression to the target list unless an equal expression is already present. */
    private static void appendUnique(List<MathExpression> target, List<MathExpression> parsed) {
        for (MathExpression expr : parsed) {
            if (!target.contains(expr)) {
                target.add(expr);
            }
        }
    }

    /** Sets the leg's name when the leg exists and has no name yet. */
    private static void setLegNameIfPresent(LegFilter leg, String name) {
        if (leg != null && StringUtils.isBlank(leg.getLegName())) {
            leg.setLegName(name);
        }
    }

    /** Parses and validates a leg's string conditions and merges them into its filter expressions. */
    private static void initLegExpressions(LegFilter leg) {
        if (leg == null || CollectionUtils.isEmpty(leg.getConditions())) {
            return;
        }
        List<MathExpression> parsed = parseAndValidate(leg.getConditions(), true, "leg conditions");
        if (CollectionUtils.isEmpty(leg.getFilterExpressions())) {
            leg.setFilterExpressions(parsed);
        } else {
            appendUnique(leg.getFilterExpressions(), parsed);
        }
    }

    /**
     * Verifies the left (and non-numeric right) variables of an expression are supported by
     * {@link OptionFilterValueResolver}.
     *
     * @param expr           parsed expression (ignored if null)
     * @param rule           original rule text, used in error messages
     * @param isLegCondition true to check the left variable against leg-scoped variables
     * @throws IllegalArgumentException if a variable is unknown
     */
    private static void validateConditionVariables(MathExpression expr, String rule, boolean isLegCondition) {
        if (expr == null) {
            return;
        }
        String left = expr.getLeftVariable();
        if (isLegCondition) {
            if (!OptionFilterValueResolver.isSupportedLegVariable(left)) {
                throw new IllegalArgumentException("Unknown leg filter variable '" + left + "' in condition: " + rule);
            }
        } else if (!OptionFilterValueResolver.isSupportedVariable(left)) {
            throw new IllegalArgumentException("Unknown filter variable '" + left + "' in condition: " + rule);
        }
        String right = expr.getRightVariable();
        if (StringUtils.isNotBlank(right) && !isNumeric(right) && !OptionFilterValueResolver.isSupportedVariable(right)) {
            throw new IllegalArgumentException("Unknown filter variable '" + right + "' on right side of condition: " + rule);
        }
    }

    /** Returns true if the string parses as a double. */
    private static boolean isNumeric(String str) {
        try {
            Double.parseDouble(str);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Copies root-level expressions with a dotted leg prefix (e.g. {@code SHORT_LEG.DELTA}) into the
     * matching leg's expressions with the prefix stripped. Expressions comparing against non-leg
     * variables stay in the trade pipeline only.
     */
    private static void routeLegExpressions(OptionsStrategyFilter filter) {
        if (CollectionUtils.isEmpty(filter.getFilterExpressions())) {
            return;
        }
        for (MathExpression expr : filter.getFilterExpressions()) {
            String left = expr.getLeftVariable();
            if (left == null || !left.contains(".")) {
                continue;
            }
            String right = expr.getRightVariable();
            if (StringUtils.isNotBlank(right)
                    && !isNumeric(right.trim())
                    && !OptionFilterValueResolver.isSupportedLegVariable(right)) {
                // Keep cross-scope expressions (e.g. SHORT_LEG.STRIKE_PRICE <= LOWER_EXPECTED_MOVE_PRICE) in tradePipeline
                continue;
            }
            String[] parts = left.split("\\.", 2);
            String cleanPrefix = parts[0].toUpperCase().replace("_", "");
            MathExpression legExpr = MathExpression.builder()
                    .leftVariable(parts[1])
                    .operator(expr.getOperator())
                    .rightVariable(expr.getRightVariable())
                    .rightScale(expr.getRightScale())
                    .rightOffset(expr.getRightOffset())
                    .build();

            LegFilter targetLeg = filter.getOrCreateLegByPrefix(cleanPrefix);
            if (targetLeg != null) {
                if (targetLeg.getFilterExpressions() == null) {
                    targetLeg.setFilterExpressions(new ArrayList<>());
                }
                if (!targetLeg.getFilterExpressions().contains(legExpr)) {
                    targetLeg.getFilterExpressions().add(legExpr);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    /** Converts a list or comma-separated string into a list of trimmed, non-blank strings. */
    private static List<String> toStringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(Object::toString).collect(Collectors.toList());
        }
        return Arrays.stream(value.toString().split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList());
    }

    /** Coerces a number or numeric string to int. */
    private static int toInt(String key, Object value) {
        try {
            return value instanceof Number num ? num.intValue() : Integer.parseInt(value.toString());
        } catch (NumberFormatException e) {
            throw new NumberFormatException("Invalid numeric value for '" + key + "': " + value);
        }
    }

    /** Coerces a number or numeric string to double. */
    private static double toDouble(String key, Object value) {
        try {
            return value instanceof Number num ? num.doubleValue() : Double.parseDouble(value.toString());
        } catch (NumberFormatException e) {
            throw new NumberFormatException("Invalid numeric value for '" + key + "': " + value);
        }
    }
}
