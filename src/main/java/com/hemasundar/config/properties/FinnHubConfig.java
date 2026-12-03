package com.hemasundar.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties holding Finnhub API credentials bound from {@code finnhub.*}.
 */
@Component
@ConfigurationProperties(prefix = "finnhub")
@Data
public class FinnHubConfig {
    private String apiKey;
}
