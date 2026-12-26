package com.hemasundar.config;

import com.auth0.jwk.Jwk;
import com.auth0.jwk.JwkProvider;
import com.auth0.jwk.JwkProviderBuilder;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.exceptions.JWTVerificationException;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.hemasundar.config.properties.SecurityConfig;
import com.hemasundar.config.properties.SupabaseConfig;
import org.apache.commons.lang3.StringUtils;
import jakarta.annotation.PostConstruct;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.security.interfaces.ECPublicKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Servlet filter that protects all /api/* endpoints using Supabase-issued JWTs.
 *
 * <p>Verification uses the Supabase JWKS endpoint so no shared secret needs
 * to be managed. The public keys are cached for 24 hours with rate-limiting.
 *
 * <p>Local dev bypass: when {@code supabase.url} is not set, all requests
 * pass through without authentication.
 */
@Slf4j
@Component
@Order(1)
public class BearerTokenFilter implements Filter {

    /** Paths exempt from authentication — must be accessible before login. */
    private static final Set<String> PUBLIC_PATHS = Set.of("/api/auth/config");

    private final SupabaseConfig supabaseConfig;
    private final SecurityConfig securityConfig;
    private final boolean isProduction;
    private final RolesConfigLoader rolesConfigLoader;

    /** Lazily initialized — null when supabase.url is not configured (local dev). */
    private JwkProvider jwkProvider;

    /** POST paths that mutate state — blocked for READONLY users. */
    private static final Set<String> WRITE_PATHS = Set.of(
            "/api/execute", "/api/execute/custom", "/api/execute/custom/batch",
            "/api/execute/custom-screener", "/api/execute/custom-screener/batch",
            "/api/earnings-calendar/refresh",
            "/api/cancel", "/api/clear-errors", "/api/filter-logs/clear"
    );

    /**
     * Creates the filter, deriving production mode from the active Spring profiles.
     *
     * @param env                Spring environment used to detect the {@code production} profile
     * @param supabaseConfig     Supabase settings (JWKS URL source)
     * @param securityConfig     allowed and read-only email configuration
     * @param rolesConfigLoader  per-role viewable screen configuration
     */
    public BearerTokenFilter(Environment env, SupabaseConfig supabaseConfig, 
                             SecurityConfig securityConfig, RolesConfigLoader rolesConfigLoader) {
        this.isProduction = Arrays.asList(env.getActiveProfiles()).contains("production");
        this.supabaseConfig = supabaseConfig;
        this.securityConfig = securityConfig;
        this.rolesConfigLoader = rolesConfigLoader;
    }

    /** Allows test code to inject a mock JwkProvider without network access. */
    void setJwkProvider(JwkProvider jwkProvider) {
        this.jwkProvider = jwkProvider;
    }

    /**
     * Builds a cached, rate-limited JWKS provider from the configured Supabase URL at startup.
     * Does nothing when the URL is blank; initialization errors are logged and leave JWT verification failing.
     */
    @PostConstruct
    public void initJwkProvider() {
        String supabaseUrl = supabaseConfig.getUrl();
        if (StringUtils.isNotBlank(supabaseUrl)) {
            try {
                String baseUrl  = supabaseUrl.endsWith("/") ? supabaseUrl.substring(0, supabaseUrl.length() - 1) : supabaseUrl;
                String jwksUrl  = baseUrl + "/auth/v1/.well-known/jwks.json";
                this.jwkProvider = new JwkProviderBuilder(URI.create(jwksUrl).toURL())
                        .cached(10, 24, TimeUnit.HOURS)
                        .rateLimited(10, 1, TimeUnit.MINUTES)
                        .build();
                log.info("JWKS-based JWT verification configured: {}", jwksUrl);
            } catch (Exception e) {
                log.error("Failed to initialize JWKS provider. JWT verification will fail.", e);
            }
        }
    }

    @Override
    public void doFilter(ServletRequest servletRequest, ServletResponse servletResponse,
            FilterChain chain) throws IOException, ServletException {

        HttpServletRequest  request  = (HttpServletRequest)  servletRequest;
        HttpServletResponse response = (HttpServletResponse) servletResponse;
        response.setHeader("Content-Security-Policy",
                "script-src 'self' https://cdn.jsdelivr.net; object-src 'none'; base-uri 'self'; frame-ancestors 'none'");
        String path = request.getRequestURI();

        // Non-API routes — static files, login page, etc.
        if (!path.startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }

        // Public API paths that must work before login
        if (PUBLIC_PATHS.contains(path)) {
            chain.doFilter(request, response);
            return;
        }

        // No JWKS provider — local dev bypass or misconfigured production
        if (jwkProvider == null) {
            if (isProduction) {
                log.error("JWKS provider not configured in production! Ensure SUPABASE_URL is set.");
                sendError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "Authentication is not configured on the server.");
                return;
            }
            log.debug("No JWKS provider — bypassing auth for local dev on: {}", path);
            chain.doFilter(request, response);
            return;
        }

        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            sendError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Missing or invalid Authorization header.");
            return;
        }

        String token = authHeader.substring(7).trim();

        // [DEBUG] Check token structure since we are getting "> 3 parts" errors
        long dotCount = token.chars().filter(ch -> ch == '.').count();
        log.debug("[DEBUG] Received Token Length: {}, Dot count: {}", token.length(), dotCount);

        try {
            DecodedJWT decoded  = JWT.decode(token);
            Jwk        jwk      = jwkProvider.get(decoded.getKeyId());
            Algorithm  algorithm = resolveAlgorithm(jwk);

            JWT.require(algorithm).acceptLeeway(10).build().verify(token);

            // Email allowlist — optional gate for invite-only access
            String email = decoded.getClaim("email").asString();
            Set<String> authorizedEmails = getAllAuthorizedEmails();
            if (!authorizedEmails.isEmpty()) {
                if (email == null || !authorizedEmails.contains(email.toLowerCase())) {
                    log.debug("[AUTH ERROR] Email '{}' not in allowlist — denying {}", email, path);
                    sendError(response, HttpServletResponse.SC_FORBIDDEN,
                            "User not authorized. Contact the administrator.");
                    return;
                }
            }

            // Resolve user role and set as request attribute
            UserRole role = resolveRole(email);
            request.setAttribute("userRole", role.name());

            // Block write endpoints for read-only users
            if (role == UserRole.READONLY && isWriteEndpoint(request)) {
                log.debug("[AUTH DENIED] Read-only user '{}' blocked from write endpoint: {} {}",
                        email, request.getMethod(), path);
                sendError(response, HttpServletResponse.SC_FORBIDDEN,
                        "Read-only access. You cannot perform this action.");
                return;
            }

            log.debug("[AUTH SUCCESS] JWT verified for {} ({}) on {}", email, role, path);
            // Auth passed — let the request continue to the controller/servlet.
            // Any IOException or ServletException thrown by downstream code will
            // propagate through here naturally and be handled by Spring's own
            // error mechanism (NOT logged as an auth error).
            chain.doFilter(request, response);

        } catch (JWTVerificationException e) {
            log.debug("[AUTH ERROR] JWT verification failed for {}: {}", path, e.getMessage());
            sendError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "Invalid or expired token. Please sign in again.");
        } catch (IOException | ServletException e) {
            // These are downstream (business logic) exceptions — re-throw so Spring
            // can handle them via @ExceptionHandler / @ControllerAdvice and return
            // a meaningful HTTP error to the client instead of a misleading 401.
            throw e;
        } catch (Exception e) {
            // Only remaining cases: JWK fetch failures, algorithm resolution errors, etc.
            // These are genuine authentication infrastructure problems.
            log.warn("[AUTH ERROR] JWT infrastructure error for {}: {}", path, e.getMessage(), e);
            sendError(response, HttpServletResponse.SC_UNAUTHORIZED, "Token verification failed.");
        }
    }

    /**
     * Resolves the JWT {@link Algorithm} from a JWK.
     * Supports both ECC P-256 (ES256) and RSA (RS256) keys so the filter
     * works regardless of future Supabase key rotations.
     */
    private Algorithm resolveAlgorithm(Jwk jwk) throws Exception {
        return switch (jwk.getPublicKey().getAlgorithm()) {
            case "EC"  -> Algorithm.ECDSA256((ECPublicKey)  jwk.getPublicKey(), null);
            case "RSA" -> Algorithm.RSA256((RSAPublicKey)   jwk.getPublicKey(), null);
            default    -> throw new IllegalArgumentException(
                    "Unsupported JWK algorithm: " + jwk.getPublicKey().getAlgorithm());
        };
    }

    /**
     * Returns the set of all authorized user emails (allowed emails + readonly emails).
     * If neither is configured, the set is empty (meaning open access).
     */
    private Set<String> getAllAuthorizedEmails() {
        Set<String> allAuthorized = new HashSet<>();
        if (StringUtils.isNotBlank(securityConfig.getAllowedEmails())) {
            Arrays.stream(securityConfig.getAllowedEmails().split(","))
                    .map(String::trim)
                    .map(String::toLowerCase)
                    .filter(s -> !s.isEmpty())
                    .forEach(allAuthorized::add);
        }
        if (StringUtils.isNotBlank(securityConfig.getReadonlyEmails())) {
            Arrays.stream(securityConfig.getReadonlyEmails().split(","))
                    .map(String::trim)
                    .map(String::toLowerCase)
                    .filter(s -> !s.isEmpty())
                    .forEach(allAuthorized::add);
        }
        return allAuthorized;
    }

    /**
     * Resolves the user role based on the readonly email configuration.
     * Emails in the readonly list get READONLY role; all others default to ADMIN.
     */
    private UserRole resolveRole(String email) {
        String readonlyConfig = securityConfig.getReadonlyEmails();
        if (StringUtils.isBlank(readonlyConfig) || StringUtils.isBlank(email)) {
            return UserRole.ADMIN;
        }
        Set<String> readonlyEmails = Arrays.stream(readonlyConfig.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        return readonlyEmails.contains(email.toLowerCase()) ? UserRole.READONLY : UserRole.ADMIN;
    }

    /**
     * Checks if the request targets a state-mutating endpoint.
     * All DELETE requests and specific POST paths are considered write operations.
     */
    private boolean isWriteEndpoint(HttpServletRequest request) {
        String method = request.getMethod();
        if ("DELETE".equalsIgnoreCase(method)) return true;
        return "POST".equalsIgnoreCase(method) && WRITE_PATHS.contains(request.getRequestURI());
    }

    /**
     * Writes a JSON error body ({@code {"error": message}}) with the given HTTP status.
     *
     * @param response the servlet response
     * @param status   HTTP status code
     * @param message  error text (not JSON-escaped)
     * @throws IOException if writing the response fails
     */
    private void sendError(HttpServletResponse response, int status, String message)
            throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\": \"" + message + "\"}");
    }
}
