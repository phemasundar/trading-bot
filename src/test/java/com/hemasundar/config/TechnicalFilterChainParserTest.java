package com.hemasundar.config;

import com.hemasundar.technical.BollingerCondition;
import com.hemasundar.technical.FundamentalFilterConditions;
import com.hemasundar.technical.RSICondition;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechnicalFilterChain;
import com.hemasundar.utils.SecuritiesResolver;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class TechnicalFilterChainParserTest {

    private TechnicalFilterChainParser parser;

    @BeforeMethod
    public void setUp() {
        SecuritiesFilterConfig cfg = new SecuritiesFilterConfig();
        SecuritiesFilterConfig.FilterSettings settings = new SecuritiesFilterConfig.FilterSettings();

        SecuritiesFilterConfig.RsiConfig rsi = new SecuritiesFilterConfig.RsiConfig();
        rsi.setPeriods(List.of(14));
        settings.setRsi(rsi);

        SecuritiesFilterConfig.BollingerConfig bb = new SecuritiesFilterConfig.BollingerConfig();
        bb.setPeriods(List.of(20));
        settings.setBollinger(bb);

        SecuritiesFilterConfig.MovingAveragesConfig ma = new SecuritiesFilterConfig.MovingAveragesConfig();
        ma.setPeriods(List.of(20, 50, 200));
        settings.setMovingAverages(ma);

        SecuritiesFilterConfig.EmaConfig ema = new SecuritiesFilterConfig.EmaConfig();
        ema.setPeriods(List.of(9, 21));
        settings.setExponentialMovingAverages(ema);

        SecuritiesFilterConfig.VolumeConfig vol = new SecuritiesFilterConfig.VolumeConfig();
        vol.setSmaPeriods(List.of(20));
        settings.setVolume(vol);

        SecuritiesFilterConfig.VolatilityConfig vty = new SecuritiesFilterConfig.VolatilityConfig();
        vty.setAtrPeriods(List.of(14));
        vty.setHvPeriods(List.of(20));
        settings.setVolatility(vty);

        SecuritiesFilterConfig.HighsConfig highs = new SecuritiesFilterConfig.HighsConfig();
        highs.setPeriods(List.of(5, 20, 252));
        settings.setHighs(highs);

        cfg.setFilters(settings);
        SecuritiesResolver mockResolver = mock(SecuritiesResolver.class);
        try {
            when(mockResolver.loadSecuritiesFiltersConfig()).thenReturn(cfg);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        parser = new TechnicalFilterChainParser(new IndicatorPeriodValidator(mockResolver));
    }

    @Test
    public void testBuildFilterChainFromMap_AllIndicatorBlocks() {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("RSI", Map.of("config", "myIndicators", "condition", Map.of("type", "CUSTOM_RANGE", "min", 25.0, "max", 65.0)));
        filters.put("BOLLINGER_BAND", Map.of("config", "myIndicators", "condition", "LOWER_BAND"));
        filters.put("DOLLAR_VOLUME", Map.of("conditions", List.of("DOLLAR_VOLUME > VOLUME_SMA20")));
        filters.put("SIMPLE_MOVING_AVERAGE", Map.of("conditions", List.of("PRICE > SMA20", "SMA50 > SMA200")));
        filters.put("EXP_MOVING_AVERAGE", Map.of("conditions", List.of("EMA9 > EMA21")));
        filters.put("PRICE_DROP", Map.of("config", Map.of("lookbackDays", 5), "conditions", List.of("DROP_PCT >= 5")));
        filters.put("AVERAGE_TRUE_RANGE", Map.of("config", Map.of("period", 14), "conditions", List.of("NATR >= 1.5")));
        filters.put("HISTORICAL_VOLATILITY", Map.of("config", Map.of("period", 20), "conditions", List.of("HV_RANK >= 30", "HISTORICAL_VOLATILITY >= 25")));

        Map<String, Object> indicatorConfigs = Map.of(
                "myIndicators", Map.of(
                        "RSI", Map.of("period", 14, "oversoldThreshold", 30.0, "overboughtThreshold", 70.0),
                        "BOLLINGER_BAND", Map.of("bollingerPeriod", 20, "bollingerStdDev", 2.0)));

        TechnicalFilterChain chain = parser.buildFilterChainFromMap(filters, indicatorConfigs);
        assertNotNull(chain);
        assertEquals(chain.getConditions().getRsiCondition(), RSICondition.CUSTOM_RANGE);
        assertEquals(chain.getConditions().getMinRsi(), 25.0);
        assertEquals(chain.getConditions().getMaxRsi(), 65.0);
        assertEquals(chain.getConditions().getBollingerCondition(), BollingerCondition.LOWER_BAND);
        assertEquals(chain.getConditions().getLookbackDays(), Integer.valueOf(5));
        assertEquals(chain.getConditions().getHvPeriod(), Integer.valueOf(20));
        assertTrue(chain.getIndicators().getMaFilters().containsKey(200));
        assertTrue(chain.getIndicators().getEmaFilters().containsKey(21));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unsupported technical filter: 'VOLUME'.*")
    public void testRejectsUnsupportedTechnicalFilterKey() {
        parser.parseTechnicalFilters(Map.of("VOLUME", Map.of("conditions", List.of("DOLLAR_VOLUME >= 50000000"))));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unsupported technical filter variable: 'VOLUME'.*")
    public void testRejectsUnsupportedTechnicalVariable() {
        parser.parseTechnicalFilters(Map.of("DOLLAR_VOLUME", Map.of("conditions", List.of("VOLUME >= 1000000"))));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*expected an object configuration block.*")
    public void testRejectsNonMapTechnicalFilterBlock() {
        parser.parseTechnicalFilters(Map.of("SIMPLE_MOVING_AVERAGE", List.of("PRICE > SMA200")));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unsupported fundamental filter.*")
    public void testRejectsUnsupportedFundamentalFilter() {
        parser.parseFundamentalFilters(Map.of("UNKNOWN_FUNDAMENTAL", Map.of("conditions", List.of("MARKET_CAP_B >= 1"))));
    }

    @Test
    public void testRsiAndBollingerVariants() {
        Map<String, Object> filters = new LinkedHashMap<>();
        filters.put("RSI", Map.of("condition", "BULLISH_CROSSOVER"));
        filters.put("BOLLINGER_BAND", Map.of("condition", "UPPER_BAND"));
        TechnicalFilterChain chain1 = parser.parseTechnicalFilters(filters);
        assertEquals(chain1.getConditions().getRsiCondition(), RSICondition.BULLISH_CROSSOVER);
        assertEquals(chain1.getConditions().getBollingerCondition(), BollingerCondition.UPPER_BAND);

        TechnicalFilterChain chain2 = parser.parseTechnicalFilters(Map.of(
                "RSI", Map.of("condition", "BEARISH_CROSSOVER")));
        assertEquals(chain2.getConditions().getRsiCondition(), RSICondition.BEARISH_CROSSOVER);

        TechnicalFilterChain chain3 = parser.parseTechnicalFilters(Map.of(
                "RSI", Map.of("condition", "OVERSOLD")));
        assertEquals(chain3.getConditions().getRsiCondition(), RSICondition.OVERSOLD);
    }

    @Test
    public void testParseFundamentalFilters() {
        FundamentalFilterConditions result = parser.parseFundamentalFilters(Map.of(
                "MARKET_CAP", Map.of("conditions", List.of("MARKET_CAP_B >= 10"))));
        assertEquals(result.getFilterExpressions().size(), 1);
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testRejectsUnwhitelistedSmaPeriod() {
        parser.parseTechnicalFilters(Map.of("SIMPLE_MOVING_AVERAGE", Map.of("conditions", List.of("PRICE > SMA999"))));
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testRejectsUnwhitelistedRsiPeriod() {
        parser.parseTechnicalFilters(Map.of("RSI", Map.of("config", Map.of("period", 9))));
    }

    @Test(expectedExceptions = IllegalArgumentException.class)
    public void testRejectsMissingNamedConfigBlock() {
        parser.buildFilterChainFromMap(
                Map.of("RSI", Map.of("config", "missingBlock")),
                Map.of("missingBlock", Map.of("OTHER", 1)));
    }

    @Test(expectedExceptions = IllegalArgumentException.class, expectedExceptionsMessageRegExp = ".*Unknown technicalIndicatorConfigs reference.*")
    public void testRejectsUnknownNamedConfigReference() {
        parser.buildFilterChainFromMap(Map.of("RSI", Map.of("config", "nonexistent")), Map.of());
    }

    @Test
    public void testNullAndEmptyHandling() {
        TechnicalFilterChain empty = parser.parseTechnicalFilters(null);
        assertTrue(empty.getConditions().getFilterExpressions().isEmpty());
        assertNull(parser.parseTechnicalFilters(Map.of()).getConditions().getRsiCondition());
    }
}
