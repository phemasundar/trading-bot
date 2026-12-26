package com.hemasundar.api;

import com.hemasundar.dto.ExpectedMoveExpiryDto;
import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.dto.SecuritiesGroupDto;
import com.hemasundar.services.supabase.ExpectedMoveRepository;
import com.hemasundar.services.supabase.SecurityIndicatorsRepository;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.utils.SecuritiesResolver;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class SecuritiesControllerTest {

    @Mock
    private SecuritiesResolver securitiesResolver;

    @Mock
    private SecurityIndicatorsRepository securityIndicatorsRepository;

    @Mock
    private ExpectedMoveRepository expectedMoveRepository;

    private MockMvc mockMvc;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        SecuritiesController controller = new SecuritiesController(
                securitiesResolver, securityIndicatorsRepository, expectedMoveRepository);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
    }

    @Test
    public void testGetSecuritiesMaps_Success() throws Exception {
        when(securitiesResolver.loadSecuritiesMaps()).thenReturn(Map.of("portfolio", List.of("AAPL", "MSFT")));

        mockMvc.perform(get("/api/securities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.portfolio[0]").value("AAPL"));
    }

    @Test
    public void testGetSecuritiesMaps_Error() throws Exception {
        when(securitiesResolver.loadSecuritiesMaps()).thenThrow(new IOException("Disk read error"));

        mockMvc.perform(get("/api/securities"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Failed to load securities map: Disk read error"));
    }

    @Test
    public void testGetSecuritiesGroups_Success() throws Exception {
        SecuritiesGroupDto dto = SecuritiesGroupDto.builder()
                .id("1_portfolio")
                .fileName("1_portfolio.yaml")
                .displayName("Portfolio")
                .symbolCount(2)
                .symbols(List.of("NVDA", "AAPL"))
                .build();
        when(securitiesResolver.loadSecuritiesGroups()).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/securities/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("1_portfolio"))
                .andExpect(jsonPath("$[0].displayName").value("Portfolio"))
                .andExpect(jsonPath("$[0].symbols[0]").value("NVDA"));
    }

    @Test
    public void testGetSecuritiesFilterConfig_Success() throws Exception {
        SecuritiesFilterConfig config = SecuritiesFilterConfig.builder()
                .filters(SecuritiesFilterConfig.FilterSettings.builder()
                        .rsi(SecuritiesFilterConfig.RsiConfig.builder()
                                .enabled(true)
                                .period(14)
                                .oversold(30.0)
                                .overbought(70.0)
                                .build())
                        .build())
                .build();
        when(securitiesResolver.loadSecuritiesFiltersConfig()).thenReturn(config);

        mockMvc.perform(get("/api/securities/filter-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.filters.rsi.period").value(14));
    }

    @Test
    public void testGetSecuritiesData_Success() throws Exception {
        ScreeningResult res = ScreeningResult.builder()
                .symbol("NVDA")
                .companyName("NVIDIA Corporation")
                .currentPrice(120.5)
                .rsi(28.4)
                .rsiOversold(true)
                .ivPercentile(45.0)
                .ivRank(35.5)
                .build();
        when(securityIndicatorsRepository.getSecurityIndicatorsForSymbols(any())).thenReturn(Map.of("NVDA", res));
        when(expectedMoveRepository.getExpectedMoveUpdatedAtForSymbols(any()))
                .thenReturn(Map.of("NVDA", "2026-10-27T19:45:00Z"));

        mockMvc.perform(post("/api/securities/data")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\": [\"NVDA\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.NVDA.symbol").value("NVDA"))
                .andExpect(jsonPath("$.NVDA.currentPrice").value(120.5))
                .andExpect(jsonPath("$.NVDA.rsiOversold").value(true))
                .andExpect(jsonPath("$.NVDA.ivPercentile").value(45.0))
                .andExpect(jsonPath("$.NVDA.ivRank").value(35.5))
                .andExpect(jsonPath("$.NVDA.expectedMoveUpdatedAt").value("2026-10-27T19:45:00Z"));
    }

    @Test
    public void testGetExpectedMoves_Success() throws Exception {
        ExpectedMoveSnapshotDto snap = ExpectedMoveSnapshotDto.builder()
                .symbol("NVDA")
                .spotPrice(138.45)
                .currentIv(46.2)
                .expirations(List.of(ExpectedMoveExpiryDto.builder()
                        .expiryDate("2026-11-20")
                        .dte(24)
                        .expirationType("MONTHLY")
                        .valid(true)
                        .upperBound(151.65)
                        .lowerBound(125.25)
                        .build()))
                .updatedAt("2026-10-27T19:45:00Z")
                .build();
        when(expectedMoveRepository.getExpectedMoveSnapshot("NVDA")).thenReturn(Optional.of(snap));

        mockMvc.perform(get("/api/securities/nvda/expected-moves"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("NVDA"))
                .andExpect(jsonPath("$.spotPrice").value(138.45))
                .andExpect(jsonPath("$.expirations[0].expiryDate").value("2026-11-20"));
    }

    @Test
    public void testGetExpectedMoves_NotFound() throws Exception {
        when(expectedMoveRepository.getExpectedMoveSnapshot("XYZ")).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/securities/XYZ/expected-moves"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("No Expected Move snapshot available for XYZ"));
    }

    @Test
    public void testGetExpectedMoves_InvalidSymbolReturns400() throws Exception {
        mockMvc.perform(get("/api/securities/BAD$SYM!/expected-moves"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid ticker symbol"));
    }

    @Test
    public void testGetSecuritiesData_EmptyRequest() throws Exception {
        mockMvc.perform(post("/api/securities/data")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    public void testGetSecuritiesData_BlankSymbolReturns400() throws Exception {
        mockMvc.perform(post("/api/securities/data")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"symbols\": [\"\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(org.hamcrest.Matchers.containsString("Symbol must not be blank")));
    }
}

