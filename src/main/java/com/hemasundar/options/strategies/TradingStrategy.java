package com.hemasundar.options.strategies;

import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.TradeSetup;

import java.util.List;

/**
 * Strategy contract for scanning an option chain against configured filters to
 * discover qualifying {@link TradeSetup} candidates.
 */
public interface TradingStrategy {
    /**
     * Evaluates an option chain and returns trade setups satisfying all filter constraints.
     *
     * @param chain  parsed option chain response for a single underlying symbol
     * @param filter strategy-specific filter constraints and compiled expressions
     * @return list of qualifying {@link TradeSetup} candidates
     */
    List<TradeSetup> findTrades(OptionChainResponse chain, OptionsStrategyFilter filter);
}

