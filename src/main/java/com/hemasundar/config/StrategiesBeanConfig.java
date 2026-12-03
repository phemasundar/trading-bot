package com.hemasundar.config;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.options.strategies.*;
import com.hemasundar.services.SupabaseService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Optional;

/**
 * Spring configuration declaring bean instances for all supported options trading strategies.
 */
@Configuration
public class StrategiesBeanConfig {

    // ==================== PUT CREDIT SPREAD ====================

    /**
     * Creates the Put Credit Spread strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link PutCreditSpreadStrategy} bean
     */
    @Bean
    public PutCreditSpreadStrategy putCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                          ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                          Optional<SupabaseService> supabaseService) {
        return new PutCreditSpreadStrategy(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    // ==================== CALL CREDIT SPREAD ====================

    /**
     * Creates the Call Credit Spread strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link CallCreditSpreadStrategy} bean
     */
    @Bean
    public CallCreditSpreadStrategy callCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                             Optional<SupabaseService> supabaseService) {
        return new CallCreditSpreadStrategy(StrategyType.CALL_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    // ==================== IRON CONDOR ====================

    /**
     * Creates the Iron Condor strategy bean composed from put and call credit spread strategies.
     *
     * @param finnHubAPIs             earnings calendar API client
     * @param thinkOrSwimAPIs         Schwab market data client
     * @param supabaseService         optional Supabase facade for IV lookups
     * @param putCreditSpreadStrategy put wing strategy bean
     * @param callCreditSpreadStrategy call wing strategy bean
     * @return configured {@link IronCondorStrategy} bean
     */
    @Bean
    public IronCondorStrategy ironCondorStrategy(FinnHubAPIs finnHubAPIs,
                                                ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                Optional<SupabaseService> supabaseService,
                                                PutCreditSpreadStrategy putCreditSpreadStrategy,
                                                CallCreditSpreadStrategy callCreditSpreadStrategy) {
        return new IronCondorStrategy(StrategyType.IRON_CONDOR, finnHubAPIs, thinkOrSwimAPIs, supabaseService, putCreditSpreadStrategy, callCreditSpreadStrategy);
    }

    // ==================== OTHER STRATEGIES ====================

    /**
     * Creates the Long Call LEAP strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link LongCallLeapStrategy} bean
     */
    @Bean
    public LongCallLeapStrategy longCallLeapStrategy(FinnHubAPIs finnHubAPIs,
                                                    ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                    Optional<SupabaseService> supabaseService) {
        return new LongCallLeapStrategy(StrategyType.LONG_CALL_LEAP, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    /**
     * Creates the Bullish Broken Wing Butterfly strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link BrokenWingButterflyStrategy} bean
     */
    @Bean
    public BrokenWingButterflyStrategy brokenWingButterflyStrategy(FinnHubAPIs finnHubAPIs,
                                                                   ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                                   Optional<SupabaseService> supabaseService) {
        return new BrokenWingButterflyStrategy(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    /**
     * Creates the Bullish ZEBRA strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link ZebraStrategy} bean
     */
    @Bean
    public ZebraStrategy zebraStrategy(FinnHubAPIs finnHubAPIs,
                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                       Optional<SupabaseService> supabaseService) {
        return new ZebraStrategy(StrategyType.BULLISH_ZEBRA, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    // ==================== SHORT (NAKED) STRATEGIES ====================

    /**
     * Creates the Short Put strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link ShortPutStrategy} bean
     */
    @Bean
    public ShortPutStrategy shortPutStrategy(FinnHubAPIs finnHubAPIs,
                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                             Optional<SupabaseService> supabaseService) {
        return new ShortPutStrategy(StrategyType.SHORT_PUT, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }

    /**
     * Creates the Short Strangle strategy bean.
     *
     * @param finnHubAPIs     earnings calendar API client
     * @param thinkOrSwimAPIs Schwab market data client
     * @param supabaseService optional Supabase facade for IV lookups
     * @return configured {@link ShortStrangleStrategy} bean
     */
    @Bean
    public ShortStrangleStrategy shortStrangleStrategy(FinnHubAPIs finnHubAPIs,
                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                             Optional<SupabaseService> supabaseService) {
        return new ShortStrangleStrategy(StrategyType.SHORT_STRANGLE, finnHubAPIs, thinkOrSwimAPIs, supabaseService);
    }
}
