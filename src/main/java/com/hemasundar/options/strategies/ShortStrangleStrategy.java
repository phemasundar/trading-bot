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

    /**
     * Creates a Short Strangle strategy.
     *
     * @param strategyType       strategy type this instance executes
     * @param finnHubAPIs        earnings/fundamentals API client
     * @param thinkOrSwimAPIs    Schwab market data API client
     * @param ivDataRepository   optional IV history repository used for IV-based expressions
     */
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

    /**
     * Maps a surviving strangle candidate to a {@link ShortStrangle} trade setup with its computed economics.
     *
     * @param c the filtered candidate
     * @return the populated trade setup
     */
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

    /**
     * A short put / short call pair with the underlying price, exposing the combined trade economics.
     *
     * @param shortPut     the sold OTM put
     * @param shortCall    the sold OTM call
     * @param currentPrice underlying price at evaluation time
     */
    private record ShortStrangleCandidate(OptionData shortPut, OptionData shortCall, double currentPrice) {

        /** Total premium collected (put bid + call bid) in dollars per contract pair. */
        double netCredit() {
            return (shortPut.getBid() + shortCall.getBid()) * 100;
        }

        /** Notional exposure of the higher short strike minus net credit, floored at zero. */
        double maxLoss() {
            double notional = Math.max(shortPut.getStrikePrice(), shortCall.getStrikePrice()) * 100;
            return Math.max(notional - netCredit(), 0);
        }

        /** Net credit as a percentage of max loss; 0 when max loss is not positive. */
        double returnOnRisk() {
            return maxLoss() > 0 ? (netCredit() / maxLoss()) * 100 : 0;
        }

        /** Downside break-even price: short put strike minus total premium per share. */
        double lowerBreakEven() {
            return shortPut.getStrikePrice() - (shortPut.getBid() + shortCall.getBid());
        }

        /** Upside break-even price: short call strike plus total premium per share. */
        double upperBreakEven() {
            return shortCall.getStrikePrice() + (shortPut.getBid() + shortCall.getBid());
        }

        /** Percent distance from the current price down to the lower break-even; 0 if price is not positive. */
        double lowerBreakEvenPercentage() {
            return currentPrice > 0
                    ? ((currentPrice - lowerBreakEven()) / currentPrice) * 100
                    : 0;
        }

        /** Percent distance from the current price up to the upper break-even; 0 if price is not positive. */
        double upperBreakEvenPercentage() {
            return currentPrice > 0
                    ? ((upperBreakEven() - currentPrice) / currentPrice) * 100
                    : 0;
        }
    }
}
