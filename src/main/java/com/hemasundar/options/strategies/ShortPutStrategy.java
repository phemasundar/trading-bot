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

    private record ShortPutCandidate(OptionData shortLeg, double currentPrice) {

        double netCredit() {
            return shortLeg.getBid() * 100;
        }

        double maxLoss() {
            double loss = (shortLeg.getStrikePrice() - shortLeg.getBid()) * 100;
            return Math.max(loss, 0);
        }

        double returnOnRisk() {
            return maxLoss() > 0 ? (netCredit() / maxLoss()) * 100 : 0;
        }

        double breakEvenPrice() {
            return shortLeg.getStrikePrice() - shortLeg.getBid();
        }

        double breakEvenPercentage() {
            return currentPrice > 0
                    ? ((currentPrice - breakEvenPrice()) / currentPrice) * 100
                    : 0;
        }
    }
}
