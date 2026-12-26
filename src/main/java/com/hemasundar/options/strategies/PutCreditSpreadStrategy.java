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

    record PutSpreadCandidate(OptionData shortLeg, OptionData longLeg, double currentPrice) {

        double netCredit() {
            return (shortLeg.getBid() - longLeg.getAsk()) * 100;
        }

        double strikeWidth() {
            return (shortLeg.getStrikePrice() - longLeg.getStrikePrice()) * 100;
        }

        double maxLoss() {
            return strikeWidth() - netCredit();
        }

        double returnOnRisk() {
            return (maxLoss() > 0) ? (netCredit() / maxLoss()) * 100 : 0;
        }

        double breakEvenPrice() {
            return shortLeg.getStrikePrice() - (netCredit() / 100);
        }

        double breakEvenPercentage() {
            return ((currentPrice - breakEvenPrice()) / currentPrice) * 100;
        }
    }
}
