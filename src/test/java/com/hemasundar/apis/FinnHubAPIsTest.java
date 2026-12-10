package com.hemasundar.apis;

import com.hemasundar.config.properties.FinnHubConfig;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.services.ExecutionStateTracker;
import com.hemasundar.services.supabase.EarningsRepository;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.JavaUtils;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertTrue;

public class FinnHubAPIsTest {

    @Mock
    private FinnHubConfig mockConfig;

    @Mock
    private ApiErrorHandler mockApiErrorHandler;

    @Mock
    private EarningsRepository mockEarningsRepository;

    private MockRestServiceServer mockServer;
    private FinnHubAPIs apis;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(mockConfig.getApiKey()).thenReturn("test-key");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        apis = new FinnHubAPIs(mockConfig, mockApiErrorHandler, mockEarningsRepository, builder);
    }

    @Test
    public void testGetEarningsByTicker_CacheHit() {
        EarningsCalendarResponse.EarningCalendar earning = new EarningsCalendarResponse.EarningCalendar();
        earning.setSymbol("AAPL");
        earning.setDate(LocalDate.now(JavaUtils.APP_ZONE).plusDays(1));

        when(mockEarningsRepository.getEarningsFromCache(anyString(), any()))
                .thenReturn(Collections.singletonList(earning));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now(JavaUtils.APP_ZONE).plusDays(10));

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
    }

    @Test
    public void testGetEarningsByTicker_FreshFetch() {
        when(mockEarningsRepository.getEarningsFromCache(anyString(), any())).thenReturn(null);

        LocalDate futureDate = LocalDate.now(JavaUtils.APP_ZONE).plusDays(5);
        LocalDate expectedFromDate = LocalDate.now(JavaUtils.APP_ZONE).minusDays(FinnHubAPIs.EARNINGS_LOOKBACK_DAYS);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("symbol", "AAPL"))
                .andExpect(queryParam("from", expectedFromDate.toString()))
                .andExpect(queryParam("token", "test-key"))
                .andRespond(withSuccess(
                        "{\"earningsCalendar\": [{\"symbol\": \"AAPL\", \"date\": \"" + futureDate + "\"}]}",
                        MediaType.APPLICATION_JSON));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now(JavaUtils.APP_ZONE).plusDays(10));

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
        assertEquals(response.getEarningsCalendar().get(0).getDate(), futureDate);
        verify(mockEarningsRepository, times(1)).updateCache(eq("AAPL"), eq(expectedFromDate), any());
        mockServer.verify();
    }

    @Test
    public void testGetEarningsByTicker_ForceRefresh_BypassesCache() {
        LocalDate futureDate = LocalDate.now(JavaUtils.APP_ZONE).plusDays(15);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"earningsCalendar\": [{\"symbol\": \"AAPL\", \"date\": \"" + futureDate + "\"}]}",
                        MediaType.APPLICATION_JSON));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now(JavaUtils.APP_ZONE).plusDays(30), true);

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
        verify(mockEarningsRepository, never()).getEarningsFromCache(anyString(), any());
        verify(mockEarningsRepository, times(1)).updateCache(
                eq("AAPL"), eq(LocalDate.now(JavaUtils.APP_ZONE).minusDays(FinnHubAPIs.EARNINGS_LOOKBACK_DAYS)), any());
        mockServer.verify();
    }

    @Test
    public void testGetEarningsByTicker_NormalizesSlashToDot() {
        when(mockEarningsRepository.getEarningsFromCache(eq("BF.B"), any())).thenReturn(null);

        LocalDate futureDate = LocalDate.now(JavaUtils.APP_ZONE).plusDays(5);
        LocalDate expectedFromDate = LocalDate.now(JavaUtils.APP_ZONE).minusDays(FinnHubAPIs.EARNINGS_LOOKBACK_DAYS);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("symbol", "BF.B"))
                .andRespond(withSuccess(
                        "{\"earningsCalendar\": [{\"symbol\": \"BF.B\", \"date\": \"" + futureDate + "\"}]}",
                        MediaType.APPLICATION_JSON));

        EarningsCalendarResponse response = apis.getEarningsByTicker("BF/B", LocalDate.now(JavaUtils.APP_ZONE).plusDays(10));

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
        assertEquals(response.getEarningsCalendar().get(0).getSymbol(), "BF.B");
        verify(mockEarningsRepository, times(1)).updateCache(eq("BF.B"), eq(expectedFromDate), any());
        mockServer.verify();
    }

    @Test
    public void testGetEarningsByTicker_400ReturnsEmpty() {
        when(mockEarningsRepository.getEarningsFromCache(anyString(), any())).thenReturn(null);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad symbol"));

        EarningsCalendarResponse response = apis.getEarningsByTicker("INVALID", LocalDate.now(JavaUtils.APP_ZONE).plusDays(10));
        assertTrue(response.getEarningsCalendar().isEmpty());
        verify(mockApiErrorHandler).handle400Error("FinnHub Earnings API", "INVALID", "bad symbol");
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetEarningsByTicker_Failure() {
        when(mockEarningsRepository.getEarningsFromCache(anyString(), any())).thenReturn(null);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal Server Error"));

        apis.getEarningsByTicker("AAPL", LocalDate.now(JavaUtils.APP_ZONE).plusDays(10));
    }

    @Test
    public void testPullEarningsForSymbols_ForceRefreshAndEarlyStop() {
        ExecutionStateTracker tracker = new ExecutionStateTracker();
        tracker.startGlobalExecution("Init");

        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(queryParam("symbol", "AAPL"))
                .andRespond(withSuccess("{\"earningsCalendar\": []}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(queryParam("symbol", "MSFT"))
                .andRespond(withSuccess("{\"earningsCalendar\": []}", MediaType.APPLICATION_JSON));

        apis.pullEarningsForSymbols(List.of("AAPL", "MSFT"), true, tracker);
        assertEquals(tracker.getCurrentExecutionTask(), "Refreshing Earnings: MSFT (2/2)");
        mockServer.verify();

        // Empty list returns early without HTTP calls
        apis.pullEarningsForSymbols(Collections.emptyList(), false, tracker);

        // Cancelled execution stops loop cleanly
        tracker.requestCancellation();
        apis.pullEarningsForSymbols(List.of("NVDA"), false, tracker);
    }
}
