package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.ShortPut;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Strategy implementation for a single-leg Short Put (naked / cash-secured put).
 */
public class ShortPutStrategy extends AbstractTradingStrategy {

    /**
     * Creates a Short Put strategy.
     *
     * @param strategyType     strategy type (expected {@link StrategyType#SHORT_PUT})
     * @param finnHubAPIs      earnings/fundamentals API client
     * @param thinkOrSwimAPIs  Schwab option chain API client
     * @param ivDataRepository optional IV history repository
     */
    public ShortPutStrategy(StrategyType strategyType,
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

        if (MapUtils.isEmpty(putMap)) {
            return new ArrayList<>();
        }

        LegFilter shortLegFilter = (filter instanceof CreditSpreadFilter csFilter) ? csFilter.getShortLeg() : null;

        List<ShortPutCandidate> candidates = putMap.values().stream()
                .filter(list -> !CollectionUtils.isEmpty(list))
                .map(list -> new ShortPutCandidate(list.get(0), chain.getUnderlyingPrice()))
                .toList();

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                candidates.size(), candidates.size());

        FilterPipeline<ShortPutCandidate> candidatePipeline = FilterPipeline
                .<ShortPutCandidate>forContext(filterLogStore, strategyName, symbol, expiryDate);

        applyLegFilterExpressions(candidatePipeline, shortLegFilter, "shortLeg", ShortPutCandidate::shortLeg);
        candidatePipeline.step("NET_CREDIT > 0", c -> c.netCredit() > 0);

        List<ShortPutCandidate> survived = candidatePipeline.run(candidates);
        List<TradeSetup> mapped = survived.stream().map(this::buildTradeSetup).toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(filterLogStore, strategyName, symbol, expiryDate);

        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }

    /** Maps a surviving candidate to a {@link ShortPut} trade setup. */
    private TradeSetup buildTradeSetup(ShortPutCandidate c) {
        return ShortPut.builder()
                .shortPut(c.shortLeg())
                .netCredit(c.netCredit())
                .maxLoss(c.maxLoss())
                .currentPrice(c.currentPrice())
                .breakEvenPrice(c.breakEvenPrice())
                .breakEvenPercentage(c.breakEvenPercentage())
                .returnOnRisk(c.returnOnRisk())
                .build();
    }

    /** A single put leg with the underlying price, deriving trade economics per contract (x100). */
    private record ShortPutCandidate(OptionData shortLeg, double currentPrice) {

        /** Credit received per contract (bid x 100). */
        double netCredit() {
            return shortLeg.getBid() * 100;
        }

        /** Max loss if the stock goes to zero: (strike - bid) x 100, floored at 0. */
        double maxLoss() {
            double loss = (shortLeg.getStrikePrice() - shortLeg.getBid()) * 100;
            return Math.max(loss, 0);
        }

        /** Net credit as a percentage of max loss; 0 when max loss is 0. */
        double returnOnRisk() {
            return maxLoss() > 0 ? (netCredit() / maxLoss()) * 100 : 0;
        }

        /** Strike minus premium received. */
        double breakEvenPrice() {
            return shortLeg.getStrikePrice() - shortLeg.getBid();
        }

        /** Percentage drop from the current price to break-even; 0 when price is non-positive. */
        double breakEvenPercentage() {
            return currentPrice > 0
                    ? ((currentPrice - breakEvenPrice()) / currentPrice) * 100
                    : 0;
        }
    }
}
