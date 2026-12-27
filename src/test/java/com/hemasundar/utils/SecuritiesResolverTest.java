package com.hemasundar.utils;

import com.hemasundar.dto.SecuritiesGroupDto;
import com.hemasundar.pojos.Securities;
import com.hemasundar.technical.SecuritiesFilterConfig;
import org.mockito.MockedStatic;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.testng.Assert.*;

/**
 * Unit tests for {@link SecuritiesResolver}.
 *
 * <p>Since the refactoring (lazy Wikipedia loading), SecuritiesResolver is now
 * responsible <em>only</em> for static YAML files. Dynamic keywords (SPY, QQQ)
 * are resolved lazily by {@link com.hemasundar.config.StrategiesConfigLoader}
 * via {@link WikipediaSecuritiesFetcher} at execution time.
 */
public class SecuritiesResolverTest {

    private SecuritiesResolver resolver;
    private MockedStatic<FilePaths> mockedFilePaths;
    private MockedStatic<JavaUtils> mockedJavaUtils;

    @BeforeMethod
    public void setUp() {
        resolver = new SecuritiesResolver(null);          // no Wikipedia dependency
        mockedFilePaths = mockStatic(FilePaths.class);
        mockedJavaUtils = mockStatic(JavaUtils.class);
    }

    @AfterMethod
    public void tearDown() {
        mockedFilePaths.close();
        mockedJavaUtils.close();
    }

    // ── Static YAML loading ──────────────────────────────────────────────────────

    @Test
    public void testLoadSecuritiesMaps_allStaticKeysPresent() throws IOException {
        String mockYaml = "securities:\n  - AAPL\n  - TSLA";
        Securities mockSecurities = new Securities(List.of("AAPL", "TSLA"));

        when(FilePaths.readResource(anyString())).thenReturn(mockYaml);
        when(JavaUtils.convertYamlToPojo(eq(mockYaml), eq(Securities.class))).thenReturn(mockSecurities);

        Map<String, List<String>> result = resolver.loadSecuritiesMaps();

        assertNotNull(result);
        assertTrue(result.containsKey("portfolio"), "Should contain 'portfolio'");
        assertTrue(result.containsKey("top100"),    "Should contain 'top100'");
        assertTrue(result.containsKey("bullish"),   "Should contain 'bullish'");
        assertTrue(result.containsKey("2026"),      "Should contain '2026'");
        assertTrue(result.containsKey("tracking"),  "Should contain 'tracking'");
        assertEquals(result.get("portfolio").size(), 2);
        assertTrue(result.get("portfolio").contains("AAPL"));
    }

    @Test
    public void testLoadSecuritiesMaps_dynamicKeysShouldNotBePresentEagerly() throws IOException {
        // SPY and QQQ must NOT be populated by SecuritiesResolver — they are loaded
        // lazily by StrategiesConfigLoader only when a strategy that uses them is executed.
        String mockYaml = "securities:\n  - AAPL";
        Securities mockSecurities = new Securities(List.of("AAPL"));
        when(FilePaths.readResource(anyString())).thenReturn(mockYaml);
        when(JavaUtils.convertYamlToPojo(eq(mockYaml), eq(Securities.class))).thenReturn(mockSecurities);

        Map<String, List<String>> result = resolver.loadSecuritiesMaps();

        assertFalse(result.containsKey("SPY"),
                "SPY should NOT be eagerly loaded by SecuritiesResolver (lazy via StrategiesConfigLoader)");
        assertFalse(result.containsKey("QQQ"),
                "QQQ should NOT be eagerly loaded by SecuritiesResolver (lazy via StrategiesConfigLoader)");
    }

    @Test(expectedExceptions = IOException.class)
    public void testLoadSecuritiesMaps_staticFileReadError() throws IOException {
        when(FilePaths.readResource(anyString())).thenThrow(new IOException("Disk error"));
        resolver.loadSecuritiesMaps(); // should propagate the IOException
    }

    // ── formatDisplayName tests ──────────────────────────────────────────────────

    @Test
    public void testFormatDisplayName() {
        assertEquals(resolver.formatDisplayName("1_portfolio"), "Portfolio");
        assertEquals(resolver.formatDisplayName("2_tracking"), "Tracking");
        assertEquals(resolver.formatDisplayName("3_bullish"), "Bullish");
        assertEquals(resolver.formatDisplayName("4_2026"), "2026");
        assertEquals(resolver.formatDisplayName("top100"), "Top 100");
        assertEquals(resolver.formatDisplayName("custom_watchlist"), "Custom Watchlist");
        assertEquals(resolver.formatDisplayName(""), "");
        assertEquals(resolver.formatDisplayName(null), "");
    }

    // ── loadSecuritiesFiltersConfig tests ────────────────────────────────────────

    @Test
    public void testLoadSecuritiesFiltersConfig() throws IOException {
        String mockYaml = "filters:\n  rsi:\n    enabled: true\n    period: 14";
        SecuritiesFilterConfig mockConfig = SecuritiesFilterConfig.builder()
                .filters(SecuritiesFilterConfig.FilterSettings.builder()
                        .rsi(SecuritiesFilterConfig.RsiConfig.builder()
                                .enabled(true)
                                .period(14)
                                .build())
                        .build())
                .build();

        when(FilePaths.readResource(FilePaths.securitiesFiltersConfig)).thenReturn(mockYaml);
        when(JavaUtils.convertYamlToPojo(eq(mockYaml), eq(SecuritiesFilterConfig.class))).thenReturn(mockConfig);

        SecuritiesFilterConfig config = resolver.loadSecuritiesFiltersConfig();
        assertNotNull(config);
        assertNotNull(config.getFilters());
        assertTrue(config.getFilters().getRsi().isEnabled());
        assertEquals(config.getFilters().getRsi().getPeriod(), 14);
    }

    @Test
    public void testResolveSymbols_StaticDynamicInlineAndMissing() throws IOException {
        WikipediaSecuritiesFetcher mockWiki = mock(WikipediaSecuritiesFetcher.class);
        when(mockWiki.fetch("SPY")).thenReturn(List.of("AAPL", "MSFT"));
        when(mockWiki.fetch("QQQ")).thenReturn(List.of("NVDA"));

        Map<String, List<String>> staticMap = Map.of(
                "portfolio", List.of("GOOG"),
                "emptygroup", Collections.emptyList()
        );
        SecuritiesResolver withWiki = new SecuritiesResolver(mockWiki);

        List<String> resolved = withWiki.resolveTargetSymbols(
                "PORTFOLIO, emptygroup, SPY, QQQ, unknownKey, ", " tsla , aapl , ", staticMap);

        assertEquals(resolved, List.of("GOOG", "AAPL", "MSFT", "NVDA", "TSLA"));
        verify(mockWiki).fetch("SPY");
        verify(mockWiki).fetch("QQQ");

        List<String> inlineOnly = resolver.resolveTargetSymbols("", " amd , nvda ");
        assertEquals(inlineOnly, List.of("AMD", "NVDA"));

        String mockYaml = "securities:\n  - AAPL";
        when(FilePaths.readResource(anyString())).thenReturn(mockYaml);
        when(JavaUtils.convertYamlToPojo(eq(mockYaml), eq(Securities.class)))
                .thenReturn(new Securities(List.of("AAPL")));
        List<String> loaded = resolver.resolveTargetSymbols("portfolio", "msft");
        assertEquals(loaded, List.of("AAPL", "MSFT"));
    }

    @Test
    public void testNormalizeSymbol() {
        assertNull(SecuritiesResolver.normalizeSymbol(null));
        assertEquals(SecuritiesResolver.normalizeSymbol("BF/B"), "BF.B");
        assertEquals(SecuritiesResolver.normalizeSymbol(" brk/b "), "BRK.B");
        assertEquals(SecuritiesResolver.normalizeSymbol("BRK.B"), "BRK.B");
        assertEquals(SecuritiesResolver.normalizeSymbol("aapl"), "AAPL");
    }

    @Test
    public void testResolveSymbols_NormalizesSlashToDot() {
        WikipediaSecuritiesFetcher mockWiki = mock(WikipediaSecuritiesFetcher.class);
        when(mockWiki.fetch("SPY")).thenReturn(List.of("BF/B", "AAPL"));

        Map<String, List<String>> staticMap = Map.of("top100", List.of("BRK/B", "BF.B"));
        SecuritiesResolver withWiki = new SecuritiesResolver(mockWiki);

        List<String> resolved = withWiki.resolveTargetSymbols("top100, SPY", " brk/b , bf/b ", staticMap);
        assertEquals(resolved, List.of("BRK.B", "BF.B", "AAPL"));
    }

    @Test
    public void testApplySymbolFilters_IncludeExcludeAndPrecedence() {
        List<String> watchlist = List.of("AAPL", "MSFT", "TSLA", "NVDA", "BRK/B");

        assertEquals(
                SecuritiesResolver.applySymbolFilters(watchlist, null, List.of("tsla, nvda", "brk/b")),
                List.of("AAPL", "MSFT"));
        assertEquals(
                SecuritiesResolver.applySymbolFilters(watchlist, List.of("nvda, aapl, goog"), null),
                List.of("AAPL", "NVDA"));
        assertEquals(
                SecuritiesResolver.applySymbolFilters(Collections.emptyList(), List.of("aapl, tsla"), List.of("TSLA")),
                List.of("AAPL"));
        assertEquals(
                SecuritiesResolver.applySymbolFilters(watchlist, List.of("AAPL", "TSLA"), List.of("tsla")),
                List.of("AAPL"));
        assertEquals(
                SecuritiesResolver.applySymbolFilters(watchlist, Collections.emptyList(), List.of("   ", "")),
                List.of("AAPL", "MSFT", "TSLA", "NVDA", "BRK.B"));
        assertTrue(SecuritiesResolver.applySymbolFilters(null, null, null).isEmpty());
    }

    @Test
    public void testLoadSecuritiesGroups_DiscoversClasspathYamlFiles() throws IOException {
        when(JavaUtils.convertYamlToPojo(anyString(), eq(Securities.class))).thenCallRealMethod();
        List<SecuritiesGroupDto> groups = resolver.loadSecuritiesGroups();
        assertNotNull(groups);
        assertFalse(groups.isEmpty(), "Expected classpath securities/*.yaml groups to be discovered");
        assertTrue(groups.stream().allMatch(g -> g.getId() != null && g.getDisplayName() != null));
    }
}
