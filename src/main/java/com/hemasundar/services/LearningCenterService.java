package com.hemasundar.services;

import com.hemasundar.config.StrategiesConfigLoader;
import com.hemasundar.dto.OptionGreekDto;
import com.hemasundar.dto.StrategyDescriptionDto;
import com.hemasundar.options.strategies.StrategyType;
import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Service for loading, parsing, and caching strategy guides for the Learning Center.
 */
@Slf4j
@Service
public class LearningCenterService {

    private static final List<String> GREEK_DISPLAY_ORDER = List.of("delta", "gamma", "theta", "vega");

    private final ResourcePatternResolver resourcePatternResolver = new PathMatchingResourcePatternResolver();
    private final StrategiesConfigLoader strategiesConfigLoader;
    private volatile Map<String, Map<String, String>> fallbackStrategyGreeks;
    private volatile List<StrategyDescriptionDto> cachedDescriptions;
    private volatile List<OptionGreekDto> cachedGreeks;

    /**
     * Spring-injected constructor sourcing static strategy Greeks from {@link StrategiesConfigLoader}.
     */
    @Autowired
    public LearningCenterService(StrategiesConfigLoader strategiesConfigLoader) {
        this.strategiesConfigLoader = strategiesConfigLoader;
    }

    /**
     * Standalone constructor loading {@code strategy-greeks.yml} directly from the classpath.
     */
    public LearningCenterService() {
        this(null);
    }

    /**
     * Retrieves all discovered option strategies parsed from markdown descriptions.
     * Excludes non-option screeners (like ATR screener) from the primary option strategies list.
     *
     * @return sorted list of strategy description DTOs
     */
    public List<StrategyDescriptionDto> getOptionStrategies() {
        List<StrategyDescriptionDto> all = loadAllDescriptions();
        return all.stream()
                .filter(s -> !"Screener".equalsIgnoreCase(s.getCategory()) && !"Educational".equalsIgnoreCase(s.getCategory()))
                .sorted(Comparator.comparing(StrategyDescriptionDto::getName))
                .toList();
    }

    /**
     * Retrieves a strategy description by its ID (filename without .md).
     *
     * @param id strategy identifier
     * @return optional containing the strategy description if found
     */
    public Optional<StrategyDescriptionDto> getStrategyById(String id) {
        if (StringUtils.isBlank(id)) {
            return Optional.empty();
        }
        String cleanId = id.trim().toLowerCase();
        if (cleanId.endsWith(".md")) {
            cleanId = cleanId.substring(0, cleanId.length() - 3);
        }
        final String targetId = cleanId;
        return loadAllDescriptions().stream()
                .filter(s -> s.getId().equalsIgnoreCase(targetId))
                .findFirst();
    }

    /**
     * Discovers and parses all markdown files in {@code static/descriptions/}, memoizing the result in memory.
     *
     * @return cached unmodifiable list of parsed strategy descriptions
     */
    public List<StrategyDescriptionDto> loadAllDescriptions() {
        List<StrategyDescriptionDto> snapshot = cachedDescriptions;
        if (snapshot != null) {
            return snapshot;
        }
        List<StrategyDescriptionDto> results = new ArrayList<>();
        Map<String, String> contentsByFilename = loadMarkdownContents();

        for (Map.Entry<String, String> entry : contentsByFilename.entrySet()) {
            StrategyDescriptionDto dto = parseMarkdown(entry.getKey(), entry.getValue());
            if (dto != null) {
                results.add(dto);
            }
        }
        snapshot = List.copyOf(results);
        cachedDescriptions = snapshot;
        return snapshot;
    }

    /**
     * Loads the markdown descriptions (selected screener/educational files plus all strategy files)
     * from the classpath, keyed by filename.
     */
    private Map<String, String> loadMarkdownContents() {
        Map<String, String> contents = new LinkedHashMap<>();
        loadMarkdownFiles(
                "classpath*:static/descriptions/*.md",
                name -> "atr_screener.md".equalsIgnoreCase(name)
                        || "volatility.md".equalsIgnoreCase(name)
                        || "expected-move.md".equalsIgnoreCase(name),
                contents);
        loadMarkdownFiles(
                "classpath*:static/descriptions/strategies/*.md",
                name -> true,
                contents);
        return contents;
    }

    /**
     * Reads classpath markdown resources matching the pattern into {@code contents}. Files whose name
     * fails the filter or is already present are skipped; I/O failures are logged and ignored.
     *
     * @param classpathPattern resource pattern to resolve
     * @param filenameFilter   predicate selecting filenames to load
     * @param contents         output map of filename to UTF-8 content (mutated)
     */
    private void loadMarkdownFiles(
            String classpathPattern,
            Predicate<String> filenameFilter,
            Map<String, String> contents) {
        try {
            Resource[] resources = resourcePatternResolver.getResources(classpathPattern);
            if (resources != null) {
                for (Resource r : resources) {
                    String filename = r.getFilename();
                    if (filename != null && filenameFilter.test(filename) && !contents.containsKey(filename)) {
                        try (BufferedReader reader = new BufferedReader(
                                new InputStreamReader(r.getInputStream(), StandardCharsets.UTF_8))) {
                            StringBuilder sb = new StringBuilder();
                            String line;
                            while ((line = reader.readLine()) != null) {
                                sb.append(line).append("\n");
                            }
                            contents.put(filename, sb.toString());
                        }
                    }
                }
            }
        } catch (IOException e) {
            log.warn("Failed to discover descriptions via pattern {}: {}", classpathPattern, e.getMessage());
        }
    }

    /**
     * Builds a {@link StrategyDescriptionDto} from a markdown file: name from the first H1, summary
     * from the body, and category/bias derived from configured Greeks or the filename.
     *
     * @return the DTO, or null if the content is blank
     */
    private StrategyDescriptionDto parseMarkdown(String filename, String content) {
        if (StringUtils.isBlank(content)) {
            return null;
        }

        String id = filename.endsWith(".md") ? filename.substring(0, filename.length() - 3) : filename;
        String name = id;
        String category = "Options Strategy";
        String bias = "Neutral";

        String[] lines = content.split("\r?\n");
        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.startsWith("# ")) {
                name = line.substring(2).trim();
                break;
            }
        }

        Map<String, String> greeks = resolveGreeksFromConfig(id);
        String summary = extractSummaryFromContent(content);

        if (greeks.isEmpty()) {
            if (id.toLowerCase().contains("screener")) {
                category = "Screener";
                bias = "Technical";
            } else if (id.toLowerCase().contains("volatility") || id.toLowerCase().contains("expected-move")) {
                category = "Educational";
                bias = "Market Metric";
            }
        } else {
            String deltaPolarity = greeks.getOrDefault("Delta", "Neutral").toLowerCase();
            if (deltaPolarity.contains("positive")) {
                bias = "Bullish";
            } else if (deltaPolarity.contains("negative")) {
                bias = "Bearish";
            } else {
                bias = "Neutral";
            }
        }

        return StrategyDescriptionDto.builder()
                .id(id)
                .name(name)
                .filename(filename)
                .category(category)
                .bias(bias)
                .summary(summary)
                .greeks(greeks)
                .build();
    }

    @SuppressWarnings("unchecked")
    /**
     * Resolves display-formatted Greek polarities for the strategy whose type name matches the id,
     * using {@code strategy-greeks.yml} (lazily loaded and cached when no config loader is injected).
     *
     * @param id strategy identifier (matched case-insensitively to a {@link StrategyType})
     * @return ordered Greek-to-polarity map, or empty if no strategy/config matches
     */
    private Map<String, String> resolveGreeksFromConfig(String id) {
        Optional<StrategyType> matchedType = Arrays.stream(StrategyType.values())
                .filter(t -> t.name().equalsIgnoreCase(id))
                .findFirst();
        if (matchedType.isEmpty()) {
            return Collections.emptyMap();
        }
        StrategyType type = matchedType.get();
        Map<String, String> rawGreeks;
        if (strategiesConfigLoader != null) {
            rawGreeks = strategiesConfigLoader.getGreeks(type);
        } else {
            Map<String, Map<String, String>> all = fallbackStrategyGreeks;
            if (all == null) {
                try {
                    String yaml = FilePaths.readResource(FilePaths.strategyGreeksConfig);
                    Map<String, Map<String, String>> parsed = JavaUtils.convertYamlToPojo(yaml, Map.class);
                    all = parsed != null ? parsed : Collections.emptyMap();
                } catch (IOException e) {
                    log.warn("Could not load {}: {}", FilePaths.strategyGreeksConfig, e.getMessage());
                    all = Collections.emptyMap();
                }
                fallbackStrategyGreeks = all;
            }
            rawGreeks = all.getOrDefault(type.name(), Collections.emptyMap());
        }
        if (rawGreeks == null || rawGreeks.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> formatted = new LinkedHashMap<>();
        for (String key : GREEK_DISPLAY_ORDER) {
            String value = rawGreeks.get(key);
            if (StringUtils.isNotBlank(value)) {
                formatted.put(StringUtils.capitalize(key), StringUtils.capitalize(value.trim().toLowerCase()));
            }
        }
        return formatted;
    }

    /** Removes bold/italic/code markdown markers from text; returns an empty string for null. */
    private String stripMarkdown(String text) {
        if (text == null) return "";
        return text.replace("**", "").replace("*", "").replace("`", "").trim();
    }

    private static final Map<String, GreekMetadata> GREEK_METADATA = Map.of(
            "delta", new GreekMetadata("Delta", "Δ", "First-Order", "∂V / ∂S", "Long Calls: +Δ | Long Puts: -Δ", "Directional sensitivity, hedge ratio, probability proxy"),
            "gamma", new GreekMetadata("Gamma", "Γ", "Second-Order", "∂²V / ∂S²", "Long Options: +Γ | Short Options: -Γ", "Delta acceleration, convexity, pin risk"),
            "theta", new GreekMetadata("Theta", "Θ", "First-Order", "∂V / ∂t", "Long Options: -Θ | Short Options: +Θ", "Time decay, extrinsic value erosion"),
            "vega", new GreekMetadata("Vega", "V", "First-Order", "∂V / ∂σ", "Long Options: +V | Short Options: -V", "Implied volatility sensitivity, IV crush"),
            "rho", new GreekMetadata("Rho", "ρ", "First-Order", "∂V / ∂r", "Long Calls: +ρ | Long Puts: -ρ", "Interest rate sensitivity, cost of carry"),
            "vanna", new GreekMetadata("Vanna", "∂Δ/∂σ", "Second-Order", "∂²V / (∂S ∂σ)", "OTM Calls: +Vanna | OTM Puts: -Vanna", "Delta sensitivity to IV, market maker hedging"),
            "charm", new GreekMetadata("Charm", "∂Δ/∂t", "Second-Order", "∂²V / (∂S ∂t)", "OTM: Pulls Δ → 0 | ITM: Pushes Δ → 1", "Delta decay over time, weekend pin risk"),
            "volga", new GreekMetadata("Volga (Vomma)", "∂²V/∂σ²", "Second-Order", "∂²V / ∂σ²", "OTM Wings: +Volga | ATM: ~0 Volga", "Vega convexity, tail risk & volatility smile")
    );

    /** Static display metadata (symbol, order, derivative, exposure, impact) for an Option Greek. */
    private record GreekMetadata(String name, String symbol, String order, String derivative, String exposure, String impact) {}

    /**
     * Retrieves all Option Greek guides parsed from markdown descriptions, memoizing the result in memory.
     *
     * @return sorted unmodifiable list of Option Greek DTOs
     */
    public List<OptionGreekDto> getOptionGreeks() {
        List<OptionGreekDto> snapshot = cachedGreeks;
        if (snapshot != null) {
            return snapshot;
        }
        List<OptionGreekDto> results = new ArrayList<>();
        Map<String, String> contentsByFilename = new LinkedHashMap<>();
        loadMarkdownFiles(
                "classpath*:static/descriptions/greeks/*.md",
                name -> true,
                contentsByFilename);

        List<String> orderList = List.of("delta", "gamma", "theta", "vega", "rho", "vanna", "charm", "volga");
        for (String id : orderList) {
            String filename = id + ".md";
            String content = contentsByFilename.get(filename);
            GreekMetadata meta = GREEK_METADATA.get(id);
            if (meta != null) {
                String summary = extractSummaryFromContent(content);
                results.add(OptionGreekDto.builder()
                        .id(id)
                        .name(meta.name())
                        .symbol(meta.symbol())
                        .order(meta.order())
                        .derivative(meta.derivative())
                        .filename("greeks/" + filename)
                        .summary(summary)
                        .exposure(meta.exposure())
                        .impact(meta.impact())
                        .build());
            }
        }
        snapshot = List.copyOf(results);
        cachedGreeks = snapshot;
        return snapshot;
    }

    /**
     * Retrieves an Option Greek description by its identifier.
     *
     * @param id greek identifier (e.g. delta, gamma)
     * @return optional containing the Greek description if found
     */
    public Optional<OptionGreekDto> getGreekById(String id) {
        if (StringUtils.isBlank(id)) {
            return Optional.empty();
        }
        String cleanId = id.trim().toLowerCase();
        if (cleanId.endsWith(".md")) {
            cleanId = cleanId.substring(0, cleanId.length() - 3);
        }
        if (cleanId.startsWith("greeks/")) {
            cleanId = cleanId.substring(7);
        }
        final String targetId = cleanId;
        return getOptionGreeks().stream()
                .filter(g -> g.getId().equalsIgnoreCase(targetId))
                .findFirst();
    }

    /**
     * Builds a short plain-text summary from the first non-heading, non-math, non-table lines of the
     * markdown, stopping once it exceeds 60 characters.
     *
     * @return the summary, or an empty string for blank content
     */
    private String extractSummaryFromContent(String content) {
        if (StringUtils.isBlank(content)) {
            return "";
        }
        String[] lines = content.split("\r?\n");
        StringBuilder sb = new StringBuilder();
        for (String raw : lines) {
            String line = raw.trim();
            if (!line.isEmpty() && !line.startsWith("#") && !line.startsWith("$") && !line.startsWith("|")) {
                sb.append(stripMarkdown(line)).append(" ");
                if (sb.length() > 60) {
                    break;
                }
            }
        }
        return sb.toString().trim();
    }
}
