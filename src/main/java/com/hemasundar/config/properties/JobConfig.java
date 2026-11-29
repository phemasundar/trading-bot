package com.hemasundar.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties controlling standalone scheduled job execution via {@code app.job.*}.
 */
@Component
@ConfigurationProperties(prefix = "app.job")
@Data
public class JobConfig {
    private String name = "NONE";
}
