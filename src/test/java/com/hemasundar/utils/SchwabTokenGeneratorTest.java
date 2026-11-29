package com.hemasundar.utils;

import com.hemasundar.config.properties.SchwabConfig;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class SchwabTokenGeneratorTest {

    @Test
    public void testGeneratorInitialization() {
        SchwabConfig config = new SchwabConfig();
        config.setAppKey("test-key");
        config.setAppSecret("test-secret");

        SchwabTokenGenerator generator = new SchwabTokenGenerator(config);
        Assert.assertNotNull(generator);
    }

    @Test
    public void testRunInteractiveGenerator_ExchangesAuthorizationCode() {
        SchwabConfig config = new SchwabConfig();
        config.setAppKey("test-key");
        config.setAppSecret("test-secret");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        mockServer.expect(requestTo("https://api.schwabapi.com/v1/oauth/token"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", containsString("Basic ")))
                .andExpect(content().string(containsString("grant_type=authorization_code")))
                .andExpect(content().string(containsString("code=auth123%40")))
                .andRespond(withSuccess(
                        "{\"access_token\": \"acc\", \"refresh_token\": \"ref\", \"expires_in\": 1800}",
                        MediaType.APPLICATION_JSON));

        SchwabTokenGenerator generator = new SchwabTokenGenerator(config, builder);
        String redirectInput = "https://127.0.0.1/?code=auth123%40&session=xyz\n";
        generator.runInteractiveGenerator(new ByteArrayInputStream(redirectInput.getBytes(StandardCharsets.UTF_8)));

        mockServer.verify();
    }
}
