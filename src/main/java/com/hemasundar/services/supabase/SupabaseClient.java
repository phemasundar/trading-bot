package com.hemasundar.services.supabase;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hemasundar.config.properties.SupabaseConfig;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Core HTTP client for interacting with Supabase PostgREST endpoints using Spring {@link RestClient}.
 * Handles authentication headers, base URL normalization, and provides a pre-configured {@link ObjectMapper}.
 */
@Slf4j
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

    /**
     * Maps a PostgREST JSON object row to a domain DTO.
     *
     * @param <T> target DTO type
     */
    @FunctionalInterface
    public interface RowMapper<T> {
        /**
         * Deserializes a single JSON node row into {@code T}.
         *
         * @param mapper client {@link ObjectMapper}
         * @param node   JSON row object
         * @return parsed DTO
         * @throws IOException if parsing fails
         */
        T map(ObjectMapper mapper, JsonNode node) throws IOException;
    }

    /**
     * Checked-IO callback used for insert fallback operations when an HTTP {@code PATCH} matches zero rows.
     */
    @FunctionalInterface
    public interface IORunnable {
        /**
         * Executes an operation that may throw {@link IOException}.
         *
         * @throws IOException on persistence failure
         */
        void run() throws IOException;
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
     * Returns whether a non-blank Supabase project URL is configured.
     *
     * @return {@code true} if remote Supabase REST calls are enabled
     */
    public boolean isConfigured() {
        return StringUtils.isNotBlank(projectUrl);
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

    /**
     * Queries a PostgREST collection endpoint and maps every returned JSON element via {@code rowMapper}.
     *
     * @param client      active {@link SupabaseClient}
     * @param path        PostgREST path and query string
     * @param entityLabel label used in diagnostic error messages
     * @param rowMapper   mapper transforming each JSON element into {@code T}
     * @param <T>         target DTO type
     * @return list of parsed records, or an empty list if none are present
     * @throws IOException if the HTTP call fails, returns a non-200 status, or parsing fails
     */
    public static <T> List<T> getList(
            SupabaseClient client, String path, String entityLabel, RowMapper<T> rowMapper) throws IOException {
        try {
            SupabaseResponse response = client.get(path);
            int statusCode = response.statusCode();
            if (statusCode != 200) {
                throw new IOException(String.format("Failed to retrieve %s: %d. Body: %s",
                        entityLabel, statusCode, StringUtils.defaultString(response.body())));
            }
            String body = StringUtils.defaultString(response.body());
            if (StringUtils.isEmpty(body) || "[]".equals(body)) {
                return Collections.emptyList();
            }
            ObjectMapper mapper = client.getObjectMapper();
            JsonNode arrayNode = mapper.readTree(body);
            List<T> results = new ArrayList<>();
            for (JsonNode node : arrayNode) {
                results.add(rowMapper.map(mapper, node));
            }
            return results;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to retrieve " + entityLabel + ": " + e.getMessage(), e);
        }
    }

    /**
     * Serializes {@code payloadNode} and performs a PostgREST {@code POST} validating HTTP 200/201.
     *
     * @param client       active {@link SupabaseClient}
     * @param path         PostgREST table or upsert endpoint
     * @param preferHeader optional PostgREST {@code Prefer} header
     * @param payloadNode  JSON payload tree
     * @param actionLabel  operation label for error context
     * @throws IOException if serialization fails or PostgREST rejects the request
     */
    public static void postJson(
            SupabaseClient client, String path, String preferHeader, JsonNode payloadNode, String actionLabel)
            throws IOException {
        try {
            String payload = client.getObjectMapper().writeValueAsString(payloadNode);
            SupabaseResponse response = client.post(path, preferHeader, payload);
            int statusCode = response.statusCode();
            if (statusCode != 200 && statusCode != 201) {
                throw new IOException(String.format("Failed to %s: %d. Body: %s",
                        actionLabel, statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to " + actionLabel + ": " + e.getMessage(), e);
        }
    }

    /**
     * Patches a PostgREST row by {@code id} with {@code Prefer: return=representation}, invoking
     * {@code insertFallback} if PostgREST returns an empty JSON array {@code []}.
     *
     * @param client         active {@link SupabaseClient}
     * @param tablePath      base table path (e.g. {@code /rest/v1/custom_execution_results})
     * @param id             primary key to patch
     * @param payloadNode    JSON payload tree
     * @param entityLabel    entity label for logs and error context
     * @param insertFallback insert operation executed if the row is absent
     * @return {@code true} if an existing row was updated, {@code false} if {@code insertFallback} ran
     * @throws IOException if serialization or the HTTP request fails
     */
    public static boolean patchByIdOrInsert(
            SupabaseClient client,
            String tablePath,
            Long id,
            JsonNode payloadNode,
            String entityLabel,
            IORunnable insertFallback) throws IOException {
        try {
            String payload = client.getObjectMapper().writeValueAsString(payloadNode);
            SupabaseResponse response = client.patch(tablePath + "?id=eq." + id, "return=representation", payload);
            int statusCode = response.statusCode();
            if (statusCode != 200 && statusCode != 204) {
                throw new IOException(String.format("Failed to update %s id=%d: %d. Body: %s",
                        entityLabel, id, statusCode, StringUtils.defaultString(response.body())));
            }
            String responseBody = StringUtils.defaultString(response.body());
            if (responseBody.startsWith("[") && "[]".equals(responseBody.trim())) {
                log.warn("{} id={} not found for update, falling back to insert", entityLabel, id);
                insertFallback.run();
                return false;
            }
            return true;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to update " + entityLabel + ": " + e.getMessage(), e);
        }
    }

    /**
     * Deletes a PostgREST row by primary key {@code id}, throwing {@link IOException} on non-200/204 status.
     *
     * @param client      active {@link SupabaseClient}
     * @param tablePath   base table path
     * @param id          primary key string
     * @param entityLabel entity label for error context
     * @throws IOException if the HTTP call fails or returns an error status
     */
    public static void deleteById(SupabaseClient client, String tablePath, String id, String entityLabel) throws IOException {
        try {
            SupabaseResponse response = client.delete(tablePath + "?id=eq." + id);
            int statusCode = response.statusCode();
            if (statusCode != 200 && statusCode != 204) {
                throw new IOException(String.format("Failed to delete %s id=%s: %d. Body: %s",
                        entityLabel, id, statusCode, StringUtils.defaultString(response.body())));
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to delete " + entityLabel + ": " + e.getMessage(), e);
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
