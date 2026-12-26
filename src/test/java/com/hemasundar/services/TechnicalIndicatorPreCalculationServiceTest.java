package com.hemasundar.services;

import com.hemasundar.cache.TechnicalIndicatorCache;
import com.hemasundar.services.supabase.SecurityIndicatorsRepository;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechnicalScreener;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class TechnicalIndicatorPreCalculationServiceTest {

    @Mock
    private TechnicalScreener technicalScreener;

    @Mock
    private SecuritiesResolver securitiesResolver;

    @Mock
    private SecurityIndicatorsRepository securityIndicatorsRepository;

    private TechnicalIndicatorPreCalculationService preCalculationService;
    private SecuritiesFilterConfig defaultFilterConfig;

    @BeforeMethod
    public void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        defaultFilterConfig = SecuritiesFilterConfig.builder()
                .filters(SecuritiesFilterConfig.FilterSettings.builder()
                        .rsi(SecuritiesFilterConfig.RsiConfig.builder().enabled(true).period(14).build())
                        .bollinger(SecuritiesFilterConfig.BollingerConfig.builder().enabled(true).period(20).stdDev(2.0).build())
                        .movingAverages(SecuritiesFilterConfig.MovingAveragesConfig.builder().enabled(true).periods(List.of(20, 50)).build())
                        .highs(SecuritiesFilterConfig.HighsConfig.builder().enabled(true).periods(List.of(5, 20, 252)).build())
                        .build())
                .build();
        when(securitiesResolver.loadSecuritiesFiltersConfig()).thenReturn(defaultFilterConfig);

        preCalculationService = new TechnicalIndicatorPreCalculationService(
                technicalScreener, securitiesResolver, Optional.empty(), new TechnicalIndicatorCache());
    }

    @Test
    public void testPreCalculateAllWithNullOrEmptySymbols() {
        preCalculationService.preCalculateAll(null, null);
        preCalculationService.preCalculateAll(Collections.emptyList(), null);
        verifyNoInteractions(technicalScreener);
    }

    @Test
    public void testPreCalculateAllWithSymbols() {
        ScreeningResult screeningResult = ScreeningResult.builder()
                .symbol("AAPL")
                .currentPrice(150.0)
                .build();

        when(technicalScreener.analyzeStock(eq("AAPL"), any(), any())).thenReturn(screeningResult);

        preCalculationService.preCalculateAll(List.of("AAPL"), null);

        verify(technicalScreener, times(1)).analyzeStock(eq("AAPL"), any(), any());
    }

    @Test
    public void testPreCalculateAllHandlingException() {
        when(technicalScreener.analyzeStock(eq("FAIL_SYM"), any(), any()))
                .thenThrow(new RuntimeException("API error"));

        @SuppressWarnings("unchecked")
        BiConsumer<String, String> alertCallback = mock(BiConsumer.class);

        preCalculationService.preCalculateAll(List.of("FAIL_SYM"), alertCallback);

        verify(alertCallback, times(1)).accept(contains("FAIL_SYM"), contains("API error"));
    }

    @Test
    public void testPreCalculateAll_SkipsWhenConfigMissingOrThrows() throws Exception {
        @SuppressWarnings("unchecked")
        BiConsumer<String, String> alertCallback = mock(BiConsumer.class);

        when(securitiesResolver.loadSecuritiesFiltersConfig()).thenReturn(null);
        preCalculationService.preCalculateAll(List.of("AAPL"), alertCallback);
        verify(alertCallback).accept(eq("PreCalculation"), contains("missing or empty"));

        when(securitiesResolver.loadSecuritiesFiltersConfig()).thenThrow(new IOException("Unreadable"));
        preCalculationService.preCalculateAll(List.of("AAPL"), alertCallback);
        verify(alertCallback).accept(eq("PreCalculation"), contains("Unreadable"));

        verifyNoInteractions(technicalScreener);
    }

    @Test
    public void testPreCalculateAll_EnrichesAndPersistsWhenRepoPresent() throws Exception {
        TechnicalIndicatorCache cache = new TechnicalIndicatorCache();
        TechnicalIndicatorPreCalculationService svc = new TechnicalIndicatorPreCalculationService(
                technicalScreener, securitiesResolver, Optional.of(securityIndicatorsRepository), cache);

        ScreeningResult screeningResult = ScreeningResult.builder().symbol("NVDA").currentPrice(120.0).build();
        when(technicalScreener.analyzeStock(eq("NVDA"), any(), any())).thenReturn(screeningResult);

        svc.preCalculateAll(List.of("NVDA"), null);
        verify(securityIndicatorsRepository, times(1)).enrichWithIVData(any());
        verify(securityIndicatorsRepository, times(1)).saveSecurityIndicators(List.of(screeningResult));

        // Second call hits in-memory cache and only saves
        svc.preCalculateAll(List.of("NVDA"), null);
        verify(technicalScreener, times(1)).analyzeStock(eq("NVDA"), any(), any());
        verify(securityIndicatorsRepository, times(2)).saveSecurityIndicators(List.of(screeningResult));
        Assert.assertNotNull(cache.get("NVDA"));
    }
}
