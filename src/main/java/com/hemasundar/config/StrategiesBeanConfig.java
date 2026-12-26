package com.hemasundar.config;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.strategies.AbstractTradingStrategy;
import com.hemasundar.options.strategies.BrokenWingButterflyStrategy;
import com.hemasundar.options.strategies.CallCreditSpreadStrategy;
import com.hemasundar.options.strategies.IronCondorStrategy;
import com.hemasundar.options.strategies.LongCallLeapStrategy;
import com.hemasundar.options.strategies.PutCreditSpreadStrategy;
import com.hemasundar.options.strategies.ShortPutStrategy;
import com.hemasundar.options.strategies.ShortStrangleStrategy;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.options.strategies.ZebraStrategy;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.IVDataRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Optional;

/**
 * Spring configuration declaring bean instances for all supported options trading strategies
 * and wiring shared Spring-managed cache and filter-log beans.
 */
@Configuration
public class StrategiesBeanConfig {

    private final QuotesCache quotesCache;
    private final TechnicalIndicatorCache technicalIndicatorCache;
    private final FilterLogStore filterLogStore;

    /**
     * Spring-injected constructor; falls back to fresh instances for any null collaborator.
     *
     * @param quotesCache             shared quotes cache
     * @param technicalIndicatorCache shared technical indicator cache
     * @param filterLogStore          shared filter log store
     */
    @Autowired
    public StrategiesBeanConfig(QuotesCache quotesCache,
                                TechnicalIndicatorCache technicalIndicatorCache,
                                FilterLogStore filterLogStore) {
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
        this.filterLogStore = filterLogStore != null ? filterLogStore : new FilterLogStore();
    }

    /** No-arg constructor creating standalone cache and log-store instances (non-Spring usage). */
    public StrategiesBeanConfig() {
        this(new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    /**
     * Injects the shared quotes cache, indicator cache and filter log store into a strategy.
     *
     * @param strategy strategy to wire
     * @return the same strategy instance, for chaining
     */
    private <S extends AbstractTradingStrategy> S wireCaches(S strategy) {
        strategy.setQuotesCache(quotesCache);
        strategy.setTechnicalIndicatorCache(technicalIndicatorCache);
        strategy.setFilterLogStore(filterLogStore);
        return strategy;
    }

    /** Declares the {@link PutCreditSpreadStrategy} bean with shared caches wired. */
    @Bean
    public PutCreditSpreadStrategy putCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                           ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                           Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new PutCreditSpreadStrategy(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the {@link CallCreditSpreadStrategy} bean with shared caches wired. */
    @Bean
    public CallCreditSpreadStrategy callCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                             Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new CallCreditSpreadStrategy(StrategyType.CALL_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the {@link IronCondorStrategy} bean, composed of the put and call credit spread strategies. */
    @Bean
    public IronCondorStrategy ironCondorStrategy(FinnHubAPIs finnHubAPIs,
                                                 ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                 Optional<IVDataRepository> ivDataRepository,
                                                 PutCreditSpreadStrategy putCreditSpreadStrategy,
                                                 CallCreditSpreadStrategy callCreditSpreadStrategy) {
        return wireCaches(new IronCondorStrategy(StrategyType.IRON_CONDOR, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository,
                putCreditSpreadStrategy, callCreditSpreadStrategy));
    }

    /** Declares the {@link LongCallLeapStrategy} bean with shared caches wired. */
    @Bean
    public LongCallLeapStrategy longCallLeapStrategy(FinnHubAPIs finnHubAPIs,
                                                     ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                     Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new LongCallLeapStrategy(StrategyType.LONG_CALL_LEAP, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the bullish {@link BrokenWingButterflyStrategy} bean with shared caches wired. */
    @Bean
    public BrokenWingButterflyStrategy brokenWingButterflyStrategy(FinnHubAPIs finnHubAPIs,
                                                                   ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                                   Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new BrokenWingButterflyStrategy(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the bullish {@link ZebraStrategy} bean with shared caches wired. */
    @Bean
    public ZebraStrategy zebraStrategy(FinnHubAPIs finnHubAPIs,
                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                       Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ZebraStrategy(StrategyType.BULLISH_ZEBRA, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the {@link ShortPutStrategy} bean with shared caches wired. */
    @Bean
    public ShortPutStrategy shortPutStrategy(FinnHubAPIs finnHubAPIs,
                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                             Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ShortPutStrategy(StrategyType.SHORT_PUT, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    /** Declares the {@link ShortStrangleStrategy} bean with shared caches wired. */
    @Bean
    public ShortStrangleStrategy shortStrangleStrategy(FinnHubAPIs finnHubAPIs,
                                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                       Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ShortStrangleStrategy(StrategyType.SHORT_STRANGLE, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }
}
