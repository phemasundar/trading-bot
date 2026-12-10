package com.hemasundar.apis;

import com.hemasundar.options.models.ExpirationChainResponse;
import com.hemasundar.options.models.OptionChainResponse;
import com.hemasundar.pojos.MarketHoursResponse;
import com.hemasundar.pojos.PriceHistoryResponse;
import com.hemasundar.pojos.QuotesResponse;
import com.hemasundar.utils.ApiErrorHandler;
import com.hemasundar.utils.SchwabApiExecutor;
import com.hemasundar.utils.TokenProvider;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

public class ThinkOrSwimAPIsTest {

    @Mock
    private TokenProvider tokenProvider;
    @Mock
    private ApiErrorHandler apiErrorHandler;
    @Mock
    private SchwabApiExecutor schwabApiExecutor;

    private MockRestServiceServer mockServer;
    private ThinkOrSwimAPIs apis;

    @BeforeMethod
    public void setUp() {
        MockitoAnnotations.openMocks(this);
        when(tokenProvider.getAccessToken()).thenReturn("test-token");
        when(schwabApiExecutor.executeWithRetry(anyString(), any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(1);
            return supplier.get();
        });

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        apis = new ThinkOrSwimAPIs(tokenProvider, apiErrorHandler, schwabApiExecutor, builder);
    }

    @Test
    public void testGetQuotes_Success() {
        mockServer.expect(requestTo(containsString("/quotes")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andExpect(queryParam("symbols", "AAPL"))
                .andRespond(withSuccess("{\"AAPL\": {\"assetMainType\": \"EQUITY\", \"realtime\": true, \"ssid\": 12345}}", MediaType.APPLICATION_JSON));

        Map<String, QuotesResponse.QuoteData> quotes = apis.getQuotes(List.of("AAPL"));
        assertNotNull(quotes);
        assertTrue(quotes.containsKey("AAPL"));
        mockServer.verify();
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetQuotes_Failure() {
        mockServer.expect(requestTo(containsString("/quotes")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));

        apis.getQuotes(List.of("AAPL"));
    }

    @Test
    public void testGetQuote_Single_Success() {
        mockServer.expect(requestTo(containsString("/AAPL/quotes")))
                .andRespond(withSuccess("{\"AAPL\": {\"assetMainType\": \"EQUITY\", \"realtime\": true, \"ssid\": 12345}}", MediaType.APPLICATION_JSON));

        QuotesResponse.QuoteData quote = apis.getQuote("AAPL");
        assertNotNull(quote);
        mockServer.verify();
    }

    @Test
    public void testDotSymbolTranslatedToSchwabSlashAndNormalizedBack() {
        // Single quote encodes '/' as '%2F' in the path segment and normalizes response symbol back to '.'
        mockServer.expect(requestTo(containsString("/BF%2FB/quotes")))
                .andRespond(withSuccess("{\"BF/B\": {\"symbol\": \"BF/B\", \"assetMainType\": \"EQUITY\", \"realtime\": true, \"ssid\": 12345}}", MediaType.APPLICATION_JSON));
        QuotesResponse.QuoteData single = apis.getQuote("BF.B");
        assertNotNull(single);
        assertEquals(single.getSymbol(), "BF.B");
        mockServer.verify();

        // Batch quotes sends slash symbols and normalizes map keys and payload symbols back to '.'
        mockServer.reset();
        mockServer.expect(requestTo(containsString("/quotes")))
                .andExpect(queryParam("symbols", "BRK/B,BF/B"))
                .andRespond(withSuccess("{\"BRK/B\": {\"symbol\": \"BRK/B\", \"assetMainType\": \"EQUITY\"}, \"BF/B\": {\"symbol\": \"BF/B\", \"assetMainType\": \"EQUITY\"}}", MediaType.APPLICATION_JSON));
        Map<String, QuotesResponse.QuoteData> quotes = apis.getQuotes(List.of("BRK.B", "BF/B"));
        assertTrue(quotes.containsKey("BRK.B"));
        assertTrue(quotes.containsKey("BF.B"));
        assertEquals(quotes.get("BRK.B").getSymbol(), "BRK.B");
        mockServer.verify();

        // Price history sends encoded slash symbol and normalizes returned symbol back to '.'
        mockServer.reset();
        mockServer.expect(requestTo(containsString("/pricehistory")))
                .andExpect(requestTo(containsString("symbol=BF%2FB")))
                .andRespond(withSuccess("{\"candles\": [], \"symbol\": \"BF/B\", \"empty\": false}", MediaType.APPLICATION_JSON));
        PriceHistoryResponse history = apis.getYearlyPriceHistory("BF.B", 1);
        assertNotNull(history);
        assertEquals(history.getSymbol(), "BF.B");
        mockServer.verify();

        // Option chain sends encoded slash symbol and normalizes returned symbol back to '.'
        mockServer.reset();
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(requestTo(containsString("symbol=BRK%2FB")))
                .andRespond(withSuccess("{\"symbol\": \"BRK/B\", \"underlyingPrice\": 500.0}", MediaType.APPLICATION_JSON));
        OptionChainResponse chain = apis.getOptionChain("BRK.B");
        assertNotNull(chain);
        assertEquals(chain.getSymbol(), "BRK.B");
        mockServer.verify();
    }

    @Test
    public void testGetQuote_Single_400Error() {
        mockServer.expect(requestTo(containsString("/INVALID/quotes")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("{\"error\": \"Invalid symbol\"}"));

        QuotesResponse.QuoteData quote = apis.getQuote("INVALID");
        assertNull(quote);
        mockServer.verify();
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetQuote_Single_500Error() {
        mockServer.expect(requestTo(containsString("/AAPL/quotes")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));

        apis.getQuote("AAPL");
    }

    @Test
    public void testGetOptionChain_Success() {
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "ALL"))
                .andRespond(withSuccess("{\"symbol\": \"AAPL\", \"underlyingPrice\": 150.0}", MediaType.APPLICATION_JSON));

        OptionChainResponse chain = apis.getOptionChain("AAPL");
        assertNotNull(chain);
        assertEquals(chain.getSymbol(), "AAPL");
        mockServer.verify();
    }

    @Test
    public void testGetOptionChain_SplitSucceeds() {
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "ALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "CALL"))
                .andRespond(withSuccess("{\"symbol\": \"AAPL\", \"underlyingPrice\": 150.0, \"callExpDateMap\": {}}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "PUT"))
                .andRespond(withSuccess("{\"symbol\": \"AAPL\", \"underlyingPrice\": 150.0, \"putExpDateMap\": {}}", MediaType.APPLICATION_JSON));

        OptionChainResponse chain = apis.getOptionChain("AAPL");
        assertNotNull(chain);
        assertEquals(chain.getSymbol(), "AAPL");
        mockServer.verify();
    }

    @Test
    public void testGetOptionChain_SplitFails_FallbackSucceeds() {
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "ALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "CALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("strikeCount", "200"))
                .andRespond(withSuccess("{\"symbol\": \"AAPL\", \"underlyingPrice\": 150.0}", MediaType.APPLICATION_JSON));

        OptionChainResponse chain = apis.getOptionChain("AAPL");
        assertNotNull(chain);
        assertEquals(chain.getSymbol(), "AAPL");
        mockServer.verify();
    }

    @Test
    public void testGetOptionChain_SplitFails_FallbackRetryMultipleTimes() {
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "ALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "CALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("strikeCount", "200"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("strikeCount", "150"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("strikeCount", "100"))
                .andRespond(withSuccess("{\"symbol\": \"AAPL\", \"underlyingPrice\": 150.0}", MediaType.APPLICATION_JSON));

        OptionChainResponse chain = apis.getOptionChain("AAPL");
        assertNotNull(chain);
        assertEquals(chain.getSymbol(), "AAPL");
        mockServer.verify();
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetOptionChain_SplitFails_FallbackFailsThreshold() {
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "ALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        mockServer.expect(requestTo(containsString("/chains")))
                .andExpect(queryParam("contractType", "CALL"))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        for (String count : List.of("200", "150", "100", "50")) {
            mockServer.expect(requestTo(containsString("/chains")))
                    .andExpect(queryParam("strikeCount", count))
                    .andRespond(withStatus(HttpStatus.BAD_GATEWAY).body("Body buffer overflow"));
        }

        try {
            apis.getOptionChain("AAPL");
        } finally {
            mockServer.verify();
        }
    }

    @Test
    public void testGetExpirationChain_Success() {
        mockServer.expect(requestTo(containsString("/expirationchain")))
                .andExpect(queryParam("symbol", "AAPL"))
                .andRespond(withSuccess("{\"expirations\": [{\"date\": \"2024-01-01\", \"daysToExpiration\": 10}]}", MediaType.APPLICATION_JSON));

        ExpirationChainResponse expirationChain = apis.getExpirationChain("AAPL");
        assertNotNull(expirationChain);
        mockServer.verify();
    }

    @Test
    public void testGetPriceHistory_Success() {
        mockServer.expect(requestTo(containsString("/pricehistory")))
                .andExpect(queryParam("symbol", "AAPL"))
                .andRespond(withSuccess("{\"candles\": [], \"symbol\": \"AAPL\", \"empty\": false, \"previousClose\": 150.0, \"previousCloseDate\": 0}", MediaType.APPLICATION_JSON));

        PriceHistoryResponse history = apis.getYearlyPriceHistory("AAPL", 1);
        assertNotNull(history);
        assertEquals(history.getSymbol(), "AAPL");
        mockServer.verify();
    }

    @Test
    public void testGetMarketHours_Success() {
        mockServer.expect(requestTo(containsString("/markets")))
                .andExpect(queryParam("markets", "equity", "option"))
                .andRespond(withSuccess("{\"equity\": {}, \"option\": {}}", MediaType.APPLICATION_JSON));

        MarketHoursResponse res = apis.getMarketHours();
        assertNotNull(res);
        mockServer.verify();
    }

    @Test
    public void testGetMarketHour_Single_Success() {
        mockServer.expect(requestTo(containsString("/markets/equity")))
                .andRespond(withSuccess("{\"equity\": {}}", MediaType.APPLICATION_JSON));

        String res = apis.getMarketHour("equity", null);
        assertNotNull(res);
        assertTrue(res.contains("equity"));
        mockServer.verify();
    }

    @Test
    public void testGetMovers_Success() {
        mockServer.expect(requestTo(containsString("/movers/")))
                .andExpect(queryParam("sort", "UP"))
                .andExpect(queryParam("frequency", "0"))
                .andRespond(withSuccess("[{\"symbol\": \"AAPL\", \"change\": 1.5, \"direction\": \"up\"}]", MediaType.APPLICATION_JSON));

        String movers = apis.getMovers("$SPX", "UP", 0);
        assertNotNull(movers);
        assertTrue(movers.contains("AAPL"));
        mockServer.verify();
    }

    @Test
    public void testGetMovers_400Error() {
        mockServer.expect(requestTo(containsString("/movers/INVALID")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("Error"));

        String res = apis.getMovers("INVALID", null, null);
        assertNull(res);
        mockServer.verify();
    }

    @Test
    public void testGetInstruments_Success() {
        mockServer.expect(requestTo(containsString("/instruments")))
                .andExpect(queryParam("symbol", "AAPL"))
                .andExpect(queryParam("projection", "symbol-search"))
                .andRespond(withSuccess("{\"AAPL\": {\"symbol\": \"AAPL\", \"description\": \"Apple Inc.\"}}", MediaType.APPLICATION_JSON));

        String instruments = apis.getInstruments("AAPL", "symbol-search");
        assertNotNull(instruments);
        assertTrue(instruments.contains("AAPL"));
        mockServer.verify();
    }

    @Test
    public void testGetInstrumentByCusip_Success() {
        mockServer.expect(requestTo(containsString("/instruments/12345678")))
                .andRespond(withSuccess("[{\"symbol\": \"AAPL\", \"description\": \"Apple Inc.\"}]", MediaType.APPLICATION_JSON));

        String res = apis.getInstrumentByCusip("12345678");
        assertNotNull(res);
        assertTrue(res.contains("AAPL"));
        mockServer.verify();
    }

    @Test
    public void testGetInstrumentByCusip_404Error() {
        mockServer.expect(requestTo(containsString("/instruments/NOTFOUND")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("not found"));

        String res = apis.getInstrumentByCusip("NOTFOUND");
        assertNull(res);
        mockServer.verify();
    }

    @Test
    public void testOptionalParametersAnd400ErrorBranches() {
        mockServer.expect(requestTo(containsString("/quotes")))
                .andExpect(queryParam("fields", "quote"))
                .andExpect(queryParam("indicative", "true"))
                .andRespond(withSuccess("{\"AAPL\": {\"assetMainType\": \"EQUITY\"}}", MediaType.APPLICATION_JSON));
        assertNotNull(apis.getQuotes(List.of("AAPL"), "quote", true));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/AAPL/quotes")))
                .andExpect(queryParam("fields", "quote"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("not found"));
        assertNull(apis.getQuote("AAPL", "quote"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/chains")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad req"));
        assertNull(apis.getOptionChain("BAD"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/expirationchain")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad req"));
        assertNull(apis.getExpirationChain("BAD"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/pricehistory")))
                .andExpect(queryParam("startDate", "1000"))
                .andExpect(queryParam("endDate", "2000"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad req"));
        assertNull(apis.getPriceHistory("BAD", "year", 1, "daily", 1, 1000L, 2000L, true, false));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/markets/equity")))
                .andExpect(queryParam("date", "2026-01-02"))
                .andRespond(withSuccess("{\"equity\": {}}", MediaType.APPLICATION_JSON));
        assertTrue(apis.getMarketHour("equity", "2026-01-02").contains("equity"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/instruments")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad"));
        assertNull(apis.getInstruments("BAD", "symbol-search"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/instruments/BAD")))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("bad"));
        assertNull(apis.getInstrumentByCusip("BAD"));
        mockServer.verify();
    }

    @Test
    public void test500FailureBranches() {
        mockServer.expect(requestTo(containsString("/expirationchain")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getExpirationChain("AAPL"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/pricehistory")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getYearlyPriceHistory("AAPL", 1));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/markets")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getMarketHours());
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/markets/equity")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getMarketHour("equity", null));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/movers/")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getMovers("$SPX", null, null));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/instruments")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getInstruments("AAPL", "fundamental"));
        mockServer.verify();

        mockServer.reset();
        mockServer.expect(requestTo(containsString("/instruments/ERR")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("err"));
        org.testng.Assert.assertThrows(RuntimeException.class, () -> apis.getInstrumentByCusip("ERR"));
        mockServer.verify();
    }
}
