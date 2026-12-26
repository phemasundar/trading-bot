package com.hemasundar.utils;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Centralized classpath resource names, filesystem paths, and resource-reading helpers.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class FilePaths {



    // Securities directory as a filesystem Path — only used by IVDataCollectionTest
    // for directory scanning
    // (only ever runs locally where the source tree is present on disk)
    public static final Path securitiesDirectory = Path.of("src/main/resources/securities");

    // Classpath resource names — bundled inside the JAR via src/main/resources/
    // These work both in local IDE runs and inside Docker (via classpath, not
    // filesystem)
    public static final String strategiesConfig = "strategies-config.yml";
    public static final String strategyGreeksConfig = "strategy-greeks.yml";
    public static final String optionGreeksConfig = "option-greeks.yml";
    public static final String strategyColumnsConfig = "strategy-columns.yml";
    public static final String securitiesFiltersConfig = "securities-filters.yml";
    public static final String rolesConfig = "roles-config.yml";

    /**
     * Reads a classpath resource and returns its content as a String.
     * Works both when running from the IDE and from a production JAR (Docker/Cloud
     * Run).
     *
     * @param resourcePath resource path relative to the classpath root (e.g.
     *                     "securities/1_portfolio.yaml")
     * @return file content as String
     * @throws IOException if the resource is not found or cannot be read
     */
    public static String readResource(String resourcePath) throws IOException {
        Path localPath = Path.of("src/main/resources", resourcePath);
        if (Files.exists(localPath)) {
            return Files.readString(localPath, StandardCharsets.UTF_8);
        }
        try (InputStream is = FilePaths.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IOException("Classpath resource not found: " + resourcePath);
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
