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

import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Spring-managed access token provider for the Schwab API using {@link RestClient}.
 * Handles OAuth token refresh with thread-safe in-memory caching.
 */
@Slf4j
@Component
public class TokenProvider {

    private static final String OAUTH_TOKEN_URL = "https://api.schwabapi.com/v1/oauth/token";

    private final SchwabConfig schwabConfig;
    private final RestClient restClient;
    private final AtomicReference<TokenData> tokenReference = new AtomicReference<>();

    /**
     * Initializes the token provider with default {@link JdkClientHttpRequestFactory} transport.
     *
     * @param schwabConfig Schwab OAuth client credentials and refresh token configuration
     */
    @Autowired
    public TokenProvider(SchwabConfig schwabConfig) {
        this(schwabConfig, RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    /**
     * Package-private constructor allowing a custom {@link RestClient.Builder} (used by tests); HTTP error statuses are not thrown.
     */
    TokenProvider(SchwabConfig schwabConfig, RestClient.Builder restClientBuilder) {
        this.schwabConfig = schwabConfig;
        this.restClient = restClientBuilder
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();
    }

    /**
     * Returns a valid Schwab API access token, performing double-checked synchronized
     * refresh via the OAuth endpoint whenever no token is cached or the current token
     * is within 30 seconds of expiration.
     *
     * @return valid bearer access token string
     */
    public String getAccessToken() {
        TokenData current = tokenReference.get();

        if (current == null || current.isExpired()) {
            synchronized (this) {
                current = tokenReference.get();
                if (current == null || current.isExpired()) {
                    current = refreshFromApi();
                    tokenReference.set(current);
                }
            }
        }
        return current.accessToken();
    }

    /**
     * Exchanges the configured refresh token for a new access token at the Schwab OAuth endpoint; expiry is set 300 seconds before the server-reported lifetime.
     *
     * @return new token data
     * @throws RuntimeException if the endpoint returns a non-200 status
     */
    private TokenData refreshFromApi() {
        log.info("Refreshing access token...");
        MultiValueMap<String, String> formData = new LinkedMultiValueMap<>();
        formData.add("grant_type", "refresh_token");
        formData.add("refresh_token", schwabConfig.getRefreshToken());

        ResponseEntity<String> response = restClient.post()
                .uri(OAUTH_TOKEN_URL)
                .headers(headers -> headers.setBasicAuth(schwabConfig.getAppKey(), schwabConfig.getAppSecret()))
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(formData)
                .retrieve()
                .toEntity(String.class);

        String body = StringUtils.defaultString(response.getBody());
        if (response.getStatusCode().value() != 200) {
            throw new RuntimeException("Error fetching Access token: " + response.getStatusCode() + "\n" + body);
        }
        log.info("Refresh token API successful");

        RefreshToken refreshToken = JavaUtils.convertJsonToPojo(body, RefreshToken.class);
        int newExpiresIn = refreshToken.getExpires_in() - 300;
        Instant newExpiry = Instant.now().plusSeconds(newExpiresIn);

        return new TokenData(refreshToken.getAccess_token(), newExpiry);
    }

    /**
     * Immutable carrier for cached bearer token data and its expiration instant.
     *
     * @param accessToken OAuth bearer access token
     * @param expiryTime  expiration timestamp computed with a safety margin
     */
    public record TokenData(String accessToken, Instant expiryTime) {

        /**
         * Returns {@code true} if the token has expired or will expire within 30 seconds.
         *
         * @return {@code true} when a token refresh is needed
         */
        public boolean isExpired() {
            return Instant.now().plusSeconds(30).isAfter(expiryTime);
        }
    }
}
