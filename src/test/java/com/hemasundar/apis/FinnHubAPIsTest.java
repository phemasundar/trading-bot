package com.hemasundar.apis;

import com.hemasundar.config.properties.FinnHubConfig;
import com.hemasundar.pojos.EarningsCalendarResponse;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.EarningsCacheManager;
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
    private EarningsCacheManager mockEarningsCacheManager;

    private MockRestServiceServer mockServer;
    private FinnHubAPIs apis;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(mockConfig.getApiKey()).thenReturn("test-key");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        apis = new FinnHubAPIs(mockConfig, mockApiErrorHandler, mockEarningsCacheManager, builder);
    }

    @Test
    public void testGetEarningsByTicker_CacheHit() {
        EarningsCalendarResponse.EarningCalendar earning = new EarningsCalendarResponse.EarningCalendar();
        earning.setSymbol("AAPL");
        earning.setDate(LocalDate.now().plusDays(1));

        when(mockEarningsCacheManager.getEarningsFromCache(anyString(), any()))
                .thenReturn(Collections.singletonList(earning));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now().plusDays(10));

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
    }

    @Test
    public void testGetEarningsByTicker_FreshFetch() {
        when(mockEarningsCacheManager.getEarningsFromCache(anyString(), any())).thenReturn(null);

        LocalDate futureDate = LocalDate.now().plusDays(5);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("symbol", "AAPL"))
                .andExpect(queryParam("token", "test-key"))
                .andRespond(withSuccess(
                        "{\"earningsCalendar\": [{\"symbol\": \"AAPL\", \"date\": \"" + futureDate + "\"}]}",
                        MediaType.APPLICATION_JSON));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now().plusDays(10));

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
        assertEquals(response.getEarningsCalendar().get(0).getDate(), futureDate);
        verify(mockEarningsCacheManager, times(1)).updateCache(eq("AAPL"), any());
        mockServer.verify();
    }

    @Test
    public void testGetEarningsByTicker_ForceRefresh_BypassesCache() {
        LocalDate futureDate = LocalDate.now().plusDays(15);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"earningsCalendar\": [{\"symbol\": \"AAPL\", \"date\": \"" + futureDate + "\"}]}",
                        MediaType.APPLICATION_JSON));

        EarningsCalendarResponse response = apis.getEarningsByTicker("AAPL", LocalDate.now().plusDays(30), true);

        assertNotNull(response);
        assertEquals(response.getEarningsCalendar().size(), 1);
        verify(mockEarningsCacheManager, never()).getEarningsFromCache(anyString(), any());
        verify(mockEarningsCacheManager, times(1)).updateCache(eq("AAPL"), any());
        mockServer.verify();
    }

    @Test
    public void testGetEarningsByTicker_400ReturnsEmpty() {
        when(mockEarningsCacheManager.getEarningsFromCache(anyString(), any())).thenReturn(null);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad symbol"));

        EarningsCalendarResponse response = apis.getEarningsByTicker("INVALID", LocalDate.now().plusDays(10));
        assertTrue(response.getEarningsCalendar().isEmpty());
        verify(mockApiErrorHandler).handle400Error("FinnHub Earnings API", "INVALID", "bad symbol");
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetEarningsByTicker_Failure() {
        when(mockEarningsCacheManager.getEarningsFromCache(anyString(), any())).thenReturn(null);
        mockServer.expect(requestTo(containsString("/calendar/earnings")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("Internal Server Error"));

        apis.getEarningsByTicker("AAPL", LocalDate.now().plusDays(10));
    }
}
