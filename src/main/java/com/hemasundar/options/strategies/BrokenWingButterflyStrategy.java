package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.BrokenWingButterfly;
import com.hemasundar.options.models.BrokenWingButterflyFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Strategy implementation for 3-leg asymmetric Call Broken Wing Butterfly setups.
 */
@Slf4j
public class BrokenWingButterflyStrategy extends AbstractTradingStrategy {

    public BrokenWingButterflyStrategy(StrategyType strategyType,
                                       FinnHubAPIs finnHubAPIs,
                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                       Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                               OptionsStrategyFilter filter) {
        Map<String, List<OptionData>> callMap = chain.getOptionDataForASpecificExpiryDate(
                OptionType.CALL, expiryDate);

        if (MapUtils.isEmpty(callMap)) {
            return new ArrayList<>();
        }

        LegFilter leg1Filter = (filter instanceof BrokenWingButterflyFilter bwbFilter) ? bwbFilter.getLeg1Long() : null;
        LegFilter leg2Filter = (filter instanceof BrokenWingButterflyFilter bwbFilter) ? bwbFilter.getLeg2Short() : null;
        LegFilter leg3Filter = (filter instanceof BrokenWingButterflyFilter bwbFilter) ? bwbFilter.getLeg3Long() : null;

        List<Double> sortedStrikes = callMap.keySet().stream()
                .map(Double::parseDouble)
                .sorted()
                .toList();

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        List<BWBCandidate> candidates = generateCandidates(callMap, sortedStrikes, chain.getUnderlyingPrice()).toList();
        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                candidates.size(), candidates.size());

        FilterPipeline<BWBCandidate> candidatePipeline = FilterPipeline
                .<BWBCandidate>forContext(filterLogStore, strategyName, symbol, expiryDate);

        applyLegFilterExpressions(candidatePipeline, leg1Filter, "leg1Long", BWBCandidate::leg1);
        applyLegFilterExpressions(candidatePipeline, leg2Filter, "leg2Short", BWBCandidate::leg2);
        applyLegFilterExpressions(candidatePipeline, leg3Filter, "leg3Long", BWBCandidate::leg3);

        candidatePipeline.step(FilterStage.DEFAULT_DEBIT_FILTER, defaultDebitFilter())
                .step(FilterStage.WING_WIDTH_RATIO_FILTER, wingWidthRatioFilter());

        if (filter != null && filter.getPriceVsMaxDebitRatio() != null) {
            candidatePipeline.step(FilterStage.DEBIT_VS_PRICE_FILTER, debitVsPriceFilter(filter));
        }

        List<BWBCandidate> survived = candidatePipeline.run(candidates);
        List<TradeSetup> mapped = survived.stream()
                .map(c -> buildTradeSetup(c, callMap, sortedStrikes))
                .toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(filterLogStore, strategyName, symbol, expiryDate);

        List<TradeSetup> result = applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
        log.debug("[BWB] Found {} valid trades", result.size());
        return result;
    }

    private Stream<BWBCandidate> generateCandidates(Map<String, List<OptionData>> callMap,
                                                    List<Double> strikes,
                                                    double currentPrice) {
        return IntStream.range(0, strikes.size()).boxed()
                .flatMap(i -> IntStream.range(i + 1, strikes.size()).boxed()
                        .flatMap(j -> {
                            double maxUpperWing = 2.0 * (strikes.get(j) - strikes.get(i));
                            return IntStream.range(j + 1, strikes.size())
                                    .takeWhile(k -> (strikes.get(k) - strikes.get(j)) <= maxUpperWing)
                                    .mapToObj(k -> createCandidate(callMap, strikes, i, j, k, currentPrice));
                        }))
                .filter(Optional::isPresent)
                .map(Optional::get);
    }

    private Optional<BWBCandidate> createCandidate(Map<String, List<OptionData>> callMap,
                                                   List<Double> strikes,
                                                   int i, int j, int k,
                                                   double currentPrice) {
        OptionData leg1 = getOption(callMap, strikes.get(i));
        OptionData leg2 = getOption(callMap, strikes.get(j));
        OptionData leg3 = getOption(callMap, strikes.get(k));
        if (leg1 == null || leg2 == null || leg3 == null) {
            return Optional.empty();
        }
        return Optional.of(new BWBCandidate(leg1, leg2, leg3, currentPrice));
    }

    private OptionData getOption(Map<String, List<OptionData>> map, Double strike) {
        List<OptionData> options = map.get(String.valueOf(strike));
        return CollectionUtils.isEmpty(options) ? null : options.get(0);
    }

    private Predicate<BWBCandidate> defaultDebitFilter() {
        return candidate -> {
            double leg1Cost = candidate.leg1().getAsk() * 100;
            return candidate.totalDebit() < leg1Cost / 2;
        };
    }

    private Predicate<BWBCandidate> wingWidthRatioFilter() {
        return candidate -> candidate.upperWingWidth() <= (2 * candidate.lowerWingWidth());
    }

    private Predicate<BWBCandidate> debitVsPriceFilter(OptionsStrategyFilter filter) {
        return candidate -> {
            if (filter.getPriceVsMaxDebitRatio() == null) {
                return true;
            }
            double maxAllowedDebit = candidate.currentPrice() * filter.getPriceVsMaxDebitRatio();
            return candidate.totalDebit() < maxAllowedDebit;
        };
    }

    private double calculateUpperBreakevenDelta(double upperBreakeven,
                                                Map<String, List<OptionData>> callMap,
                                                List<Double> sortedStrikes) {
        Double nearestStrike = null;
        double minDiff = Double.MAX_VALUE;
        for (Double strike : sortedStrikes) {
            double diff = Math.abs(strike - upperBreakeven);
            if (diff < minDiff) {
                minDiff = diff;
                nearestStrike = strike;
            }
        }
        if (nearestStrike == null) {
            return Double.NaN;
        }
        OptionData optionAtBE = getOption(callMap, nearestStrike);
        return optionAtBE != null ? Math.abs(optionAtBE.getAbsDelta()) : Double.NaN;
    }

    private TradeSetup buildTradeSetup(BWBCandidate c,
                                       Map<String, List<OptionData>> callMap,
                                       List<Double> sortedStrikes) {
        return BrokenWingButterfly.builder()
                .leg1LongCall(c.leg1())
                .leg2ShortCalls(c.leg2())
                .leg3LongCall(c.leg3())
                .lowerWingWidth(c.lowerWingWidth())
                .upperWingWidth(c.upperWingWidth())
                .totalDebit(c.totalDebit())
                .maxLossUpside(c.maxLossUpside())
                .maxLossDownside(c.maxLossDownside())
                .maxLoss(c.maxLoss())
                .returnOnRisk(c.returnOnRisk())
                .currentPrice(c.currentPrice())
                .breakEvenPrice(c.breakEvenPrice())
                .breakEvenPercentage(c.breakEvenPercentage())
                .upperBreakEvenPrice(c.upperBreakevenPrice())
                .upperBreakEvenPercentage(c.upperBreakevenPercentage())
                .upperBreakEvenDelta(calculateUpperBreakevenDelta(c.upperBreakevenPrice(), callMap, sortedStrikes))
                .build();
    }

    private record BWBCandidate(OptionData leg1, OptionData leg2, OptionData leg3, double currentPrice) {

        double lowerWingWidth() {
            return (leg2.getStrikePrice() - leg1.getStrikePrice()) * 100;
        }

        double upperWingWidth() {
            return (leg3.getStrikePrice() - leg2.getStrikePrice()) * 100;
        }

        double totalDebit() {
            return (leg1.getAsk() + leg3.getAsk() - (leg2.getBid() * 2)) * 100;
        }

        double maxLossUpside() {
            return (upperWingWidth() - lowerWingWidth()) + totalDebit();
        }

        double maxLossDownside() {
            return totalDebit();
        }

        double maxLoss() {
            return Math.max(maxLossUpside(), maxLossDownside());
        }

        double maxProfit() {
            return lowerWingWidth() - totalDebit();
        }

        double returnOnRisk() {
            return (maxProfit() > 0 && maxLoss() > 0) ? (maxProfit() / maxLoss()) * 100 : 0;
        }

        double breakEvenPrice() {
            return leg1.getStrikePrice() + (totalDebit() / 100);
        }

        double breakEvenPercentage() {
            return ((breakEvenPrice() - currentPrice) / currentPrice) * 100;
        }

        double upperBreakevenPrice() {
            return leg2.getStrikePrice() + ((lowerWingWidth() - totalDebit()) / 100.0);
        }

        double upperBreakevenPercentage() {
            return ((upperBreakevenPrice() - currentPrice) / currentPrice) * 100;
        }
    }
}
