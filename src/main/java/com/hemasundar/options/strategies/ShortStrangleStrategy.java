package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.ShortStrangle;
import com.hemasundar.options.models.ShortStrangleFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strategy implementation for a Short Strangle selling one OTM put and one OTM call per expiry.
 */
public class ShortStrangleStrategy extends AbstractTradingStrategy {

    public ShortStrangleStrategy(StrategyType strategyType,
                                 FinnHubAPIs finnHubAPIs,
                                 ThinkOrSwimAPIs thinkOrSwimAPIs,
                                 Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                               OptionsStrategyFilter filter) {
        Map<String, List<OptionData>> putMap = chain.getOptionDataForASpecificExpiryDate(
                OptionType.PUT, expiryDate);
        Map<String, List<OptionData>> callMap = chain.getOptionDataForASpecificExpiryDate(
                OptionType.CALL, expiryDate);

        if (MapUtils.isEmpty(putMap) || MapUtils.isEmpty(callMap)) {
            return new ArrayList<>();
        }

        LegFilter putShortLegFilter = (filter instanceof ShortStrangleFilter strangleFilter) ? strangleFilter.getPutShortLeg() : null;
        LegFilter callShortLegFilter = (filter instanceof ShortStrangleFilter strangleFilter) ? strangleFilter.getCallShortLeg() : null;

        List<OptionData> putCandidates = putMap.values().stream()
                .filter(list -> !CollectionUtils.isEmpty(list))
                .map(list -> list.get(0))
                .toList();

        List<OptionData> callCandidates = callMap.values().stream()
                .filter(list -> !CollectionUtils.isEmpty(list))
                .map(list -> list.get(0))
                .toList();

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        FilterPipeline<OptionData> putPipeline = FilterPipeline
                .<OptionData>forContext(filterLogStore, strategyName, symbol, expiryDate);
        applyLegFilterExpressions(putPipeline, putShortLegFilter, "putShortLeg", p -> p);
        List<OptionData> survivedPuts = putPipeline.run(putCandidates);

        FilterPipeline<OptionData> callPipeline = FilterPipeline
                .<OptionData>forContext(filterLogStore, strategyName, symbol, expiryDate);
        applyLegFilterExpressions(callPipeline, callShortLegFilter, "callShortLeg", c -> c);
        List<OptionData> survivedCalls = callPipeline.run(callCandidates);

        List<ShortStrangleCandidate> combinations = new ArrayList<>();
        double currentPrice = chain.getUnderlyingPrice();

        for (OptionData put : survivedPuts) {
            for (OptionData call : survivedCalls) {
                if (put.getStrikePrice() >= call.getStrikePrice()) {
                    continue;
                }
                combinations.add(new ShortStrangleCandidate(put, call, currentPrice));
            }
        }

        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                combinations.size(), combinations.size());

        FilterPipeline<ShortStrangleCandidate> combinationPipeline = FilterPipeline
                .<ShortStrangleCandidate>forContext(filterLogStore, strategyName, symbol, expiryDate)
                .step("NET_CREDIT > 0", c -> c.netCredit() > 0);

        List<ShortStrangleCandidate> survivedCombinations = combinationPipeline.run(combinations);
        List<TradeSetup> mapped = survivedCombinations.stream().map(this::buildTradeSetup).toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(filterLogStore, strategyName, symbol, expiryDate);

        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }

    private TradeSetup buildTradeSetup(ShortStrangleCandidate c) {
        return ShortStrangle.builder()
                .shortPut(c.shortPut())
                .shortCall(c.shortCall())
                .netCredit(c.netCredit())
                .maxLoss(c.maxLoss())
                .currentPrice(c.currentPrice())
                .lowerBreakEven(c.lowerBreakEven())
                .upperBreakEven(c.upperBreakEven())
                .lowerBreakEvenPercentage(c.lowerBreakEvenPercentage())
                .upperBreakEvenPercentage(c.upperBreakEvenPercentage())
                .returnOnRisk(c.returnOnRisk())
                .build();
    }

    private record ShortStrangleCandidate(OptionData shortPut, OptionData shortCall, double currentPrice) {

        double netCredit() {
            return (shortPut.getBid() + shortCall.getBid()) * 100;
        }

        double maxLoss() {
            double notional = Math.max(shortPut.getStrikePrice(), shortCall.getStrikePrice()) * 100;
            return Math.max(notional - netCredit(), 0);
        }

        double returnOnRisk() {
            return maxLoss() > 0 ? (netCredit() / maxLoss()) * 100 : 0;
        }

        double lowerBreakEven() {
            return shortPut.getStrikePrice() - (shortPut.getBid() + shortCall.getBid());
        }

        double upperBreakEven() {
            return shortCall.getStrikePrice() + (shortPut.getBid() + shortCall.getBid());
        }

        double lowerBreakEvenPercentage() {
            return currentPrice > 0
                    ? ((currentPrice - lowerBreakEven()) / currentPrice) * 100
                    : 0;
        }

        double upperBreakEvenPercentage() {
            return currentPrice > 0
                    ? ((upperBreakEven() - currentPrice) / currentPrice) * 100
                    : 0;
        }
    }
}
