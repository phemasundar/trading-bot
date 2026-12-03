package com.hemasundar.api;

import com.hemasundar.dto.SecuritiesDataRequest;
import com.hemasundar.dto.SecuritiesGroupDto;
import com.hemasundar.services.SupabaseService;
import com.hemasundar.technical.SecuritiesFilterConfig;
import com.hemasundar.technical.TechnicalScreener.ScreeningResult;
import com.hemasundar.utils.SecuritiesResolver;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * REST controller for securities map lookups, securities group blocks,
 * filter configurations, and precalculated indicator data from Supabase.
 */
@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor(onConstructor_ = @Autowired)
public class SecuritiesController {

    private final SecuritiesResolver securitiesResolver;
    private final SupabaseService supabaseService;

    /**
     * Convenience constructor when {@link SupabaseService} is not required (e.g. unit tests).
     *
     * @param securitiesResolver securities list and config resolver
     */
    public SecuritiesController(SecuritiesResolver securitiesResolver) {
        this(securitiesResolver, null);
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
     * Fetches saved technical indicators for the requested symbols from Supabase.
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
        Map<String, ScreeningResult> results = supabaseService.getSecurityIndicatorsForSymbols(request.getSymbols());
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(results);
    }
}
