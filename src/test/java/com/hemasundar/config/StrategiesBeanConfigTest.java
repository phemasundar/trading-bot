package com.hemasundar.config;

import com.hemasundar.apis.FinnHubAPIs;
import com.hemasundar.apis.ThinkOrSwimAPIs;
import com.hemasundar.cache.QuotesCache;
import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.options.strategies.*;
import com.hemasundar.services.FilterLogStore;
import com.hemasundar.services.supabase.IVDataRepository;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Optional;

import static org.testng.Assert.*;

public class StrategiesBeanConfigTest {

    @Mock
    private FinnHubAPIs finnHubAPIs;
    @Mock
    private ThinkOrSwimAPIs ThinkOrSwimAPIs;
    @Mock
    private IVDataRepository ivDataRepository;

    private StrategiesBeanConfig beanConfig;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        beanConfig = new StrategiesBeanConfig(new QuotesCache(), new TechnicalIndicatorCache(), new FilterLogStore());
    }

    @Test
    public void testBeanInstantiation() {
        Optional<IVDataRepository> optDb = Optional.of(ivDataRepository);

        PutCreditSpreadStrategy pcs = beanConfig.putCreditSpreadStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(pcs);
        assertEquals(pcs.getStrategyType(), StrategyType.PUT_CREDIT_SPREAD);

        CallCreditSpreadStrategy ccs = beanConfig.callCreditSpreadStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(ccs);
        assertEquals(ccs.getStrategyType(), StrategyType.CALL_CREDIT_SPREAD);

        IronCondorStrategy ic = beanConfig.ironCondorStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb, pcs, ccs);
        assertNotNull(ic);
        assertEquals(ic.getStrategyType(), StrategyType.IRON_CONDOR);

        LongCallLeapStrategy leap = beanConfig.longCallLeapStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(leap);
        assertEquals(leap.getStrategyType(), StrategyType.LONG_CALL_LEAP);

        BrokenWingButterflyStrategy bwb = beanConfig.brokenWingButterflyStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(bwb);
        assertEquals(bwb.getStrategyType(), StrategyType.BULLISH_BROKEN_WING_BUTTERFLY);

        ZebraStrategy zebra = beanConfig.zebraStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(zebra);
        assertEquals(zebra.getStrategyType(), StrategyType.BULLISH_ZEBRA);

        ShortPutStrategy sp = beanConfig.shortPutStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(sp);
        assertEquals(sp.getStrategyType(), StrategyType.SHORT_PUT);

        ShortStrangleStrategy ss = beanConfig.shortStrangleStrategy(
                finnHubAPIs, ThinkOrSwimAPIs, optDb);
        assertNotNull(ss);
        assertEquals(ss.getStrategyType(), StrategyType.SHORT_STRANGLE);
    }
}
