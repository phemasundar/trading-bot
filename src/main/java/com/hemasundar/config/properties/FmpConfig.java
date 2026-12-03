package com.hemasundar.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties holding Financial Modeling Prep (FMP) API credentials bound from {@code fmp.*}.
 */
@Component
@ConfigurationProperties(prefix = "fmp")
@Data
public class FmpConfig {
    private String apiKey;
}
