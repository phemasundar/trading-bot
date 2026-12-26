package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CallCreditSpread;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Strategy implementation for bearish two-leg Call Credit Spreads.
 */
public class CallCreditSpreadStrategy extends AbstractTwoLegSpreadStrategy<CallCreditSpreadStrategy.CallSpreadCandidate> {

    /**
     * Creates a Call Credit Spread strategy.
     *
     * @param strategyType     strategy type this instance executes
     * @param finnHubAPIs      earnings/fundamentals API client
     * @param thinkOrSwimAPIs  Schwab market data API client
     * @param ivDataRepository optional IV history repository used for IV-based expressions
     */
    public CallCreditSpreadStrategy(StrategyType strategyType,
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
    protected Stream<CallSpreadCandidate> generateCandidates(Map<String, List<OptionData>> callMap,
                                                             List<Double> strikes,
                                                             double currentPrice) {
        return IntStream.range(0, strikes.size()).boxed()
                .flatMap(i -> IntStream.range(i + 1, strikes.size()).boxed()
                        .map(j -> createCandidate(callMap, strikes, i, j, currentPrice)))
                .filter(Optional::isPresent)
                .map(Optional::get);
    }

    /**
     * Builds a candidate from the short and long strike indices.
     *
     * @return empty if the short strike is at/below the current price or either leg is missing
     */
    private Optional<CallSpreadCandidate> createCandidate(Map<String, List<OptionData>> callMap,
                                                          List<Double> strikes,
                                                          int shortIndex,
                                                          int longIndex,
                                                          double currentPrice) {
        double shortStrike = strikes.get(shortIndex);
        if (shortStrike <= currentPrice) {
            return Optional.empty();
        }
        OptionData shortLeg = getOption(callMap, shortStrike);
        OptionData longLeg = getOption(callMap, strikes.get(longIndex));
        if (shortLeg == null || longLeg == null) {
            return Optional.empty();
        }
        return Optional.of(new CallSpreadCandidate(shortLeg, longLeg, currentPrice));
    }

    @Override
    protected LegFilter resolveShortLegFilter(OptionsStrategyFilter filter) {
        return (filter instanceof CreditSpreadFilter csFilter) ? csFilter.getShortLeg() : null;
    }

    @Override
    protected LegFilter resolveLongLegFilter(OptionsStrategyFilter filter) {
        return (filter instanceof CreditSpreadFilter csFilter) ? csFilter.getLongLeg() : null;
    }

    @Override
    protected String shortLegDefaultName() {
        return "shortLeg";
    }

    @Override
    protected String longLegDefaultName() {
        return "longLeg";
    }

    @Override
    protected Function<CallSpreadCandidate, OptionData> shortLegExtractor() {
        return CallSpreadCandidate::shortLeg;
    }

    @Override
    protected Function<CallSpreadCandidate, OptionData> longLegExtractor() {
        return CallSpreadCandidate::longLeg;
    }

    @Override
    protected void customizeCandidatePipeline(FilterPipeline<CallSpreadCandidate> candidatePipeline,
                                              OptionsStrategyFilter filter) {
        candidatePipeline.step("NET_CREDIT > 0", candidate -> candidate.netCredit() > 0);
    }

    @Override
    protected TradeSetup buildTradeSetup(CallSpreadCandidate c) {
        return CallCreditSpread.builder()
                .shortCall(c.shortLeg())
                .longCall(c.longLeg())
                .netCredit(c.netCredit())
                .maxLoss(c.maxLoss())
                .breakEvenPrice(c.breakEvenPrice())
                .breakEvenPercentage(c.breakEvenPercentage())
                .returnOnRisk(c.returnOnRisk())
                .currentPrice(c.currentPrice())
                .build();
    }

    /**
     * A short call / long call pair (long strike above short) with the underlying price.
     *
     * @param shortLeg     the sold lower-strike call
     * @param longLeg      the bought higher-strike call
     * @param currentPrice underlying price at evaluation time
     */
    record CallSpreadCandidate(OptionData shortLeg, OptionData longLeg, double currentPrice) {

        /** Premium collected (short bid minus long ask) in dollars per contract. */
        double netCredit() {
            return (shortLeg.getBid() - longLeg.getAsk()) * 100;
        }

        /** Distance between the strikes in dollars per contract. */
        double strikeWidth() {
            return (longLeg.getStrikePrice() - shortLeg.getStrikePrice()) * 100;
        }

        /** Strike width minus net credit, in dollars per contract. */
        double maxLoss() {
            return strikeWidth() - netCredit();
        }

        /** Net credit as a percentage of max loss; 0 when max loss is not positive. */
        double returnOnRisk() {
            return (maxLoss() > 0) ? (netCredit() / maxLoss()) * 100 : 0;
        }

        /** Break-even price at expiry: short strike plus net credit per share. */
        double breakEvenPrice() {
            return shortLeg.getStrikePrice() + (netCredit() / 100);
        }

        /** Percent distance from the current price up to the break-even price. */
        double breakEvenPercentage() {
            return ((breakEvenPrice() - currentPrice) / currentPrice) * 100;
        }
    }
}
