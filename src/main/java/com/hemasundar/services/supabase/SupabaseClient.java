package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.config.properties.SupabaseConfig;
import lombok.Getter;
import lombok.extern.log4j.Log4j2;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URI;

/**
 * Core HTTP client for interacting with Supabase PostgREST endpoints using Spring {@link RestClient}.
 * Handles authentication headers, base URL normalization, and provides a pre-configured {@link ObjectMapper}.
 */
@Log4j2
@Component
public class SupabaseClient {

    /**
     * Immutable HTTP response carrier returned by {@link SupabaseClient} operations.
     *
     * @param statusCode HTTP status code
     * @param body       response body text (never {@code null} when normalized by callers)
     */
    public record SupabaseResponse(int statusCode, String body) {
    }

    private final String projectUrl;
    private final RestClient restClient;
    @Getter
    private final ObjectMapper objectMapper;

    /**
     * Initializes the Supabase client with default {@link JdkClientHttpRequestFactory} transport.
     *
     * @param supabaseConfig Supabase connection configuration
     */
    @Autowired
    public SupabaseClient(SupabaseConfig supabaseConfig) {
        this(supabaseConfig, RestClient.builder().requestFactory(new JdkClientHttpRequestFactory()));
    }

    SupabaseClient(SupabaseConfig supabaseConfig, RestClient.Builder restClientBuilder) {
        String url = supabaseConfig.getUrl();
        String key = supabaseConfig.getServiceRoleKey();

        if (StringUtils.isBlank(url)) {
            log.warn("Supabase project URL is null or empty. Supabase features may be disabled.");
        }
        if (StringUtils.isBlank(key)) {
            log.warn("Supabase API key is null or empty. Supabase features may be disabled.");
        }

        this.projectUrl = (url != null && url.endsWith("/")) ? url.substring(0, url.length() - 1) : url;
        this.objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        this.restClient = restClientBuilder
                .defaultHeader("apikey", StringUtils.defaultString(key))
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + StringUtils.defaultString(key))
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> {})
                .build();

        log.info("Supabase Client initialized for project: {}", this.projectUrl);
    }

    /**
     * Executes a {@code GET} request against the given Supabase endpoint path.
     *
     * @param path PostgREST path and query string (e.g., {@code /rest/v1/iv_data?select=*})
     * @return {@link SupabaseResponse} containing status code and response body
     */
    public SupabaseResponse get(String path) {
        return execute(HttpMethod.GET, path, null, null);
    }

    /**
     * Executes a {@code POST} request against the given Supabase endpoint path.
     *
     * @param path         PostgREST path and query string
     * @param preferHeader optional PostgREST {@code Prefer} header value
     * @param jsonBody     serialized JSON request body
     * @return {@link SupabaseResponse} containing status code and response body
     */
    public SupabaseResponse post(String path, String preferHeader, String jsonBody) {
        return execute(HttpMethod.POST, path, preferHeader, jsonBody);
    }

    /**
     * Executes a {@code PATCH} request against the given Supabase endpoint path.
     *
     * @param path         PostgREST path and filter query string
     * @param preferHeader optional PostgREST {@code Prefer} header value
     * @param jsonBody     serialized JSON request body
     * @return {@link SupabaseResponse} containing status code and response body
     */
    public SupabaseResponse patch(String path, String preferHeader, String jsonBody) {
        return execute(HttpMethod.PATCH, path, preferHeader, jsonBody);
    }

    /**
     * Executes a {@code DELETE} request against the given Supabase endpoint path.
     *
     * @param path PostgREST path and filter query string
     * @return {@link SupabaseResponse} containing status code and response body
     */
    public SupabaseResponse delete(String path) {
        return execute(HttpMethod.DELETE, path, null, null);
    }

    /**
     * Constructs a full URL for an endpoint path.
     *
     * @param path endpoint path (e.g., {@code /rest/v1/iv_data})
     * @return full URL
     */
    public String getUrl(String path) {
        return projectUrl + path;
    }

    /**
     * Tests connectivity to Supabase by executing a lightweight {@code GET} query.
     *
     * @return {@code true} if Supabase responds with HTTP 200
     * @throws IOException if the transport request fails
     */
    public boolean testConnection() throws IOException {
        try {
            SupabaseResponse response = get("/rest/v1/iv_data?select=id&limit=1");
            if (response.statusCode() == 200) {
                log.info("Supabase connection test successful");
                return true;
            }
            log.error("Supabase connection test failed: HTTP {} - {}", response.statusCode(), response.body());
            return false;
        } catch (Exception e) {
            log.error("Supabase connection test failed with exception: {}", e.getMessage());
            throw new IOException("Failed to connect to Supabase: " + e.getMessage(), e);
        }
    }

    private SupabaseResponse execute(HttpMethod method, String path, String preferHeader, String jsonBody) {
        String targetUrl = path.startsWith("http") ? path : getUrl(path);
        RestClient.RequestBodySpec spec = restClient.method(method).uri(URI.create(targetUrl));
        if (StringUtils.isNotBlank(preferHeader)) {
            spec = spec.header("Prefer", preferHeader);
        }
        if (jsonBody != null) {
            spec = spec.body(jsonBody);
        }
        ResponseEntity<String> entity = spec.retrieve().toEntity(String.class);
        return new SupabaseResponse(entity.getStatusCode().value(), StringUtils.defaultString(entity.getBody()));
    }
}
