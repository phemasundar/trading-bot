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

    record ZebraCandidate(OptionData shortLeg, OptionData longLeg, double currentPrice) {

        double netDebit() {
            return ((longLeg.getAsk() * 2) - shortLeg.getBid()) * 100;
        }

        double maxLoss() {
            return netDebit();
        }

        double returnOnRisk() {
            return 0;
        }

        double breakEvenPrice() {
            return longLeg.getStrikePrice() + (netDebit() / 100);
        }

        double breakEvenPercentage() {
            return ((breakEvenPrice() - currentPrice) / currentPrice) * 100;
        }
    }
}
