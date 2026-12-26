package com.hemasundar.api;

import com.hemasundar.dto.ExpectedMoveSnapshotDto;
import com.hemasundar.dto.SecuritiesDataRequest;
import com.hemasundar.dto.SecuritiesGroupDto;
import com.hemasundar.services.supabase.ExpectedMoveRepository;
import com.hemasundar.services.supabase.SecurityIndicatorsRepository;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.ScreeningResult;
import com.hemasundar.utils.SecuritiesResolver;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * REST controller for securities map lookups, securities group blocks,
 * filter configurations, and precalculated indicator data from Supabase.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class SecuritiesController {

    private static final String CACHE_CONTROL_NO_STORE = "no-cache, no-store, must-revalidate";
    private static final Pattern VALID_SYMBOL_PATTERN = Pattern.compile("^[A-Za-z0-9.\\-^]{1,15}$");

    private final SecuritiesResolver securitiesResolver;
    private final SecurityIndicatorsRepository securityIndicatorsRepository;
    private final ExpectedMoveRepository expectedMoveRepository;

    /**
     * Convenience constructor when Supabase repositories are not required (e.g. unit tests).
     *
     * @param securitiesResolver securities list and config resolver
     */
    public SecuritiesController(SecuritiesResolver securitiesResolver) {
        this(securitiesResolver, null, null);
    }

    /**
     * Returns a map of securities file keys to their respective lists of ticker symbols.
     *
     * @return map of securities group keys to symbol lists
     * @throws IOException if loading static YAML securities files fails
     */
    @GetMapping("/securities")
    public ResponseEntity<Map<String, List<String>>> getSecuritiesMaps() throws IOException {
        try {
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-cache, no-store, must-revalidate")
                    .body(securitiesResolver.loadSecuritiesMaps());
        } catch (IOException e) {
            throw new IOException("Failed to load securities map: " + e.getMessage(), e);
        }
    }

    /**
     * Returns the dynamically discovered list of securities file groups under {@code securities/}.
     *
     * @return sorted list of {@link SecuritiesGroupDto} entries
     * @throws IOException if classpath scanning fails
     */
    @GetMapping("/securities/groups")
    public ResponseEntity<List<SecuritiesGroupDto>> getSecuritiesGroups() throws IOException {
        List<SecuritiesGroupDto> groups = securitiesResolver.loadSecuritiesGroups();
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(groups);
    }

    /**
     * Returns the securities filter configuration from {@code securities-filters.yml}.
     *
     * @return master {@link SecuritiesFilterConfig} whitelist
     * @throws IOException if reading the configuration file fails
     */
    @GetMapping("/securities/filter-config")
    public ResponseEntity<SecuritiesFilterConfig> getSecuritiesFilterConfig() throws IOException {
        SecuritiesFilterConfig config = securitiesResolver.loadSecuritiesFiltersConfig();
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(config);
    }

    /**
     * Fetches saved technical indicators for the requested symbols from Supabase and enriches
     * each result with the latest Expected Move snapshot timestamp when available.
     *
     * @param request request containing ticker symbols to retrieve
     * @return map from uppercase symbol to {@link ScreeningResult}
     * @throws IOException if Supabase query fails
     */
    @PostMapping("/securities/data")
    public ResponseEntity<Map<String, ScreeningResult>> getSecuritiesData(
            @Valid @RequestBody(required = false) SecuritiesDataRequest request) throws IOException {
        if (request == null || CollectionUtils.isEmpty(request.getSymbols())) {
            return ResponseEntity.ok(Collections.emptyMap());
        }
        Map<String, ScreeningResult> results = securityIndicatorsRepository.getSecurityIndicatorsForSymbols(request.getSymbols());
        if (MapUtils.isNotEmpty(results) && expectedMoveRepository != null) {
            try {
                Map<String, String> emTimestamps = expectedMoveRepository.getExpectedMoveUpdatedAtForSymbols(results.keySet());
                if (MapUtils.isNotEmpty(emTimestamps)) {
                    results.forEach((sym, result) -> {
                        if (result != null) {
                            result.setExpectedMoveUpdatedAt(emTimestamps.get(sym.toUpperCase()));
                        }
                    });
                }
            } catch (Exception e) {
                log.warn("Failed to enrich securities data with Expected Move availability: {}", e.getMessage());
            }
        }
        return ResponseEntity.ok()
                .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                .body(results);
    }

    /**
     * Fetches the pre-calculated multi-expiry Expected Move snapshot for a single ticker
     * directly from Supabase {@code latest_expected_moves} (zero on-demand market data calls).
     *
     * @param symbol ticker symbol
     * @return HTTP 200 with {@link ExpectedMoveSnapshotDto} or HTTP 404 when no snapshot exists
     * @throws IOException if querying Supabase fails
     */
    @GetMapping("/securities/{symbol}/expected-moves")
    public ResponseEntity<?> getExpectedMoves(@PathVariable String symbol) throws IOException {
        if (StringUtils.isBlank(symbol) || !VALID_SYMBOL_PATTERN.matcher(symbol.trim()).matches()) {
            throw new IllegalArgumentException("Invalid ticker symbol");
        }
        String normSym = symbol.trim().toUpperCase();
        Optional<ExpectedMoveSnapshotDto> snapshot = expectedMoveRepository.getExpectedMoveSnapshot(normSym);
        if (snapshot.isEmpty()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                    .body(Map.of("error", "No Expected Move snapshot available for " + normSym));
        }
        return ResponseEntity.ok()
                .header("Cache-Control", CACHE_CONTROL_NO_STORE)
                .body(snapshot.get());
    }
}
