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

    @Autowired
    public StrategiesBeanConfig(QuotesCache quotesCache,
                                TechnicalIndicatorCache technicalIndicatorCache,
                                FilterLogStore filterLogStore) {
        this.quotesCache = quotesCache != null ? quotesCache : new QuotesCache();
        this.technicalIndicatorCache = technicalIndicatorCache != null ? technicalIndicatorCache : new TechnicalIndicatorCache();
        this.filterLogStore = filterLogStore != null ? filterLogStore : new FilterLogStore();
    }

    public StrategiesBeanConfig() {
        this(new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    private <S extends AbstractTradingStrategy> S wireCaches(S strategy) {
        strategy.setQuotesCache(quotesCache);
        strategy.setTechnicalIndicatorCache(technicalIndicatorCache);
        strategy.setFilterLogStore(filterLogStore);
        return strategy;
    }

    @Bean
    public PutCreditSpreadStrategy putCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                           ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                           Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new PutCreditSpreadStrategy(StrategyType.PUT_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public CallCreditSpreadStrategy callCreditSpreadStrategy(FinnHubAPIs finnHubAPIs,
                                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                             Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new CallCreditSpreadStrategy(StrategyType.CALL_CREDIT_SPREAD, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public IronCondorStrategy ironCondorStrategy(FinnHubAPIs finnHubAPIs,
                                                 ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                 Optional<IVDataRepository> ivDataRepository,
                                                 PutCreditSpreadStrategy putCreditSpreadStrategy,
                                                 CallCreditSpreadStrategy callCreditSpreadStrategy) {
        return wireCaches(new IronCondorStrategy(StrategyType.IRON_CONDOR, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository,
                putCreditSpreadStrategy, callCreditSpreadStrategy));
    }

    @Bean
    public LongCallLeapStrategy longCallLeapStrategy(FinnHubAPIs finnHubAPIs,
                                                     ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                     Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new LongCallLeapStrategy(StrategyType.LONG_CALL_LEAP, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public BrokenWingButterflyStrategy brokenWingButterflyStrategy(FinnHubAPIs finnHubAPIs,
                                                                   ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                                   Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new BrokenWingButterflyStrategy(StrategyType.BULLISH_BROKEN_WING_BUTTERFLY, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public ZebraStrategy zebraStrategy(FinnHubAPIs finnHubAPIs,
                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                       Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ZebraStrategy(StrategyType.BULLISH_ZEBRA, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public ShortPutStrategy shortPutStrategy(FinnHubAPIs finnHubAPIs,
                                             ThinkOrSwimAPIs thinkOrSwimAPIs,
                                             Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ShortPutStrategy(StrategyType.SHORT_PUT, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }

    @Bean
    public ShortStrangleStrategy shortStrangleStrategy(FinnHubAPIs finnHubAPIs,
                                                       ThinkOrSwimAPIs thinkOrSwimAPIs,
                                                       Optional<IVDataRepository> ivDataRepository) {
        return wireCaches(new ShortStrangleStrategy(StrategyType.SHORT_STRANGLE, finnHubAPIs, thinkOrSwimAPIs, ivDataRepository));
    }
}
