package com.hemasundar.utils;

import com.hemasundar.config.properties.SchwabConfig;
import com.hemasundar.pojos.RefreshToken;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.io.InputStream;
import java.util.Scanner;

/**
 * Interactive utility to generate a new Schwab OAuth refresh token via authorization code exchange.
 * Run via {@code ScheduledJobRunner} with {@code --app.job.name=GENERATE_TOKEN}.
 */
@Slf4j
@Component
public class SchwabTokenGenerator {

    private static final String REDIRECT_URI = "https://127.0.0.1";
    private static final String OAUTH_TOKEN_URL = "https://api.schwabapi.com/v1/oauth/token";

    private final SchwabConfig schwabConfig;
    private final RestClient restClient;

    /**
     * Initializes the interactive token generator with default HTTP client configuration.
     *
     * @param schwabConfig Schwab application credentials
     */
    @Autowired
    public SchwabTokenGenerator(SchwabConfig schwabConfig) {
        this(schwabConfig, RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    /**
     * Package-private constructor allowing a custom {@link RestClient.Builder} (used by tests); HTTP error statuses are not thrown.
     */
    SchwabTokenGenerator(SchwabConfig schwabConfig, RestClient.Builder restClientBuilder) {
        this.schwabConfig = schwabConfig;
        this.restClient = restClientBuilder
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();
    }

    /**
     * Launches an interactive stdin prompt guiding the operator through Schwab OAuth
     * browser authorization and exchanges the pasted redirect code for a refresh token.
     */
    public void runInteractiveGenerator() {
        runInteractiveGenerator(System.in);
    }

    /**
     * Executes the interactive OAuth authorization code exchange reading the redirect URL from {@code inputStream}.
     *
     * @param inputStream stream supplying the pasted browser redirect URL
     */
    public void runInteractiveGenerator(InputStream inputStream) {
        try (Scanner scanner = new Scanner(inputStream)) {
            System.out.println(
                    "1. Log in via your browser. \nhttps://api.schwabapi.com/v1/oauth/authorize?client_id="
                            + schwabConfig.getAppKey()
                            + "&redirect_uri=" + REDIRECT_URI);
            System.out.println(
                    "2. Copy the FULL URL of the page you are redirected to (the one starting with https://127.0.0.1).");
            System.out.print("Paste the full URL here: ");
            String fullUrl = scanner.nextLine();

            String code = fullUrl.split("code=")[1].split("&")[0].replace("%40", "@");
            System.out.println("Extracted Code: " + code);
            System.out.println("Exchanging... (9-second timer active)");

            MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
            formData.add("grant_type", "authorization_code");
            formData.add("code", code);
            formData.add("redirect_uri", REDIRECT_URI);

            ResponseEntity<String> response = restClient.post()
                    .uri(OAUTH_TOKEN_URL)
                    .headers(headers -> headers.setBasicAuth(schwabConfig.getAppKey(), schwabConfig.getAppSecret()))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formData)
                    .retrieve()
                    .toEntity(String.class);

            String body = StringUtils.defaultString(response.getBody());
            System.out.println("Response Code: " + response.getStatusCode().value());
            System.out.println("Response Body: \n" + body);
            RefreshToken refreshToken = JavaUtils.convertJsonToPojo(body, RefreshToken.class);
            System.out.println("Refresh Token: " + refreshToken.getRefresh_token());
        }
    }
}
