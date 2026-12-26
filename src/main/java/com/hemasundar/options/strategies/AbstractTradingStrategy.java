package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.expectedmove.ExpectedMoveCalculator;
import com.hemasundar.options.expectedmove.ExpectedMoveResult;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.ExpirationDateKey;
import com.hemasundar.options.models.OptionFilterValueResolver;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.pojos.QuotesResponse.QuoteData;
import com.hemasundar.services.EarningsDataResolver;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.technical.MathExpression;
import com.hemasundar.utils.JavaUtils;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Base template implementation for all {@link TradingStrategy} evaluators, handling
 * upfront earnings fetches, parallel IV/HV volatility expression checks, DTE/expiration
 * filtering, Expected Move waterfall memoization, and unified math-expression evaluation.
 */
@Slf4j
@RequiredArgsConstructor
public abstract class AbstractTradingStrategy implements TradingStrategy {

    @Getter
    private final StrategyType strategyType;

    protected final FinnHubAPIs finnHubAPIs;
    protected final ThinkOrSwimAPIs thinkOrSwimAPIs;

    /**
     * Optional IV repository for IV Rank, IV Percentile, and Current IV lookups (absent when Supabase is disabled).
     */
    protected final Optional<IVDataRepository> ivDataRepository;

    @Getter
    @Setter
    private ExpectedMoveCalculator expectedMoveCalculator = new ExpectedMoveCalculator();

    @Getter
    @Setter
    protected QuotesCache quotesCache;

    @Getter
    @Setter
    protected TechnicalIndicatorCache technicalIndicatorCache;

    @Getter
    @Setter
    protected FilterLogStore filterLogStore = new FilterLogStore();

    @Override
    public List<TradeSetup> findTrades(OptionChainResponse chain, OptionsStrategyFilter filter) {
        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        // Upfront earnings pull before any filter stage
        if (finnHubAPIs != null && StringUtils.isNotBlank(symbol)) {
            try {
                finnHubAPIs.getEarningsByTicker(symbol, LocalDate.now(JavaUtils.APP_ZONE).plusYears(1));
            } catch (Exception e) {
                log.error("[{}] Error fetching upfront earnings data: {}", symbol, e.getMessage());
            }
        }

        // Symbol-level IV/HV volatility math expressions (single cached getIVStats lookup)
        List<MathExpression> ivExpressions = filter != null ? filter.getIvExpressions() : Collections.emptyList();
        if (!StrategyVolatilityResolver.evaluateVolatilityExpressions(
                strategyName, symbol, ivExpressions, ivDataRepository, technicalIndicatorCache, filterLogStore)) {
            return Collections.emptyList();
        }

        int targetDTE = filter != null && filter.getTargetDTE() != null ? filter.getTargetDTE() : 0;
        List<MathExpression> dteExpressions = filter != null ? filter.getDteExpressions() : Collections.emptyList();
        int totalExpiries = 0;
        if (chain.getCallExpDateMap() != null) {
            totalExpiries = chain.getCallExpDateMap().size();
        } else if (chain.getPutExpDateMap() != null) {
            totalExpiries = chain.getPutExpDateMap().size();
        }

        List<String> expiryDates;
        if (CollectionUtils.isNotEmpty(dteExpressions)) {
            List<ExpirationDateKey> currentKeys = Stream.of(chain.getPutExpDateMap(), chain.getCallExpDateMap())
                    .filter(m -> m != null && !m.isEmpty())
                    .flatMap(m -> m.keySet().stream())
                    .distinct()
                    .toList();
            for (MathExpression expr : dteExpressions) {
                List<ExpirationDateKey> nextKeys = currentKeys.stream()
                        .filter(key -> expr.evaluate(Map.of("DTE", (double) key.getDaysToExpiry())::get))
                        .toList();
                filterLogStore.logFilter(strategyName, symbol, expr.toString(), currentKeys.size(), nextKeys.size());
                currentKeys = nextKeys;
            }
            if (targetDTE > 0) {
                String nearest = chain.getExpiryDateBasedOnDTE(targetDTE);
                expiryDates = nearest != null ? List.of(nearest) : Collections.emptyList();
                filterLogStore.logFilter(strategyName, symbol, "targetDTE = " + targetDTE, currentKeys.size(), expiryDates.size());
            } else {
                expiryDates = currentKeys.stream()
                        .sorted(Comparator.comparingInt(ExpirationDateKey::getDaysToExpiry))
                        .map(ExpirationDateKey::getDate)
                        .toList();
            }
        } else if (targetDTE > 0) {
            expiryDates = chain.getExpiryDatesMatching(targetDTE, Collections.emptyList());
            filterLogStore.logFilter(strategyName, symbol, "targetDTE = " + targetDTE, totalExpiries, expiryDates.size());
        } else {
            expiryDates = chain.getExpiryDatesMatching(0, Collections.emptyList());
        }

        if (CollectionUtils.isEmpty(expiryDates)) {
            log.debug("[{}] No expiry dates found for targetDTE={} or expressions={}",
                    symbol, targetDTE, dteExpressions);
            return new ArrayList<>();
        }

        log.debug("[{}] Processing {} expiry dates: {}", symbol, expiryDates.size(), expiryDates);

        List<TradeSetup> allTrades = new ArrayList<>();
        for (String expiryDate : expiryDates) {
            if (filter != null && CollectionUtils.isNotEmpty(filter.getEarningsFilterExpressions())) {
                Map<String, Double> earningsVariables = EarningsDataResolver.resolve(symbol, expiryDate, finnHubAPIs);
                boolean passesEarnings = true;
                for (MathExpression expr : filter.getEarningsFilterExpressions()) {
                    boolean passesThis = expr.evaluate(earningsVariables::get);
                    filterLogStore.logFilter(strategyName, symbol, expiryDate, expr.toString(), 1, passesThis ? 1 : 0);
                    if (!passesThis) {
                        passesEarnings = false;
                        break;
                    }
                }
                if (!passesEarnings) {
                    log.debug("[{}] Skipping expiry {} due to earnings filter condition mismatch", symbol, expiryDate);
                    continue;
                }
            }

            List<TradeSetup> trades = findValidTrades(chain, expiryDate, filter);
            if (CollectionUtils.isNotEmpty(trades)) {
                ExpectedMoveResult emResult = resolveExpectedMove(chain, expiryDate);
                for (TradeSetup trade : trades) {
                    if (trade != null && trade.getExpectedMove() == null) {
                        trade.setExpectedMove(emResult);
                    }
                }
            }
            log.debug("[{}] Found {} trades for expiry {}", symbol, trades.size(), expiryDate);
            allTrades.addAll(trades);
        }

        log.debug("[{}] Total trades found: {}", symbol, allTrades.size());
        return allTrades;
    }

    /**
     * Strategy-specific hook that generates and filters valid {@link TradeSetup} candidates
     * for a single expiration date in {@code chain}.
     *
     * @param chain      option chain response for the underlying symbol
     * @param expiryDate expiration date key to evaluate
     * @param filter     active strategy filter configuration
     * @return valid trade setups for the expiry (empty list if none qualify)
     */
    protected abstract List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
            OptionsStrategyFilter filter);

    /**
     * Returns the display name for this strategy (prefers {@code filter.strategyId} when set).
     */
    public String getStrategyName(OptionsStrategyFilter filter) {
        if (filter != null && StringUtils.isNotBlank(filter.getStrategyId())) {
            return filter.getStrategyId();
        }
        return getStrategyName();
    }

    /**
     * Returns the generic display name for this strategy based on {@link StrategyType}.
     */
    public String getStrategyName() {
        return strategyType.getDisplayName();
    }

    /**
     * Applies math filter expressions configured in the filter to the {@link TradeSetup} pipeline.
     */
    protected FilterPipeline<TradeSetup> applyTradeMathFilterExpressions(
            FilterPipeline<TradeSetup> pipeline,
            OptionsStrategyFilter filter) {
        return applyTradeMathFilterExpressions(pipeline, filter, null, null);
    }

    /**
     * Applies trade-level math filter expressions (including Expected Move expressions) to the
     * {@link TradeSetup} pipeline, lazily resolving and memoizing {@link ExpectedMoveResult}
     * per {@code (chain, expiryDate)} when needed.
     */
    protected FilterPipeline<TradeSetup> applyTradeMathFilterExpressions(
            FilterPipeline<TradeSetup> pipeline,
            OptionsStrategyFilter filter,
            OptionChainResponse chain,
            String expiryDate) {
        if (filter == null || CollectionUtils.isEmpty(filter.getFilterExpressions())) {
            return pipeline;
        }

        for (MathExpression expr : filter.getFilterExpressions()) {
            String left = expr.getLeftVariable() != null ? expr.getLeftVariable().trim().toUpperCase() : "";
            String right = expr.getRightVariable() != null ? expr.getRightVariable().trim() : "";
            boolean isPureLegExpression = left.contains(".")
                    && (StringUtils.isBlank(right)
                        || isNumericLiteral(right)
                        || OptionFilterValueResolver.isSupportedLegVariable(right));

            if (left.equals("DTE")
                    || left.equals("IV_RANK") || left.equals("IV_PERCENTILE")
                    || left.equals("HV_RANK") || left.equals("CURRENT_IV")
                    || left.contains("EARNINGS")
                    || isPureLegExpression) {
                continue;
            }

            pipeline.step(expr.toString(), trade -> {
                if (trade.getExpectedMove() == null && chain != null) {
                    String targetExpiry = StringUtils.isNotBlank(expiryDate) ? expiryDate : trade.getExpiryDate();
                    trade.setExpectedMove(resolveExpectedMove(chain, targetExpiry));
                }
                return expr.evaluate(var -> OptionFilterValueResolver.resolveTradeValue(trade, var));
            });
        }
        return pipeline;
    }

    /**
     * Resolves and caches the 1-standard-deviation {@link ExpectedMoveResult} for {@code (chain, expiryDate)}.
     */
    protected ExpectedMoveResult resolveExpectedMove(OptionChainResponse chain, String expiryDate) {
        return StrategyVolatilityResolver.resolveExpectedMove(
                chain, expiryDate, expectedMoveCalculator, quotesCache, finnHubAPIs, ivDataRepository);
    }

    /**
     * Resolves the latest saved 30-day ATM Current IV percentage for {@code symbol}
     * from {@link IVDataRepository} (requiring {@code >= 20} historical records).
     */
    protected Double resolveCurrentIV(String symbol) {
        return StrategyVolatilityResolver.resolveCurrentIV(symbol, ivDataRepository);
    }

    /**
     * Returns {@code true} if {@code value} parses as a valid {@link Double} literal.
     *
     * @param value candidate numeric string
     * @return {@code true} when parseable as a double, otherwise {@code false}
     */
    private static boolean isNumericLiteral(String value) {
        try {
            Double.parseDouble(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Applies leg-level math filter expressions to the candidate {@link FilterPipeline}.
     */
    protected <C> FilterPipeline<C> applyLegFilterExpressions(
            FilterPipeline<C> pipeline,
            LegFilter legFilter,
            String defaultLegName,
            Function<C, OptionChainResponse.OptionData> legExtractor) {
        if (legFilter == null || CollectionUtils.isEmpty(legFilter.getFilterExpressions())) {
            return pipeline;
        }
        String prefix = StringUtils.isNotBlank(legFilter.getLegName())
                ? legFilter.getLegName() : defaultLegName;

        for (MathExpression expr : legFilter.getFilterExpressions()) {
            String left = expr.getLeftVariable();
            String stepName;
            if (left != null && left.contains(".")) {
                stepName = expr.toString();
            } else if (StringUtils.isNotBlank(prefix)) {
                stepName = prefix + "." + expr.toString();
            } else {
                stepName = expr.toString();
            }
            pipeline.step(stepName, candidate -> {
                OptionChainResponse.OptionData leg = legExtractor.apply(candidate);
                return leg != null && expr.evaluate(var -> OptionFilterValueResolver.resolveLegValue(leg, var));
            });
        }
        return pipeline;
    }
}
