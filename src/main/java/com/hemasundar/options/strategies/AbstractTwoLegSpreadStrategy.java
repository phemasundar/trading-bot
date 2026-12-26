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

    /**
     * Creates a two-leg spread strategy.
     *
     * @param strategyType      strategy type implemented by the subclass
     * @param finnHubAPIs       FinnHub client (earnings data)
     * @param thinkOrSwimAPIs   Schwab/ThinkOrSwim client (market data)
     * @param ivDataRepository  optional implied-volatility history repository
     */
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

    /** Returns the {@link OptionType} (call or put) scanned by this spread strategy. */
    protected abstract OptionType optionType();

    /**
     * Generates all short/long leg candidate pairs for the expiry.
     *
     * @param optionMap     options keyed by strike string for the target option type and expiry
     * @param sortedStrikes available strikes in ascending order
     * @param currentPrice  current underlying price
     * @return stream of strategy-specific candidates (before leg and trade filters)
     */
    protected abstract Stream<C> generateCandidates(Map<String, List<OptionData>> optionMap,
                                                    List<Double> sortedStrikes,
                                                    double currentPrice);

    /** Returns the {@link LegFilter} applied to the short leg of this spread. */
    protected abstract LegFilter resolveShortLegFilter(OptionsStrategyFilter filter);

    /** Returns the {@link LegFilter} applied to the long leg of this spread. */
    protected abstract LegFilter resolveLongLegFilter(OptionsStrategyFilter filter);

    /** Returns the default display name for the short leg when not configured. */
    protected abstract String shortLegDefaultName();

    /** Returns the default display name for the long leg when not configured. */
    protected abstract String longLegDefaultName();

    /** Returns the extractor retrieving the short leg's {@link OptionData} from a candidate. */
    protected abstract Function<C, OptionData> shortLegExtractor();

    /** Returns the extractor retrieving the long leg's {@link OptionData} from a candidate. */
    protected abstract Function<C, OptionData> longLegExtractor();

    /**
     * Hook allowing subclasses to append strategy-specific candidate steps (e.g., positive net credit).
     */
    protected void customizeCandidatePipeline(FilterPipeline<C> candidatePipeline, OptionsStrategyFilter filter) {
        // Default no-op
    }

    /** Converts a surviving spread candidate into its final {@link TradeSetup} representation. */
    protected abstract TradeSetup buildTradeSetup(C candidate);

    /**
     * Looks up the first option contract at the given strike.
     *
     * @return the option, or null if no contract exists at that strike
     */
    protected OptionData getOption(Map<String, List<OptionData>> map, Double strike) {
        List<OptionData> options = map.get(String.valueOf(strike));
        return CollectionUtils.isEmpty(options) ? null : options.get(0);
    }
}
