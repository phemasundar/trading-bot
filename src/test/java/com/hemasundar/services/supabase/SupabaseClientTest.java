package com.hemasundar.services.supabase;

import com.hemasundar.config.properties.SupabaseConfig;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testng.Assert;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class SupabaseClientTest {

    @Mock
    private SupabaseConfig supabaseConfig;

    private RestClient.Builder restClientBuilder;
    private MockRestServiceServer mockServer;
    private SupabaseClient supabaseClient;

    @BeforeMethod
    public void setup() {
        MockitoAnnotations.openMocks(this);
        when(supabaseConfig.getUrl()).thenReturn("https://test.supabase.co/");
        when(supabaseConfig.getServiceRoleKey()).thenReturn("test-key");

        restClientBuilder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        supabaseClient = new SupabaseClient(supabaseConfig, restClientBuilder);
    }

    @Test
    public void testConstructor_UrlSanitization() {
        Assert.assertEquals(supabaseClient.getUrl("/abc"), "https://test.supabase.co/abc");

        when(supabaseConfig.getUrl()).thenReturn("https://test.supabase.co");
        SupabaseClient client2 = new SupabaseClient(supabaseConfig, RestClient.builder());
        Assert.assertEquals(client2.getUrl("/abc"), "https://test.supabase.co/abc");
    }

    @Test
    public void testPostAndPatchHeaders() {
        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/items"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("apikey", "test-key"))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(header("Prefer", "return=minimal"))
                .andRespond(withStatus(HttpStatus.CREATED).body(""));

        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/items?id=eq.1"))
                .andExpect(method(HttpMethod.PATCH))
                .andExpect(header("Prefer", "return=representation"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        SupabaseClient.SupabaseResponse postResp = supabaseClient.post("/rest/v1/items", "return=minimal", "{}");
        SupabaseClient.SupabaseResponse patchResp = supabaseClient.patch("/rest/v1/items?id=eq.1", "return=representation", "{}");

        Assert.assertEquals(postResp.statusCode(), 201);
        Assert.assertEquals(patchResp.statusCode(), 200);
        Assert.assertEquals(patchResp.body(), "[]");
        mockServer.verify();
    }

    @Test
    public void testDeleteRequest() {
        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/items?id=eq.1"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withNoContent());

        SupabaseClient.SupabaseResponse resp = supabaseClient.delete("/rest/v1/items?id=eq.1");
        Assert.assertEquals(resp.statusCode(), 204);
        mockServer.verify();
    }

    @Test
    public void testTestConnection_Success() throws IOException {
        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/iv_data?select=id&limit=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        Assert.assertTrue(supabaseClient.testConnection());
        mockServer.verify();
    }

    @Test
    public void testTestConnection_Failure() throws IOException {
        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/iv_data?select=id&limit=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).body("not found"));

        Assert.assertFalse(supabaseClient.testConnection());
        mockServer.verify();
    }

    @Test(expectedExceptions = IOException.class)
    public void testTestConnection_Exception() throws IOException {
        mockServer.expect(requestTo("https://test.supabase.co/rest/v1/iv_data?select=id&limit=1"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(req -> {
                    throw new RuntimeException("Network error");
                });

        supabaseClient.testConnection();
    }

    @Test
    public void testGetObjectMapper() {
        Assert.assertNotNull(supabaseClient.getObjectMapper());
    }

    private static org.springframework.test.web.client.response.DefaultResponseCreator withNoContent() {
        return withStatus(HttpStatus.NO_CONTENT);
    }
}
