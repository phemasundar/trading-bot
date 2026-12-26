package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.LongCallLeap;
import com.hemasundar.options.models.LongCallLeapFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import com.hemasundar.technical.MathExpression;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Unified Long Call LEAP strategy supporting strict expression filtering and
 * Top-N ranked results with progressive relaxation.
 */
@Slf4j
public class LongCallLeapStrategy extends AbstractTradingStrategy {

    /**
     * Creates a Long Call LEAP strategy.
     *
     * @param strategyType      strategy type (expected {@link StrategyType#LONG_CALL_LEAP})
     * @param finnHubAPIs       earnings/fundamentals API client
     * @param thinkOrSwimAPIs   Schwab option chain API client
     * @param ivDataRepository  optional IV history repository
     */
    public LongCallLeapStrategy(StrategyType strategyType,
                                FinnHubAPIs finnHubAPIs,
                                ThinkOrSwimAPIs thinkOrSwimAPIs,
                                Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    public List<TradeSetup> findTrades(OptionChainResponse chain, OptionsStrategyFilter filter) {
        List<TradeSetup> strictTrades = super.findTrades(chain, filter);
        log.debug("[{}] Found {} trades with strict filters", chain.getSymbol(), strictTrades.size());

        Integer topTradesCount = (filter instanceof LongCallLeapFilter leapFilter)
                ? leapFilter.getTopTradesCount()
                : (filter != null ? filter.getTopTradesCount() : null);

        if (topTradesCount == null) {
            return getTopNTrades(strictTrades, Integer.MAX_VALUE, filter);
        }

        int topN = topTradesCount;
        if (strictTrades.size() >= topN) {
            return getTopNTrades(strictTrades, topN, filter);
        }

        List<String> relaxationOrder = getRelaxationPriority(filter);
        if (CollectionUtils.isEmpty(relaxationOrder)) {
            return getTopNTrades(strictTrades, topN, filter);
        }

        List<TradeSetup> allTrades = new ArrayList<>(strictTrades);
        for (int i = 0; i < relaxationOrder.size() && allTrades.size() < topN; i++) {
            List<TradeSetup> relaxedTrades = findTradesWithRelaxation(chain, filter, relaxationOrder.subList(0, i + 1));
            allTrades = combineAndDeduplicate(allTrades, relaxedTrades);
        }

        return getTopNTrades(allTrades, topN, filter);
    }

    @Override
    protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                               OptionsStrategyFilter filter) {
        Map<String, List<OptionData>> callMap = chain.getOptionDataForASpecificExpiryDate(
                OptionType.CALL, expiryDate);

        if (MapUtils.isEmpty(callMap)) {
            return new ArrayList<>();
        }

        List<OptionData> calls = callMap.values().stream()
                .flatMap(List::stream)
                .toList();

        LegFilter finalLongCallFilter = (filter instanceof LongCallLeapFilter leapFilter)
                ? leapFilter.getLongCall()
                : null;

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        List<LeapCandidate> allCandidates = calls.stream()
                .map(call -> createCandidate(call, chain.getUnderlyingPrice(), chain.getDividendYield(), filter))
                .toList();
        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                calls.size(), allCandidates.size());

        FilterPipeline<LeapCandidate> candidatePipeline = FilterPipeline
                .<LeapCandidate>forContext(filterLogStore, strategyName, symbol, expiryDate);
        applyLegFilterExpressions(candidatePipeline, finalLongCallFilter, "longCall", LeapCandidate::call);

        List<LeapCandidate> survived = candidatePipeline.run(allCandidates);
        List<TradeSetup> mapped = survived.stream().map(this::buildTradeSetup).toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(filterLogStore, strategyName, symbol, expiryDate);

        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }

    /**
     * Computes LEAP economics for a single call: extrinsic value, margin/dividend/savings-adjusted
     * cost of option vs. buying stock on margin, break-even %, break-even CAGR and cost savings %.
     * Missing margin/savings rates are treated as 0.
     */
    private LeapCandidate createCandidate(OptionData call,
                                          double currentPrice,
                                          double dividendYield,
                                          OptionsStrategyFilter filter) {
        double callPremium = call.getAsk();
        double strikePrice = call.getStrikePrice();
        int dte = call.getDaysToExpiration();

        double intrinsic = Math.max(0, currentPrice - strikePrice);
        double extrinsic = callPremium - intrinsic;

        double marginRate = filter != null && filter.getMarginInterestRate() != null ? filter.getMarginInterestRate() : 0.0;
        double savingsRate = filter != null && filter.getSavingsInterestRate() != null ? filter.getSavingsInterestRate() : 0.0;

        double marginInterestAmountPerStock = 0.5 * currentPrice * (marginRate / 100.0) * (dte / 365.0);
        double dividendAmountPerStock = currentPrice * (dividendYield / 100.0) * (dte / 365.0);
        double actualMoneySpentFromPocketPerStock = 0.5 * currentPrice;

        double costOfOptionBuyingPerStock = extrinsic + dividendAmountPerStock;
        double moneySpentExtraFromPocketPerStockForBuyingStock = actualMoneySpentFromPocketPerStock - callPremium;
        double interestEarningOnExtraMoneySpentForBuyingStock = moneySpentExtraFromPocketPerStockForBuyingStock
                * (savingsRate / 100.0) * (dte / 365.0);
        double costOfBuyingPerStock = marginInterestAmountPerStock + interestEarningOnExtraMoneySpentForBuyingStock;

        double breakEven = strikePrice + callPremium;
        double breakEvenPct = ((breakEven - currentPrice) / currentPrice) * 100;

        double yearsToExpiration = dte / 365.0;
        double growthFactor = 1 + (breakEvenPct / 100.0);
        double breakevenCAGR = (Math.pow(growthFactor, 1.0 / yearsToExpiration) - 1) * 100.0;

        double costSavingsPercent = costOfBuyingPerStock > 0
                ? ((costOfBuyingPerStock - costOfOptionBuyingPerStock) / costOfBuyingPerStock) * 100.0
                : 0.0;

        return new LeapCandidate(
                call,
                currentPrice,
                dividendYield,
                callPremium,
                strikePrice,
                dte,
                extrinsic,
                costOfOptionBuyingPerStock,
                costOfBuyingPerStock,
                marginRate,
                breakEvenPct,
                breakevenCAGR,
                costSavingsPercent);
    }

    /** Maps a filtered {@link LeapCandidate} to a {@link LongCallLeap} trade setup (net credit is the negative premium x 100). */
    private TradeSetup buildTradeSetup(LeapCandidate c) {
        double netCredit = -c.callPremium() * 100;
        double breakEven = c.strikePrice() + c.callPremium();

        return LongCallLeap.builder()
                .longCall(c.call())
                .optionPrice(c.callPremium())
                .breakEvenPrice(breakEven)
                .breakEvenPercentage(c.breakEvenPct())
                .extrinsicValue(c.extrinsic() * 100)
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

    /** Returns the ordered filter names that may be relaxed, or {@code null} when the filter is not a {@link LongCallLeapFilter}. */
    private List<String> getRelaxationPriority(OptionsStrategyFilter filter) {
        if (filter instanceof LongCallLeapFilter leapFilter) {
            return leapFilter.getRelaxationPriority();
        }
        return null;
    }

    /**
     * Re-runs the strict search with the expressions for the given filters (break-even CAGR, option price %,
     * cost savings %) removed.
     *
     * @param filtersToRelax filter names/variables to drop from the expression list
     * @return trades matching the relaxed filter; empty if the filter is not a {@link LongCallLeapFilter}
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

        List<MathExpression> relaxedExprs = originalFilter.getFilterExpressions() == null ? new ArrayList<>() :
                originalFilter.getFilterExpressions().stream()
                        .filter(expr -> {
                            String var = expr.getLeftVariable() != null ? expr.getLeftVariable().toUpperCase() : "";
                            if (relaxCAGR && "BREAKEVEN_CAGR".equalsIgnoreCase(var)) {
                                return false;
                            }
                            if (relaxOptionPrice && "OPTION_PRICE_PCT".equalsIgnoreCase(var)) {
                                return false;
                            }
                            if (relaxCostSavings && "COST_SAVINGS_PCT".equalsIgnoreCase(var)) {
                                return false;
                            }
                            return true;
                        })
                        .collect(Collectors.toList());

        LongCallLeapFilter relaxedFilter = LongCallLeapFilter.builder()
                .strategyId(originalFilter.getStrategyId())
                .targetDTE(originalFilter.getTargetDTE())
                .marginInterestRate(originalFilter.getMarginInterestRate())
                .savingsInterestRate(originalFilter.getSavingsInterestRate())
                .longCall(originalFilter.getLongCall())
                .earningsFilterExpressions(originalFilter.getEarningsFilterExpressions())
                .filterExpressions(relaxedExprs)
                .build();

        return super.findTrades(chain, relaxedFilter);
    }

    /** Merges two trade lists, adding relaxed LEAPs from {@code list2} only if no trade in {@code list1} has the same expiry and strike. */
    private List<TradeSetup> combineAndDeduplicate(List<TradeSetup> list1, List<TradeSetup> list2) {
        List<TradeSetup> combined = new ArrayList<>(list1);

        for (TradeSetup trade : list2) {
            if (trade instanceof LongCallLeap relaxedLeap) {
                boolean isDuplicate = list1.stream()
                        .filter(t -> t instanceof LongCallLeap)
                        .map(t -> (LongCallLeap) t)
                        .anyMatch(strictLeap -> strictLeap.getExpiryDate().equals(relaxedLeap.getExpiryDate())
                                && strictLeap.getLongCall().getStrikePrice() == relaxedLeap.getLongCall().getStrikePrice());

                if (!isDuplicate) {
                    combined.add(trade);
                }
            }
        }
        return combined;
    }

    /** Sorts LEAP trades by the filter's sort priority (or the default) and returns at most {@code topN}. */
    private List<TradeSetup> getTopNTrades(List<TradeSetup> trades, int topN, OptionsStrategyFilter filter) {
        List<String> sortOrder = (filter instanceof LongCallLeapFilter leapFilter)
                ? leapFilter.getSortPriority()
                : null;

        if (CollectionUtils.isEmpty(sortOrder)) {
            sortOrder = getDefaultSortPriority();
        }

        Comparator<LongCallLeap> comparator = buildSortComparator(sortOrder);
        return trades.stream()
                .filter(t -> t instanceof LongCallLeap)
                .map(t -> (LongCallLeap) t)
                .sorted(comparator)
                .limit(topN)
                .collect(Collectors.toList());
    }

    /** Default sort fields: DTE, cost savings %, option price %, break-even CAGR. */
    private List<String> getDefaultSortPriority() {
        return Arrays.asList(
                "daysToExpiration",
                "costSavingsPercent",
                "optionPricePercent",
                "breakevenCAGR");
    }

    /** Chains per-field comparators in the given order; falls back to longest DTE first when empty. */
    private Comparator<LongCallLeap> buildSortComparator(List<String> sortOrder) {
        Comparator<LongCallLeap> comparator = null;
        for (String field : sortOrder) {
            Comparator<LongCallLeap> fieldComparator = getComparatorForField(field);
            comparator = (comparator == null) ? fieldComparator : comparator.thenComparing(fieldComparator);
        }
        return comparator != null ? comparator : Comparator.comparingInt(LongCallLeap::getDaysToExpiration).reversed();
    }

    /** Returns the comparator for a sort field name; unknown fields log a warning and sort by DTE descending. */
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

    /** Intermediate per-call LEAP metrics computed before filters are applied. */
    private record LeapCandidate(
            OptionData call,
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
