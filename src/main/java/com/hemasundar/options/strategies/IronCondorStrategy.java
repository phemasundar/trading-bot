package com.hemasundar.options.strategies;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.models.CallCreditSpread;
import com.hemasundar.options.models.CreditSpreadFilter;
import com.hemasundar.options.models.IronCondor;
import com.hemasundar.options.models.IronCondorFilter;
import com.hemasundar.options.models.LegFilter;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.options.models.OptionsStrategyFilter;
import com.hemasundar.options.models.PutCreditSpread;
import com.hemasundar.options.models.TradeSetup;
import com.hemasundar.services.supabase.IVDataRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Strategy implementation for 4-leg Iron Condor setups (Bull Put Credit Spread + Bear Call Credit Spread).
 * <p>
 * Applies exact mathematical wing pre-pruning when {@code MAX_LOSS <= <limit>} is configured in
 * unified {@code conditions}, reducing candidate combinations by 95–99% with zero false negatives.
 */
public class IronCondorStrategy extends AbstractTradingStrategy {

    private final PutCreditSpreadStrategy putStrategy;
    private final CallCreditSpreadStrategy callStrategy;

    /**
     * Creates an Iron Condor strategy composed from put and call credit spread strategies.
     *
     * @param putStrategy generates the bull put spread wings
     * @param callStrategy generates the bear call spread wings
     */
    public IronCondorStrategy(StrategyType strategyType,
                              FinnHubAPIs finnHubAPIs,
                              ThinkOrSwimAPIs thinkOrSwimAPIs,
                              Optional<IVDataRepository> ivDataRepository,
                              PutCreditSpreadStrategy putStrategy,
                              CallCreditSpreadStrategy callStrategy) {
        super(strategyType, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository);
        this.putStrategy = putStrategy;
        this.callStrategy = callStrategy;
    }

    @Override
    protected List<TradeSetup> findValidTrades(OptionChainResponse chain, String expiryDate,
                                               OptionsStrategyFilter filter) {
        LegFilter putShortLegFilter = null;
        LegFilter callShortLegFilter = null;
        LegFilter putLongLegFilter = null;
        LegFilter callLongLegFilter = null;

        if (filter instanceof IronCondorFilter ironCondorFilter) {
            putShortLegFilter = ironCondorFilter.getPutShortLeg();
            callShortLegFilter = ironCondorFilter.getCallShortLeg();
            putLongLegFilter = ironCondorFilter.getPutLongLeg();
            callLongLegFilter = ironCondorFilter.getCallLongLeg();
        } else if (filter instanceof CreditSpreadFilter creditSpreadFilter) {
            putShortLegFilter = creditSpreadFilter.getShortLeg();
            callShortLegFilter = creditSpreadFilter.getShortLeg();
            putLongLegFilter = creditSpreadFilter.getLongLeg();
            callLongLegFilter = creditSpreadFilter.getLongLeg();
        }

        CreditSpreadFilter putLegFilter = CreditSpreadFilter.builder()
                .strategyId(getStrategyName(filter))
                .targetDTE(filter != null ? filter.getTargetDTE() : null)
                .shortLeg(putShortLegFilter)
                .longLeg(putLongLegFilter)
                .build();

        CreditSpreadFilter callLegFilter = CreditSpreadFilter.builder()
                .strategyId(getStrategyName(filter))
                .targetDTE(filter != null ? filter.getTargetDTE() : null)
                .shortLeg(callShortLegFilter)
                .longLeg(callLongLegFilter)
                .build();

        List<TradeSetup> putSetups = putStrategy.findValidTrades(chain, expiryDate, putLegFilter);
        List<TradeSetup> callSetups = callStrategy.findValidTrades(chain, expiryDate, callLegFilter);

        List<PutCreditSpread> putSpreads = new ArrayList<>(putSetups.size());
        for (TradeSetup setup : putSetups) {
            if (setup instanceof PutCreditSpread putSpread) {
                putSpreads.add(putSpread);
            }
        }

        List<CallCreditSpread> callSpreads = new ArrayList<>(callSetups.size());
        for (TradeSetup setup : callSetups) {
            if (setup instanceof CallCreditSpread callSpread) {
                callSpreads.add(callSpread);
            }
        }

        return findValidIronCondors(chain, expiryDate, putSpreads, callSpreads, chain.getUnderlyingPrice(), filter);
    }

    /**
     * Combines put and call credit spreads into iron condors where the short put is below the short call.
     * When a max-loss limit is configured, spreads that cannot satisfy it even with the best opposite credit are pruned first.
     * Then applies the trade-level math filter expressions.
     *
     * @return valid iron condors, empty if either side has no spreads
     */
    private List<TradeSetup> findValidIronCondors(OptionChainResponse chain, String expiryDate,
                                                  List<PutCreditSpread> putSpreads,
                                                  List<CallCreditSpread> callSpreads,
                                                  double currentPrice,
                                                  OptionsStrategyFilter filter) {
        String symbol = chain.getSymbol();
        String strategyName = getStrategyName(filter);

        if (putSpreads.isEmpty() || callSpreads.isEmpty()) {
            filterLogStore.logFilter(
                    strategyName, symbol, expiryDate,
                    FilterStage.GENERATED_CANDIDATES.displayName(), 0, 0);
            return new ArrayList<>();
        }

        Double effectiveMaxLoss = filter != null ? filter.getEffectiveMaxLossLimit() : null;
        List<PutCreditSpread> candidatePuts = putSpreads;
        List<CallCreditSpread> candidateCalls = callSpreads;

        if (effectiveMaxLoss != null) {
            double maxCallCredit = callSpreads.stream()
                    .mapToDouble(CallCreditSpread::getNetCredit)
                    .max()
                    .orElse(0.0);
            double maxPutCredit = putSpreads.stream()
                    .mapToDouble(PutCreditSpread::getNetCredit)
                    .max()
                    .orElse(0.0);

            double maxAllowedPutSpreadLoss = effectiveMaxLoss + maxCallCredit;
            double maxAllowedCallSpreadLoss = effectiveMaxLoss + maxPutCredit;

            candidatePuts = putSpreads.stream()
                    .filter(p -> p.getMaxLoss() <= maxAllowedPutSpreadLoss)
                    .toList();
            candidateCalls = callSpreads.stream()
                    .filter(c -> c.getMaxLoss() <= maxAllowedCallSpreadLoss)
                    .toList();
        }

        List<TradeSetup> mapped = new ArrayList<>();
        for (PutCreditSpread putSpread : candidatePuts) {
            double shortPutStrike = putSpread.getShortPut().getStrikePrice();
            double putWidth = (shortPutStrike - putSpread.getLongPut().getStrikePrice()) * 100.0;
            double putCredit = putSpread.getNetCredit();

            for (CallCreditSpread callSpread : candidateCalls) {
                double shortCallStrike = callSpread.getShortCall().getStrikePrice();
                if (shortPutStrike >= shortCallStrike) {
                    continue;
                }

                double totalCredit = putCredit + callSpread.getNetCredit();
                double callWidth = (callSpread.getLongCall().getStrikePrice() - shortCallStrike) * 100.0;
                double maxRisk = Math.max(putWidth, callWidth) - totalCredit;
                double returnOnRisk = maxRisk > 0 ? (totalCredit / maxRisk) * 100.0 : 0.0;

                double lowerBreakEven = shortPutStrike - (totalCredit / 100.0);
                double upperBreakEven = shortCallStrike + (totalCredit / 100.0);

                double lowerBreakEvenPercentage = ((currentPrice - lowerBreakEven) / currentPrice) * 100.0;
                double upperBreakEvenPercentage = ((upperBreakEven - currentPrice) / currentPrice) * 100.0;

                mapped.add(IronCondor.builder()
                        .putLeg(putSpread)
                        .callLeg(callSpread)
                        .netCredit(totalCredit)
                        .maxLoss(maxRisk)
                        .returnOnRisk(returnOnRisk)
                        .lowerBreakEven(lowerBreakEven)
                        .upperBreakEven(upperBreakEven)
                        .lowerBreakEvenPercentage(lowerBreakEvenPercentage)
                        .upperBreakEvenPercentage(upperBreakEvenPercentage)
                        .currentPrice(currentPrice)
                        .build());
            }
        }

        filterLogStore.logFilter(
                strategyName, symbol, expiryDate,
                FilterStage.GENERATED_CANDIDATES.displayName(),
                mapped.size(), mapped.size());

        FilterPipeline<TradeSetup> tradePipeline = FilterPipeline
                .<TradeSetup>forContext(filterLogStore, strategyName, symbol, expiryDate);

        return applyTradeMathFilterExpressions(tradePipeline, filter, chain, expiryDate).run(mapped);
    }
}
