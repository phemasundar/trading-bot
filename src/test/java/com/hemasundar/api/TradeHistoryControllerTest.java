package com.hemasundar.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hemasundar.dto.Trade;
import com.hemasundar.services.history.TradeHistoryService;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

public class TradeHistoryControllerTest {

    @Mock
    private TradeHistoryService tradeHistoryService;

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        TradeHistoryController controller = new TradeHistoryController(tradeHistoryService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalApiExceptionHandler())
                .build();
    }

    @Test
    public void testGetSimilarTradesNullRequestOrTrade() throws Exception {
        mockMvc.perform(post("/api/strategies/history/similar-trades")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Request must include valid trade details"));

        TradeHistoryController.SimilarTradesRequest req2 = new TradeHistoryController.SimilarTradesRequest();
        mockMvc.perform(post("/api/strategies/history/similar-trades")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Request must include valid trade details"));
    }

    @Test
    public void testGetSimilarTradesSuccess() throws Exception {
        Trade target = Trade.builder().symbol("AAPL").build();
        Trade historyMatch = Trade.builder().symbol("AAPL").netCredit(150.0).build();

        TradeHistoryController.SimilarTradesRequest req = new TradeHistoryController.SimilarTradesRequest();
        req.setStrategyId("put_credit_spread");
        req.setTrade(target);
        req.setLimit(15);

        when(tradeHistoryService.findSimilarTrades(eq("put_credit_spread"), eq(target), eq(15)))
                .thenReturn(List.of(historyMatch));

        mockMvc.perform(post("/api/strategies/history/similar-trades")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].netCredit").value(150.0));
    }

    @Test
    public void testGetSimilarTradesExceptionHandling() throws Exception {
        Trade target = Trade.builder().symbol("AAPL").build();
        TradeHistoryController.SimilarTradesRequest req = new TradeHistoryController.SimilarTradesRequest();
        req.setTrade(target);

        when(tradeHistoryService.findSimilarTrades(any(), any(), anyInt()))
                .thenThrow(new RuntimeException("Service Error"));

        mockMvc.perform(post("/api/strategies/history/similar-trades")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error").value("Service Error"));
    }
}
