package com.hemasundar.utils;

import com.hemasundar.config.properties.SchwabConfig;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.Instant;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotEquals;
import static org.testng.Assert.assertNotNull;

public class TokenProviderTest {

    private SchwabConfig mockConfig;
    private MockRestServiceServer mockServer;
    private TokenProvider tokenProvider;

    @BeforeMethod
    public void setUp() {
        mockConfig = mock(SchwabConfig.class);
        when(mockConfig.getAppKey()).thenReturn("test-app-key");
        when(mockConfig.getAppSecret()).thenReturn("test-secret");
        when(mockConfig.getRefreshToken()).thenReturn("test-refresh-token");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        tokenProvider = new TokenProvider(mockConfig, builder);
    }

    @Test
    public void testGetAccessToken_Refresh_Success() {
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", containsString("Basic ")))
                .andExpect(content().string(containsString("grant_type=refresh_token")))
                .andRespond(withSuccess("{\"access_token\": \"new-token\", \"expires_in\": 3600}", MediaType.APPLICATION_JSON));

        String token = tokenProvider.getAccessToken();
        assertEquals(token, "new-token");
        mockServer.verify();
    }

    @Test(expectedExceptions = RuntimeException.class)
    public void testGetAccessToken_Refresh_Failure() {
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("Invalid credentials"));

        tokenProvider.getAccessToken();
    }

    @Test
    public void testGetAccessToken_CacheHit() {
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\": \"new-token\", \"expires_in\": 3600}", MediaType.APPLICATION_JSON));

        String token1 = tokenProvider.getAccessToken();
        assertEquals(token1, "new-token");

        String token2 = tokenProvider.getAccessToken();
        assertEquals(token2, "new-token");

        mockServer.verify();
    }

    @Test
    public void testClearToken() {
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\": \"token-1\", \"expires_in\": 3600}", MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"access_token\": \"token-2\", \"expires_in\": 3600}", MediaType.APPLICATION_JSON));

        assertEquals(tokenProvider.getAccessToken(), "token-1");
        tokenProvider.clearToken();
        assertEquals(tokenProvider.getAccessToken(), "token-2");

        mockServer.verify();
    }

    @Test
    public void testTokenDataRecord() {
        Instant now = Instant.now();
        TokenProvider.TokenData data1 = new TokenProvider.TokenData("token", now);
        TokenProvider.TokenData data2 = new TokenProvider.TokenData("token", now);
        TokenProvider.TokenData data3 = new TokenProvider.TokenData("token-diff", now);

        assertEquals(data1.accessToken(), "token");
        assertEquals(data1.expiryTime(), now);
        assertEquals(data1, data2);
        assertNotEquals(data1, data3);
        assertEquals(data1.hashCode(), data2.hashCode());
        assertNotNull(data1.toString());
    }
}
