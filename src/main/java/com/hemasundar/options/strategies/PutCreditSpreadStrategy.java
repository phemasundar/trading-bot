package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.PutCreditSpread;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Strategy implementation for bullish two-leg Put Credit Spreads.
 */
public class PutCreditSpreadStrategy extends AbstractTwoLegSpreadStrategy<PutCreditSpreadStrategy.PutSpreadCandidate> {

    /**
     * Creates a put credit spread strategy.
     *
     * @param strategyType     strategy type identifier
     * @param finnHubAPIs      FinnHub client (earnings data)
     * @param thinkOrSwimAPIs  Schwab market data client
     * @param ivDataRepository optional repository for IV statistics
     */
    public PutCreditSpreadStrategy(StrategyType strategyType,
                                   FinnHubAPIs finnHubAPIs,
                                   ThinkOrSwimAPIs thinkOrSwimAPIs,
                                   Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    protected OptionType optionType() {
        return OptionType.PUT;
    }

    @Override
    protected Stream<PutSpreadCandidate> generateCandidates(Map<String, List<OptionData>> putMap,
                                                            List<Double> strikes,
                                                            double currentPrice) {
        return IntStream.range(0, strikes.size()).boxed()
                .flatMap(i -> IntStream.range(0, i).boxed()
                        .map(j -> createCandidate(putMap, strikes, i, j, currentPrice)))
                .filter(Optional::isPresent)
                .map(Optional::get);
    }

    /**
     * Builds a candidate from the short and long put at the given strike indices.
     *
     * @return the candidate, or empty if either leg is missing from the chain
     */
    private Optional<PutSpreadCandidate> createCandidate(Map<String, List<OptionData>> putMap,
                                                         List<Double> strikes,
                                                         int shortIndex,
                                                         int longIndex,
                                                         double currentPrice) {
        OptionData shortLeg = getOption(putMap, strikes.get(shortIndex));
        OptionData longLeg = getOption(putMap, strikes.get(longIndex));
        if (shortLeg == null || longLeg == null) {
            return Optional.empty();
        }
        return Optional.of(new PutSpreadCandidate(shortLeg, longLeg, currentPrice));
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
    protected Function<PutSpreadCandidate, OptionData> shortLegExtractor() {
        return PutSpreadCandidate::shortLeg;
    }

    @Override
    protected Function<PutSpreadCandidate, OptionData> longLegExtractor() {
        return PutSpreadCandidate::longLeg;
    }

    @Override
    protected void customizeCandidatePipeline(FilterPipeline<PutSpreadCandidate> candidatePipeline,
                                              OptionsStrategyFilter filter) {
        candidatePipeline.step("NET_CREDIT > 0", candidate -> candidate.netCredit() > 0);
    }

    @Override
    protected TradeSetup buildTradeSetup(PutSpreadCandidate c) {
        return PutCreditSpread.builder()
                .shortPut(c.shortLeg())
                .longPut(c.longLeg())
                .netCredit(c.netCredit())
                .maxLoss(c.maxLoss())
                .breakEvenPrice(c.breakEvenPrice())
                .breakEvenPercentage(c.breakEvenPercentage())
                .returnOnRisk(c.returnOnRisk())
                .currentPrice(c.currentPrice())
                .build();
    }

    /**
     * Candidate put credit spread pairing a short put with a lower-strike long put.
     *
     * @param shortLeg     short (sold) put
     * @param longLeg      long (bought) protective put
     * @param currentPrice current underlying price
     */
    record PutSpreadCandidate(OptionData shortLeg, OptionData longLeg, double currentPrice) {

        /** Net credit per contract in dollars (short bid minus long ask, times 100). */
        double netCredit() {
            return (shortLeg.getBid() - longLeg.getAsk()) * 100;
        }

        /** Strike width per contract in dollars. */
        double strikeWidth() {
            return (shortLeg.getStrikePrice() - longLeg.getStrikePrice()) * 100;
        }

        /** Maximum loss per contract in dollars (strike width minus net credit). */
        double maxLoss() {
            return strikeWidth() - netCredit();
        }

        /** Return on risk as a percentage (net credit / max loss); 0 when max loss is not positive. */
        double returnOnRisk() {
            return (maxLoss() > 0) ? (netCredit() / maxLoss()) * 100 : 0;
        }

        /** Break-even underlying price (short strike minus net credit per share). */
        double breakEvenPrice() {
            return shortLeg.getStrikePrice() - (netCredit() / 100);
        }

        /** Percentage distance of the break-even price below the current price. */
        double breakEvenPercentage() {
            return ((currentPrice - breakEvenPrice()) / currentPrice) * 100;
        }
    }
}
