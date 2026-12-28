package com.hemasundar.services;

import com.hemasundar.config.IndicatorPeriodValidator;
import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.config.TechnicalFilterChainParser;
import com.hemasundar.dto.OptionGreekDto;
import com.hemasundar.dto.StrategyDescriptionDto;
import com.hemasundar.utils.SecuritiesResolver;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class LearningCenterServiceTest {

    private LearningCenterService service;

    @BeforeMethod
    public void setup() {
        SecuritiesResolver resolver = new SecuritiesResolver(null);
        StrategiesConfigLoader loader = new StrategiesConfigLoader(
                Collections.emptyList(), null, resolver, new TechnicalFilterChainParser(new IndicatorPeriodValidator(resolver)));
        service = new LearningCenterService(loader);
    }

    @Test
    public void testGetOptionStrategies_ReturnsStrategies() {
        List<StrategyDescriptionDto> strategies = service.getOptionStrategies();
        Assert.assertNotNull(strategies);
        Assert.assertFalse(strategies.isEmpty(), "Should discover option strategies from static/descriptions");

        // Verify Iron Condor exists and is parsed correctly
        Optional<StrategyDescriptionDto> ironCondorOpt = strategies.stream()
                .filter(s -> "iron_condor".equalsIgnoreCase(s.getId()))
                .findFirst();

        Assert.assertTrue(ironCondorOpt.isPresent(), "Iron Condor strategy should be present");
        StrategyDescriptionDto ic = ironCondorOpt.get();
        Assert.assertEquals(ic.getName(), "Iron Condor");
        Assert.assertEquals(ic.getFilename(), "iron_condor.md");
        Assert.assertEquals(ic.getBias(), "Neutral");
        Assert.assertNotNull(ic.getGreeks());
        Assert.assertEquals(ic.getGreeks().get("Delta"), "Neutral");
        Assert.assertEquals(ic.getGreeks().get("Theta"), "Positive");
        Assert.assertFalse(ic.getSummary().isEmpty());
    }

    @Test
    public void testGetOptionStrategies_ExcludesNonOptionScreeners() {
        List<StrategyDescriptionDto> strategies = service.getOptionStrategies();
        Assert.assertEquals(strategies.size(), 8, "Must return exactly 8 option strategies matching StrategyType");

        boolean hasAtrScreener = strategies.stream().anyMatch(s -> "atr_screener".equalsIgnoreCase(s.getId()));
        Assert.assertFalse(hasAtrScreener, "Option strategies list should exclude technical screeners");

        boolean hasVolatility = strategies.stream().anyMatch(s -> "volatility".equalsIgnoreCase(s.getId()));
        Assert.assertFalse(hasVolatility, "Option strategies list should exclude educational volatility guides");

        boolean hasExpectedMove = strategies.stream().anyMatch(s -> "expected-move".equalsIgnoreCase(s.getId()));
        Assert.assertFalse(hasExpectedMove, "Option strategies list should exclude educational Expected Move guides");

        boolean hasTechSpreads = strategies.stream().anyMatch(s -> s.getId().toLowerCase().contains("tech_"));
        Assert.assertFalse(hasTechSpreads, "Option strategies list must exclude legacy tech spread strategies");
    }

    @Test
    public void testLoadAllDescriptions_IncludesScreener() {
        List<StrategyDescriptionDto> all = service.loadAllDescriptions();
        Assert.assertNotNull(all);
        StrategyDescriptionDto pcs = all.stream().filter(s -> "put_credit_spread".equalsIgnoreCase(s.getId())).findFirst().orElse(null);
        Assert.assertNotNull(pcs);
        Assert.assertEquals(pcs.getBias(), "Bullish");
        Assert.assertEquals(pcs.getGreeks().get("Delta"), "Positive");

        boolean hasScreener = all.stream().anyMatch(s -> "atr_screener".equalsIgnoreCase(s.getId()));
        Assert.assertTrue(hasScreener, "All descriptions should include atr_screener");

        StrategyDescriptionDto vol = all.stream().filter(s -> "volatility".equalsIgnoreCase(s.getId())).findFirst().orElse(null);
        Assert.assertNotNull(vol, "All descriptions should include Volatility");
        Assert.assertEquals(vol.getCategory(), "Educational");
        Assert.assertEquals(vol.getBias(), "Market Metric");

        StrategyDescriptionDto em = all.stream().filter(s -> "expected-move".equalsIgnoreCase(s.getId())).findFirst().orElse(null);
        Assert.assertNotNull(em, "All descriptions should include expected-move");
        Assert.assertEquals(em.getCategory(), "Educational");
        Assert.assertEquals(em.getBias(), "Market Metric");
    }

    @Test
    public void testGetOptionGreeks_ReturnsGreeks() {
        List<OptionGreekDto> greeks = service.getOptionGreeks();
        Assert.assertNotNull(greeks);
        Assert.assertEquals(greeks.size(), 8, "Should return 8 Option Greek guides");

        // Verify Delta
        OptionGreekDto delta = greeks.stream().filter(g -> "delta".equals(g.getId())).findFirst().orElse(null);
        Assert.assertNotNull(delta);
        Assert.assertEquals(delta.getName(), "Delta");
        Assert.assertEquals(delta.getSymbol(), "Δ");
        Assert.assertEquals(delta.getOrder(), "First-Order");
        Assert.assertEquals(delta.getDerivative(), "∂V / ∂S");
        Assert.assertEquals(delta.getFilename(), "greeks/delta.md");
        Assert.assertFalse(delta.getSummary().isEmpty());

        // Verify Gamma
        OptionGreekDto gamma = greeks.stream().filter(g -> "gamma".equals(g.getId())).findFirst().orElse(null);
        Assert.assertNotNull(gamma);
        Assert.assertEquals(gamma.getName(), "Gamma");
        Assert.assertEquals(gamma.getSymbol(), "Γ");
        Assert.assertEquals(gamma.getOrder(), "Second-Order");
        Assert.assertEquals(gamma.getDerivative(), "∂²V / ∂S²");

        // Verify Second-Order Greeks presence
        Assert.assertTrue(greeks.stream().anyMatch(g -> "vanna".equals(g.getId())));
        Assert.assertTrue(greeks.stream().anyMatch(g -> "charm".equals(g.getId())));
        Assert.assertTrue(greeks.stream().anyMatch(g -> "volga".equals(g.getId())));
    }
}
