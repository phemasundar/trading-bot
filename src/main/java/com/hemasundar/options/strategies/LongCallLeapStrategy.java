package com.hemasundar.options.strategies;

import com.hemasundar.options.models.*;
import com.hemasundar.technical.MathExpression;
import lombok.extern.log4j.Log4j2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.SupabaseService;

/**
 * Unified Long Call LEAP strategy.
 * Supports both strict filtering and Top N ranked results with progressive
 * relaxation.
 */
@Log4j2
public class LongCallLeapStrategy extends AbstractTradingStrategy {

    /**
     * Constructs a Long Call LEAP strategy evaluator supporting strict filtering and top-N progressive relaxation.
     *
     * @param strategyType    strategy type identifier
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     */
    public LongCallLeapStrategy(StrategyType strategyType,
                               FinnHubAPIs finnHubAPIs,
                               ThinkOrSwimAPIs thinkOrSwimAPIs,
                               Optional<SupabaseService> supabaseService) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    @Override
    public List<TradeSetup> findTrades(OptionChainResponse chain, OptionsStrategyFilter filter) {
        // Step 1: Find strict trades using the base strategy logic (findValidTrades)
        List<TradeSetup> strictTrades = super.findTrades(chain, filter);
        log.debug("[{}] Found {} trades with strict filters", chain.getSymbol(), strictTrades.size());

        // Step 2: Identify target N from filter
        Integer topTradesCount = null;
        if (filter instanceof LongCallLeapFilter leapFilter) {
            topTradesCount = leapFilter.getTopTradesCount();
        }

        // Case A: No limit set - return all strict trades (sorted using strategy preference)
        if (topTradesCount == null) {
            log.debug("[{}] No topTradesCount limit set. Returning all {} strict trades.",
                    chain.getSymbol(), strictTrades.size());
            return getTopNTrades(strictTrades, Integer.MAX_VALUE, filter);
        }

        // Case B: Limit set - apply Top N logic with optional relaxation
        int topN = topTradesCount;
        log.debug("[{}] Finding Top {} Long LEAP trades", chain.getSymbol(), topN);

        // If we already have enough trades meeting strict criteria, return them
        if (strictTrades.size() >= topN) {
            return getTopNTrades(strictTrades, topN, filter);
        }

        // Step 3: Progressive relaxation
        List<String> relaxationOrder = getRelaxationPriority(filter);

        if (CollectionUtils.isEmpty(relaxationOrder)) {
            // No relaxation configured - return whatever strict results we found
            log.debug("[{}] No relaxationPriority configured. Returning {} strict trades (target was {})",
                    chain.getSymbol(), strictTrades.size(), topN);
            return getTopNTrades(strictTrades, topN, filter);
        }

        // Progressive relaxation is enabled
        log.debug("[{}] Applying progressive relaxation with order: {}", chain.getSymbol(), relaxationOrder);
        List<TradeSetup> allTrades = new ArrayList<>(strictTrades);

        // Apply relaxation levels based on configured priority until target N is reached
        for (int i = 0; i < relaxationOrder.size() && allTrades.size() < topN; i++) {
            String filterToRelax = relaxationOrder.get(i);
            log.debug("[{}] Applying relaxation level {} ({})", chain.getSymbol(), i + 1, filterToRelax);

            List<TradeSetup> relaxedTrades = findTradesWithRelaxation(chain, filter, relaxationOrder.subList(0, i + 1));
            allTrades = combineAndDeduplicate(allTrades, relaxedTrades);
            log.debug("[{}] Total trades after level {}: {}", chain.getSymbol(), i + 1, allTrades.size());
        }

        // Sort and return top N from the combined (strict + relaxed) list
        return getTopNTrades(allTrades, topN, filter);
    }

    @Override
    protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
            OptionsStrategyFilter filter) {

        Map<String, List<OptionChainResponse.OptionData>> callMap = chain.getOptionDataForASpecificExpiryDate(
                OptionType.CALL, expiryDate);

        if (MapUtils.isEmpty(callMap))
            return new ArrayList<>();

        // Flatten the map to get all calls for this expiry
        List<OptionChainResponse.OptionData> calls = callMap.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toList());

        // Get leg filter if available
        LegFilter finalLongCallFilter = (filter instanceof LongCallLeapFilter)
                ? ((LongCallLeapFilter) filter).getLongCall()
                : null;

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        // Build all candidates
        List<LeapCandidate> allCandidates = calls.stream()
                .map(call -> createCandidate(call, chain.getUnderlyingPrice(), chain.getDividendYield(), filter))
                .filter(Optional::isPresent)
                .map(Optional::get)
                .toList();
        FilterLogStore.getInstance().logFilter(strategyName, symbol, expiryDate, FilterStage.GENERATED_CANDIDATES.displayName(), calls.size(), allCandidates.size());

        FilterPipeline<LeapCandidate> candidatePipeline = FilterPipeline
                .<LeapCandidate>forContext(strategyName, symbol, expiryDate);

        if (hasLegacyDelta(finalLongCallFilter)) {
            candidatePipeline.step(FilterStage.DELTA_FILTER, deltaFilter(finalLongCallFilter));
        }
        if (hasLegacyPremium(finalLongCallFilter)) {
            candidatePipeline.step(FilterStage.LEG_PREMIUM_FILTER, legPremiumFilter(finalLongCallFilter));
        }
        if (hasLegacyVolume(finalLongCallFilter)) {
            candidatePipeline.step(FilterStage.VOLUME_FILTER, volumeFilter(finalLongCallFilter));
        }
        if (hasLegacyOpenInterest(finalLongCallFilter)) {
            candidatePipeline.step(FilterStage.OPEN_INTEREST_FILTER, openInterestFilter(finalLongCallFilter));
        }
        if (hasLegacyVolatility(finalLongCallFilter)) {
            candidatePipeline.step(FilterStage.LEG_VOLATILITY_FILTER, volatilityFilter(finalLongCallFilter));
        }

        applyLegFilterExpressions(candidatePipeline, finalLongCallFilter, "longCall", LeapCandidate::call);

        if (filter.getMaxOptionPricePercent() != null) {
            candidatePipeline.step(FilterStage.PREMIUM_LIMIT_FILTER, premiumLimitFilter(filter));
        }
        if (filter.getMaxLossLimit() != null) {
            candidatePipeline.step(FilterStage.MAX_LOSS_FILTER, maxLossFilter(filter));
        }
        if (filter.getMaxCAGRForBreakEven() != null) {
            candidatePipeline.step(FilterStage.CAGR_FILTER, cagrFilter(filter));
        }
        if (filter instanceof LongCallLeapFilter leapFilter && leapFilter.getMinCostSavingsPercent() != null) {
            candidatePipeline.step(FilterStage.COST_SAVINGS_FILTER, costSavingsFilter(filter));
        }
        if (filter.getMaxTotalDebit() != null) {
            candidatePipeline.step(FilterStage.DEBIT_LIMIT_FILTER, candidate -> filter.passesDebitLimit(candidate.callPremium() * 100));
        }

        List<LeapCandidate> survived = candidatePipeline.run(allCandidates);

        List<TradeSetup> mapped = survived.stream().map(this::buildTradeSetup).toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(strategyName, symbol, expiryDate);

        if (filter.getMaxNetExtrinsicValueToPricePercentage() != null) {
            tradePipeline.step(FilterStage.MAX_EXTRINSIC_VALUE_FILTER, commonMaxNetExtrinsicValueToPricePercentageFilter(filter));
        }
        if (filter.getMinNetExtrinsicValueToPricePercentage() != null) {
            tradePipeline.step(FilterStage.MIN_EXTRINSIC_VALUE_FILTER, commonMinNetExtrinsicValueToPricePercentageFilter(filter));
        }
        if (filter.getMaxBreakEvenPercentage() != null) {
            tradePipeline.step(FilterStage.BREAK_EVEN_FILTER, trade -> filter.passesMaxBreakEvenPercentage(trade.getBreakEvenPercentage()));
        }

        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }

    private Optional<LeapCandidate> createCandidate(OptionChainResponse.OptionData call,
            double currentPrice, double dividendYield, OptionsStrategyFilter filter) {

        double callPremium = call.getAsk();
        double strikePrice = call.getStrikePrice();
        int dte = call.getDaysToExpiration();

        // Extrinsic Value = Ask - (Underlying - Strike)
        // Only for ITM calls. If OTM, Extrinsic = Ask.
        double intrinsic = Math.max(0, currentPrice - strikePrice);
        double extrinsic = callPremium - intrinsic;

        double marginRate = filter.getMarginInterestRate() != null ? filter.getMarginInterestRate() : 0.0;
        double savingsRate = filter.getSavingsInterestRate() != null ? filter.getSavingsInterestRate() : 0.0;

        double marginInterestAmountPerStock = 0.5 * currentPrice * (marginRate / 100.0)
                * (dte / 365.0);
        double dividendAmountPerStock = currentPrice * (dividendYield / 100.0) * (dte / 365.0);
        double actualMoneySpentFromPocketPerStock = 0.5 * currentPrice;

        double costOfOptionBuyingPerStock = extrinsic + dividendAmountPerStock;

        double moneySpentExtraFromPocketPerStockForBuyingStock = actualMoneySpentFromPocketPerStock - callPremium;
        double interestEarningOnExtraMoneySpentForBuyingStock = moneySpentExtraFromPocketPerStockForBuyingStock
                * (savingsRate / 100) * (dte / 365.0);
        double costOfBuyingPerStock = marginInterestAmountPerStock + interestEarningOnExtraMoneySpentForBuyingStock;

        double breakEven = strikePrice + callPremium;
        double breakEvenPct = ((breakEven - currentPrice) / currentPrice) * 100;

        double yearsToExpiration = dte / 365.0;
        double growthFactor = 1 + (breakEvenPct / 100.0);
        double breakevenCAGR = (Math.pow(growthFactor, 1.0 / yearsToExpiration) - 1) * 100.0;

        // Calculate cost savings percentage: how much cheaper is option vs stock
        double costSavingsPercent = 0.0;
        if (costOfBuyingPerStock > 0) {
            costSavingsPercent = ((costOfBuyingPerStock - costOfOptionBuyingPerStock) / costOfBuyingPerStock) * 100.0;
        }

        return Optional.of(new LeapCandidate(
                call,
                currentPrice,
                dividendYield,
                callPremium,
                strikePrice,
                dte,
                extrinsic,
                costOfOptionBuyingPerStock,
                costOfBuyingPerStock,
                filter.getMarginInterestRate() != null ? filter.getMarginInterestRate() : 0.0,
                breakEvenPct,
                breakevenCAGR,
                costSavingsPercent));
    }

    private TradeSetup buildTradeSetup(LeapCandidate c) {
        double netCredit = -c.callPremium() * 100; // Debit
        double breakEven = c.strikePrice() + c.callPremium();

        return LongCallLeap.builder()
                .longCall(c.call())
                .optionPrice(c.callPremium())
                .breakEvenPrice(breakEven)
                .breakEvenPercentage(c.breakEvenPct())
                .extrinsicValue(c.extrinsic() * 100) // per-contract to match maxLoss
                .finalCostOfOption(c.costOfOptionBuyingPerStock())
                .finalCostOfBuying(c.costOfBuyingPerStock())
                .dividendYield(c.dividendYield())
                .interestRatePaidForMargin(c.marginInterestRate())
                .netCredit(netCredit)
                .maxLoss(c.callPremium() * 100)
                .currentPrice(c.currentPrice())
                .costSavingsPercent(c.costSavingsPercent())
                .breakevenCAGR(c.breakevenCAGR())
                .build();
    }

    /**
     * Gets the relaxation priority from filter configuration.
     */
    private List<String> getRelaxationPriority(OptionsStrategyFilter filter) {
        if (filter instanceof LongCallLeapFilter leapFilter) {
            return leapFilter.getRelaxationPriority();
        }
        return null;
    }

    /**
     * Finds trades with relaxed filters.
     */
    private List<TradeSetup> findTradesWithRelaxation(OptionChainResponse chain,
            OptionsStrategyFilter filter,
            List<String> filtersToRelax) {
        if (!(filter instanceof LongCallLeapFilter originalFilter)) {
            return new ArrayList<>();
        }

        boolean relaxCAGR = filtersToRelax.contains("maxCAGRForBreakEven") || filtersToRelax.contains("BREAKEVEN_CAGR");
        boolean relaxOptionPrice = filtersToRelax.contains("maxOptionPricePercent") || filtersToRelax.contains("OPTION_PRICE_PCT");
        boolean relaxCostSavings = filtersToRelax.contains("minCostSavingsPercent") || filtersToRelax.contains("COST_SAVINGS_PCT");

        List<MathExpression> relaxedExprs = originalFilter.getFilterExpressions() == null ? null :
                originalFilter.getFilterExpressions().stream()
                        .filter(expr -> {
                            String var = expr.getLeftVariable() != null ? expr.getLeftVariable().toUpperCase() : "";
                            if (relaxCAGR && "BREAKEVEN_CAGR".equalsIgnoreCase(var)) return false;
                            if (relaxOptionPrice && "OPTION_PRICE_PCT".equalsIgnoreCase(var)) return false;
                            if (relaxCostSavings && "COST_SAVINGS_PCT".equalsIgnoreCase(var)) return false;
                            return true;
                        })
                        .collect(Collectors.toList());

        LongCallLeapFilter relaxedFilter = LongCallLeapFilter.builder()
                .minDTE(filter.getMinDTE())
                .maxDTE(filter.getMaxDTE())
                .targetDTE(filter.getTargetDTE())
                .marginInterestRate(filter.getMarginInterestRate())
                .savingsInterestRate(filter.getSavingsInterestRate())
                .maxLossLimit(filter.getMaxLossLimit())
                .maxCAGRForBreakEven(relaxCAGR ? null : originalFilter.getMaxCAGRForBreakEven())
                .maxOptionPricePercent(relaxOptionPrice ? null : originalFilter.getMaxOptionPricePercent())
                .longCall(originalFilter.getLongCall())
                .minCostSavingsPercent(relaxCostSavings ? null : originalFilter.getMinCostSavingsPercent())
                .filterExpressions(relaxedExprs != null ? new ArrayList<>(relaxedExprs) : new ArrayList<>())
                .build();

        return super.findTrades(chain, relaxedFilter);
    }

    /**
     * Combines lists and removes duplicates.
     */
    private List<TradeSetup> combineAndDeduplicate(List<TradeSetup> list1, List<TradeSetup> list2) {
        List<TradeSetup> combined = new ArrayList<>(list1);

        for (TradeSetup trade : list2) {
            if (trade instanceof LongCallLeap relaxedLeap) {
                boolean isDuplicate = list1.stream()
                        .filter(t -> t instanceof LongCallLeap)
                        .map(t -> (LongCallLeap) t)
                        .anyMatch(strictLeap -> strictLeap.getExpiryDate().equals(relaxedLeap.getExpiryDate()) &&
                                strictLeap.getLongCall().getStrikePrice() == relaxedLeap.getLongCall()
                                        .getStrikePrice());

                if (!isDuplicate) {
                    combined.add(trade);
                }
            }
        }

        return combined;
    }

    /**
     * Sorts trades by priority criteria and returns top N.
     */
    private List<TradeSetup> getTopNTrades(List<TradeSetup> trades, int topN, OptionsStrategyFilter filter) {
        // Get sort priority from filter or use default
        List<String> sortOrder = null;
        if (filter instanceof LongCallLeapFilter leapFilter) {
            sortOrder = leapFilter.getSortPriority();
        }
        
        if (CollectionUtils.isEmpty(sortOrder)) {
            sortOrder = getDefaultSortPriority();
        }

        // Build dynamic comparator
        Comparator<LongCallLeap> comparator = buildSortComparator(sortOrder);

        return trades.stream()
                .filter(t -> t instanceof LongCallLeap)
                .map(t -> (LongCallLeap) t)
                .sorted(comparator)
                .limit(topN)
                .collect(Collectors.toList());
    }

    private List<String> getDefaultSortPriority() {
        return Arrays.asList(
                "daysToExpiration",
                "costSavingsPercent",
                "optionPricePercent",
                "breakevenCAGR");
    }

    private Comparator<LongCallLeap> buildSortComparator(List<String> sortOrder) {
        Comparator<LongCallLeap> comparator = null;

        for (String field : sortOrder) {
            Comparator<LongCallLeap> fieldComparator = getComparatorForField(field);
            comparator = (comparator == null) ? fieldComparator : comparator.thenComparing(fieldComparator);
        }

        return comparator != null ? comparator : Comparator.comparingInt(LongCallLeap::getDaysToExpiration).reversed();
    }

    private Comparator<LongCallLeap> getComparatorForField(String field) {
        return switch (field) {
            case "daysToExpiration" -> Comparator.comparingInt(LongCallLeap::getDaysToExpiration).reversed();
            case "costSavingsPercent" -> Comparator.comparingDouble(LongCallLeap::getCostSavingsPercent).reversed();
            case "optionPricePercent" -> Comparator.comparingDouble(LongCallLeap::getOptionPricePercent);
            case "breakevenCAGR" -> Comparator.comparingDouble(LongCallLeap::getBreakevenCAGR);
            default -> {
                log.warn("Unknown sort field: {}. Using daysToExpiration.", field);
                yield Comparator.comparingInt(LongCallLeap::getDaysToExpiration).reversed();
            }
        };
    }

    // ========== FILTER PREDICATES ==========

    private Predicate<LeapCandidate> deltaFilter(LegFilter filter) {
        return c -> LegFilter.passesDelta(filter, c.call());
    }

    private Predicate<LeapCandidate> legPremiumFilter(LegFilter filter) {
        return c -> LegFilter.passesPremium(filter, c.call());
    }

    private Predicate<LeapCandidate> volumeFilter(LegFilter filter) {
        return c -> LegFilter.passesVolume(filter, c.call());
    }

    private Predicate<LeapCandidate> openInterestFilter(LegFilter filter) {
        return c -> LegFilter.passesOpenInterest(filter, c.call());
    }

    private Predicate<LeapCandidate> volatilityFilter(LegFilter filter) {
        return c -> LegFilter.passesVolatility(filter, c.call());
    }

    private Predicate<LeapCandidate> premiumLimitFilter(OptionsStrategyFilter filter) {
        return c -> {
            if (filter.getMaxOptionPricePercent() == null) {
                return true; // No limit
            }
            double maxPrice = c.currentPrice() * (filter.getMaxOptionPricePercent() / 100.0);
            return c.callPremium() <= maxPrice;
        };
    }

    private Predicate<LeapCandidate> maxLossFilter(OptionsStrategyFilter filter) {
        return c -> {
            double maxLoss = c.callPremium() * 100; // Max loss for Long Call LEAP
            return filter.passesMaxLoss(maxLoss);
        };
    }

    private Predicate<LeapCandidate> cagrFilter(OptionsStrategyFilter filter) {
        return c -> {
            if (filter.getMaxCAGRForBreakEven() == null) {
                return true;
            }
            return c.breakevenCAGR() <= filter.getMaxCAGRForBreakEven();
        };
    }

    private Predicate<LeapCandidate> costSavingsFilter(OptionsStrategyFilter filter) {
        return c -> {
            // Only apply if filter is LongCallLeapFilter and minCostSavingsPercent is explicitly set
            if (filter instanceof LongCallLeapFilter leapFilter) {
                Double minSavings = leapFilter.getMinCostSavingsPercent();
                if (minSavings != null) {
                    return c.costSavingsPercent() >= minSavings;
                }
            }
            return true; // No user input for this, pass all trades
        };
    }

    // ========== CANDIDATE RECORD ==========

    private record LeapCandidate(
            OptionChainResponse.OptionData call,
            double currentPrice,
            double dividendYield,
            double callPremium,
            double strikePrice,
            int dte,
            double extrinsic,
            double costOfOptionBuyingPerStock,
            double costOfBuyingPerStock,
            double marginInterestRate,
            double breakEvenPct,
            double breakevenCAGR,
            double costSavingsPercent) {
    }
}
