package com.hemasundar.utils;

import com.hemasundar.dto.SecuritiesGroupDto;
import com.hemasundar.pojos.Securities;
import com.hemasundar.technical.SecuritiesFilterConfig;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Loads static and dynamically discovered securities lists from YAML files
 * in the {@code securities/} classpath folder, resolves target symbol universes,
 * and loads filter whitelist configurations.
 */
@Slf4j
@Component
public class SecuritiesResolver {

    private final ResourcePatternResolver resourcePatternResolver = new PathMatchingResourcePatternResolver();
    private final WikipediaSecuritiesFetcher wikipediaFetcher;

    /**
     * Creates a resolver backed by {@link WikipediaSecuritiesFetcher} for dynamic index
     * keys ({@code SPY}, {@code QQQ}) when resolving target symbol universes.
     *
     * @param wikipediaFetcher optional fetcher for dynamic index constituents
     */
    @Autowired
    public SecuritiesResolver(WikipediaSecuritiesFetcher wikipediaFetcher) {
        this.wikipediaFetcher = wikipediaFetcher;
    }

    /**
     * Resolves a combined, deduplicated list of uppercase stock symbols from
     * comma-separated securities file keys and/or inline ticker symbols, loading
     * static securities maps from YAML on demand.
     *
     * @param securitiesFile   comma-separated file keys or dynamic index keys ({@code SPY}, {@code QQQ})
     * @param inlineSecurities comma-separated inline ticker symbols
     * @return ordered list of unique target ticker symbols
     * @throws IOException if static securities YAML files cannot be read
     */
    public List<String> resolveTargetSymbols(String securitiesFile, String inlineSecurities) throws IOException {
        Map<String, List<String>> securitiesMap = StringUtils.isNotBlank(securitiesFile)
                ? loadSecuritiesMaps()
                : Collections.emptyMap();
        return resolveTargetSymbols(securitiesFile, inlineSecurities, securitiesMap);
    }

    /**
     * Resolves a combined, deduplicated list of target stock symbols using a pre-loaded
     * securities map and this resolver's {@link WikipediaSecuritiesFetcher}.
     *
     * @param securitiesFile   comma-separated file keys or dynamic index keys
     * @param inlineSecurities comma-separated inline ticker symbols
     * @param securitiesMap    pre-loaded static securities map
     * @return ordered list of unique target ticker symbols
     */
    public List<String> resolveTargetSymbols(
            String securitiesFile,
            String inlineSecurities,
            Map<String, List<String>> securitiesMap) {
        return resolveSymbols(securitiesFile, inlineSecurities, securitiesMap, wikipediaFetcher);
    }

    /**
     * Normalizes a ticker symbol by trimming whitespace, converting to uppercase,
     * and replacing any slash ({@code /}) with a dot ({@code .}) (e.g., {@code BRK/B} → {@code BRK.B}).
     *
     * @param symbol raw ticker symbol
     * @return normalized ticker symbol, or {@code null} if {@code symbol} is {@code null}
     */
    public static String normalizeSymbol(String symbol) {
        if (symbol == null) {
            return null;
        }
        return symbol.trim().toUpperCase().replace('/', '.');
    }

    /**
     * Applies optional {@code includeOnly} whitelist and {@code excludeIf} blacklist filters to a
     * base symbol list, normalizing entries (including splitting comma-separated strings) and
     * preserving order. When {@code includeOnly} is non-empty and {@code symbols} is empty, the
     * whitelist itself becomes the base list. {@code excludeIf} always takes precedence.
     *
     * @param symbols     base target symbols resolved from watchlists or inline tickers
     * @param includeOnly optional whitelist of tickers to restrict execution to
     * @param excludeIf   optional blacklist of tickers to remove from execution
     * @return ordered, deduplicated list of filtered uppercase ticker symbols
     */
    public static List<String> applySymbolFilters(
            List<String> symbols,
            List<String> includeOnly,
            List<String> excludeIf) {
        List<String> base = new ArrayList<>(normalizeSymbolCollection(symbols));
        Set<String> includeSet = normalizeSymbolCollection(includeOnly);
        Set<String> excludeSet = normalizeSymbolCollection(excludeIf);

        List<String> filtered;
        if (!includeSet.isEmpty()) {
            if (!base.isEmpty()) {
                filtered = base.stream()
                        .filter(includeSet::contains)
                        .collect(Collectors.toCollection(ArrayList::new));
            } else {
                filtered = new ArrayList<>(includeSet);
            }
        } else {
            filtered = base;
        }

        if (!excludeSet.isEmpty()) {
            filtered.removeIf(excludeSet::contains);
        }
        return filtered;
    }

    /**
     * Splits any comma-separated entries, trims whitespace, normalizes symbols via
     * {@link #normalizeSymbol(String)}, and preserves first-seen order without blanks.
     */
    private static Set<String> normalizeSymbolCollection(List<String> rawSymbols) {
        Set<String> normalized = new LinkedHashSet<>();
        if (rawSymbols == null || rawSymbols.isEmpty()) {
            return normalized;
        }
        for (String entry : rawSymbols) {
            if (StringUtils.isBlank(entry)) {
                continue;
            }
            for (String token : entry.split(",")) {
                String clean = normalizeSymbol(token);
                if (StringUtils.isNotBlank(clean)) {
                    normalized.add(clean);
                }
            }
        }
        return normalized;
    }

    /**
     * Stateless helper that resolves a combined, deduplicated list of uppercase target
     * stock symbols from comma-separated file keys, lazy {@code SPY}/{@code QQQ} Wikipedia
     * lookups, and inline ticker symbols.
     *
     * @param securitiesFile   comma-separated file keys or dynamic index keys ({@code SPY}, {@code QQQ})
     * @param inlineSecurities comma-separated inline ticker symbols
     * @param securitiesMap    pre-loaded static securities map
     * @param fetcher          optional fetcher used for {@code SPY} and {@code QQQ}
     * @return ordered list of unique target ticker symbols
     */
    public static List<String> resolveSymbols(
            String securitiesFile,
            String inlineSecurities,
            Map<String, List<String>> securitiesMap,
            WikipediaSecuritiesFetcher fetcher) {

        Set<String> uniqueSecurities = new LinkedHashSet<>();

        if (StringUtils.isNotBlank(securitiesFile)) {
            Map<String, List<String>> resolvedMap = securitiesMap != null ? securitiesMap : Collections.emptyMap();
            for (String fileName : securitiesFile.split(",")) {
                String key = fileName.trim();
                if (key.isEmpty()) {
                    continue;
                }
                List<String> fileSymbols = resolvedMap.get(key);
                if (fileSymbols == null) {
                    fileSymbols = resolvedMap.get(key.toLowerCase());
                }
                if (fileSymbols != null) {
                    fileSymbols.stream()
                            .filter(StringUtils::isNotBlank)
                            .map(SecuritiesResolver::normalizeSymbol)
                            .forEach(uniqueSecurities::add);
                    if (fileSymbols.isEmpty()) {
                        log.warn("Securities key '{}' is present in the map but empty", key);
                    }
                } else if (fetcher != null && (key.equalsIgnoreCase("SPY") || key.equalsIgnoreCase("QQQ"))) {
                    log.debug("Lazily fetching dynamic securities for keyword '{}' from Wikipedia", key);
                    fetcher.fetch(key.toUpperCase()).stream()
                            .filter(StringUtils::isNotBlank)
                            .map(SecuritiesResolver::normalizeSymbol)
                            .forEach(uniqueSecurities::add);
                } else {
                    log.warn("Securities key '{}' not found in static map. Available: {}", key, resolvedMap.keySet());
                }
            }
        }

        if (StringUtils.isNotBlank(inlineSecurities)) {
            Arrays.stream(inlineSecurities.split(","))
                    .map(SecuritiesResolver::normalizeSymbol)
                    .filter(StringUtils::isNotBlank)
                    .forEach(uniqueSecurities::add);
        }

        return new ArrayList<>(uniqueSecurities);
    }

    /**
     * Dynamically discovers all securities YAML files under {@code securities/} on the classpath
     * and returns a map keyed by both stripped short alias (e.g. {@code portfolio}, {@code 2026})
     * and raw base filename (e.g. {@code 1_portfolio}, {@code 4_2026}).
     *
     * @return mutable map from key → list of ticker symbols
     * @throws IOException if resource discovery or a static YAML file read fails
     */
    public Map<String, List<String>> loadSecuritiesMaps() throws IOException {
        Map<String, List<String>> map = new HashMap<>();
        for (String fileName : discoverSecuritiesResources().keySet()) {
            List<String> symbols = loadSecurities("securities/" + fileName);
            String baseName = stripExtension(fileName);
            map.put(baseName, symbols);
            String shortKey = baseName.replaceFirst("^\\d+[_-]", "");
            map.putIfAbsent(shortKey, symbols);
        }
        return map;
    }

    /**
     * Dynamically discovers all securities YAML files under {@code securities/} classpath folder,
     * parses each file into a {@link SecuritiesGroupDto}, and returns them sorted by filename.
     *
     * @return list of discovered securities groups
     * @throws IOException if discovery fails
     */
    public List<SecuritiesGroupDto> loadSecuritiesGroups() throws IOException {
        List<SecuritiesGroupDto> groups = new ArrayList<>();
        for (Map.Entry<String, Resource> entry : discoverSecuritiesResources().entrySet()) {
            String fileName = entry.getKey();
            Resource resource = entry.getValue();
            try (InputStream is = resource.getInputStream()) {
                String content = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                Securities securities = JavaUtils.convertYamlToPojo(content, Securities.class);
                List<String> rawSymbols = securities != null && securities.securities() != null
                        ? securities.securities()
                        : Collections.emptyList();

                List<String> symbols = rawSymbols.stream()
                        .filter(StringUtils::isNotBlank)
                        .map(SecuritiesResolver::normalizeSymbol)
                        .distinct()
                        .collect(Collectors.toList());

                String baseName = stripExtension(fileName);
                String displayName = formatDisplayName(baseName);

                groups.add(SecuritiesGroupDto.builder()
                        .id(baseName)
                        .fileName(fileName)
                        .displayName(displayName)
                        .symbolCount(symbols.size())
                        .symbols(symbols)
                        .build());
            } catch (Exception e) {
                log.error("Failed to load securities file {}: {}", fileName, e.getMessage());
            }
        }
        return groups;
    }

    /** Discovers {@code securities/*.yaml|yml} classpath resources, keyed by file name in sorted order. */
    private Map<String, Resource> discoverSecuritiesResources() throws IOException {
        Map<String, Resource> resourceMap = new TreeMap<>();
        for (String pattern : List.of("classpath*:securities/*.yaml", "classpath*:securities/*.yml")) {
            Resource[] resources = resourcePatternResolver.getResources(pattern);
            if (resources == null) {
                continue;
            }
            for (Resource r : resources) {
                if (r.getFilename() != null) {
                    resourceMap.put(r.getFilename(), r);
                }
            }
        }
        return resourceMap;
    }

    /** Removes the last file extension from a file name. */
    private static String stripExtension(String fileName) {
        return fileName.contains(".") ? fileName.substring(0, fileName.lastIndexOf('.')) : fileName;
    }

    /**
     * Formats a raw file base name (e.g. "1_portfolio", "top100") into a clean display title.
     *
     * @param baseName raw base filename without extension
     * @return clean capitalized display name
     */
    public String formatDisplayName(String baseName) {
        if (StringUtils.isBlank(baseName)) {
            return "";
        }
        String clean = baseName.replaceFirst("^\\d+[_-]", "");
        if (clean.equalsIgnoreCase("top100")) {
            return "Top 100";
        }
        String[] words = clean.split("[_\\-\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isBlank()) continue;
            if (!sb.isEmpty()) sb.append(" ");
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                sb.append(word.substring(1));
            }
        }
        return sb.toString();
    }

    /**
     * Loads the securities filter configuration from {@code securities-filters.yml}.
     *
     * @return parsed filter configuration
     * @throws IOException if the configuration file cannot be read
     */
    public SecuritiesFilterConfig loadSecuritiesFiltersConfig() throws IOException {
        String yaml = FilePaths.readResource(FilePaths.securitiesFiltersConfig);
        return JavaUtils.convertYamlToPojo(yaml, SecuritiesFilterConfig.class);
    }

    /**
     * Loads, normalizes and de-duplicates the symbols of a securities YAML resource.
     *
     * @param resourcePath classpath resource path
     * @throws IOException if the resource cannot be read
     */
    private List<String> loadSecurities(String resourcePath) throws IOException {
        String yaml = FilePaths.readResource(resourcePath);
        Securities securities = JavaUtils.convertYamlToPojo(yaml, Securities.class);
        List<String> rawSymbols = securities != null && securities.securities() != null
                ? securities.securities()
                : Collections.emptyList();
        List<String> normalized = rawSymbols.stream()
                .filter(StringUtils::isNotBlank)
                .map(SecuritiesResolver::normalizeSymbol)
                .distinct()
                .collect(Collectors.toList());
        log.debug("Loading securities from: {} - Found {} symbols", resourcePath, normalized.size());
        return normalized;
    }
}
