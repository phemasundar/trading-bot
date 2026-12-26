package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionChainResponse.OptionData;
import com.hemasundar.options.models.OptionType;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Shared template for two-leg option spread strategies ({@link PutCreditSpreadStrategy},
 * {@link CallCreditSpreadStrategy}, and {@link ZebraStrategy}), centralizing strike sorting,
 * candidate generation logging, leg expression filtering, and trade math filtering.
 *
 * @param <C> strategy-specific two-leg candidate record type
 */
public abstract class AbstractTwoLegSpreadStrategy<C> extends AbstractTradingStrategy {

    protected AbstractTwoLegSpreadStrategy(StrategyType strategyType,
                                           FinnHubAPIs finnHubAPIs,
                                           ThinkOrSwimAPIs thinkOrSwimAPIs,
                                           Optional<IVDataRepository> ivDataRepository) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
    }

    @Override
    protected final List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                                     OptionsStrategyFilter filter) {
        Map<String, List<OptionData>> optionMap = chain.getOptionDataForASpecificExpiryDate(
                optionType(), expiryDate);
        if (MapUtils.isEmpty(optionMap)) {
            return new ArrayList<>();
        }

        List<Double> sortedStrikes = optionMap.keySet().stream()
                .map(Double::parseDouble)
                .sorted()
                .toList();

        String strategyName = getStrategyName(filter);
        String symbol = chain.getSymbol();

        List<C> candidates = generateCandidates(optionMap, sortedStrikes, chain.getUnderlyingPrice()).toList();
        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                candidates.size(), candidates.size());

        FilterPipeline<C> candidatePipeline = FilterPipeline.forContext(filterLogStore, strategyName, symbol, expiryDate);
        applyLegFilterExpressions(candidatePipeline, resolveShortLegFilter(filter), shortLegDefaultName(), shortLegExtractor());
        applyLegFilterExpressions(candidatePipeline, resolveLongLegFilter(filter), longLegDefaultName(), longLegExtractor());
        customizeCandidatePipeline(candidatePipeline, filter);

        List<C> survived = candidatePipeline.run(candidates);
        List<TradeSetup> mapped = survived.stream().map(this::buildTradeSetup).toList();

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline.forContext(filterLogStore, strategyName, symbol, expiryDate);
        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }

    protected abstract OptionType optionType();

    protected abstract Stream<C> generateCandidates(Map<String, List<OptionData>> optionMap,
                                                    List<Double> sortedStrikes,
                                                    double currentPrice);

    protected abstract LegFilter resolveShortLegFilter(OptionsStrategyFilter filter);

    protected abstract LegFilter resolveLongLegFilter(OptionsStrategyFilter filter);

    protected abstract String shortLegDefaultName();

    protected abstract String longLegDefaultName();

    protected abstract Function<C, OptionData> shortLegExtractor();

    protected abstract Function<C, OptionData> longLegExtractor();

    /**
     * Hook allowing subclasses to append strategy-specific candidate steps (e.g., positive net credit).
     */
    protected void customizeCandidatePipeline(FilterPipeline<C> candidatePipeline, OptionsStrategyFilter filter) {
        // Default no-op
    }

    protected abstract TradeSetup buildTradeSetup(C candidate);

    protected OptionData getOption(Map<String, List<OptionData>> map, Double strike) {
        List<OptionData> options = map.get(String.valueOf(strike));
        return CollectionUtils.isEmpty(options) ? null : options.get(0);
    }
}
