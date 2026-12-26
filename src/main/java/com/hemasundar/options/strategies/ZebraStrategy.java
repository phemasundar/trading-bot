package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.options.models.ZebraFilter;
import com.hemasundar.options.models.ZebraTrade;
import com.hemasundar.services.supabase.IVDataRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Strategy implementation for bullish three-contract ZEBRA (Zero Extrinsic Back Ratio) spreads.
 */
public class ZebraStrategy extends AbstractTwoLegSpreadStrategy<ZebraStrategy.ZebraCandidate> {

    /**
     * Creates a ZEBRA strategy.
     *
     * @param strategyType        strategy type this instance handles
     * @param finnHubAPIs         earnings calendar client
     * @param thinkOrSwimAPIs     Schwab market data client
     * @param ivDataRepository    optional IV history repository
     */
    public ZebraStrategy(StrategyType strategyType,
                         FinnHubAPIs finnHubAPIs,
                         ThinkOrSwimAPIs thinkOrSwimAPIs,
                         Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    protected OptionType optionType() {
        return OptionType.CALL;
    }

    @Override
    protected Stream<ZebraCandidate> generateCandidates(Map<String, List<OptionData>> callMap,
                                                        List<Double> strikes,
                                                        double currentPrice) {
        return IntStream.range(0, strikes.size()).boxed()
                .flatMap(i -> IntStream.range(i + 1, strikes.size()).boxed()
                        .map(j -> createCandidate(callMap, strikes, i, j, currentPrice)))
                .filter(Optional::isPresent)
                .map(Optional::get);
    }

    /**
     * Builds a candidate from the long (lower strike) and short (higher strike) calls at the given strike indexes.
     *
     * @return candidate, or empty when either leg is missing from the option chain
     */
    private Optional<ZebraCandidate> createCandidate(Map<String, List<OptionData>> callMap,
                                                     List<Double> strikes,
                                                     int longIndex,
                                                     int shortIndex,
                                                     double currentPrice) {
        OptionData longLeg = getOption(callMap, strikes.get(longIndex));
        OptionData shortLeg = getOption(callMap, strikes.get(shortIndex));
        if (longLeg == null || shortLeg == null) {
            return Optional.empty();
        }
        return Optional.of(new ZebraCandidate(shortLeg, longLeg, currentPrice));
    }

    @Override
    protected LegFilter resolveShortLegFilter(OptionsStrategyFilter filter) {
        return (filter instanceof ZebraFilter zFilter) ? zFilter.getShortCall() : null;
    }

    @Override
    protected LegFilter resolveLongLegFilter(OptionsStrategyFilter filter) {
        return (filter instanceof ZebraFilter zFilter) ? zFilter.getLongCall() : null;
    }

    @Override
    protected String shortLegDefaultName() {
        return "shortCall";
    }

    @Override
    protected String longLegDefaultName() {
        return "longCall";
    }

    @Override
    protected Function<ZebraCandidate, OptionData> shortLegExtractor() {
        return ZebraCandidate::shortLeg;
    }

    @Override
    protected Function<ZebraCandidate, OptionData> longLegExtractor() {
        return ZebraCandidate::longLeg;
    }

    @Override
    protected TradeSetup buildTradeSetup(ZebraCandidate c) {
        return ZebraTrade.builder()
                .shortCall(c.shortLeg())
                .longCall(c.longLeg())
                .netDebit(c.netDebit())
                .maxLoss(c.maxLoss())
                .breakEvenPrice(c.breakEvenPrice())
                .breakEvenPercentage(c.breakEvenPercentage())
                .returnOnRisk(c.returnOnRisk())
                .currentPrice(c.currentPrice())
                .build();
    }

    /**
     * Candidate ZEBRA position: one short call plus two long calls at the lower strike (2:1 back ratio).
     *
     * @param shortLeg     short call option
     * @param longLeg      long (in-the-money) call option, bought twice
     * @param currentPrice underlying spot price
     */
    record ZebraCandidate(OptionData shortLeg, OptionData longLeg, double currentPrice) {

        /** Net debit in dollars: two long call asks minus one short call bid, times 100. */
        double netDebit() {
            return ((longLeg.getAsk() * 2) - shortLeg.getBid()) * 100;
        }

        /** Maximum loss in dollars, equal to the net debit. */
        double maxLoss() {
            return netDebit();
        }

        /** Return on risk placeholder; always 0 since the upside is not capped. */
        double returnOnRisk() {
            return 0;
        }

        /** Break-even underlying price: long strike plus net debit per share. */
        double breakEvenPrice() {
            return longLeg.getStrikePrice() + (netDebit() / 100);
        }

        /** Break-even distance from the current price as a percentage of the current price. */
        double breakEvenPercentage() {
            return ((breakEvenPrice() - currentPrice) / currentPrice) * 100;
        }
    }
}
