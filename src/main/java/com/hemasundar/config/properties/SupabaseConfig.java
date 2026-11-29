package com.hemasundar.config.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for Supabase project URL, API keys, and minimum IV history threshold bound from {@code supabase.*}.
 */
@Component
@ConfigurationProperties(prefix = "supabase")
@Data
public class SupabaseConfig {
    private String url;
    private String anonKey;
    private String serviceRoleKey;
    private int ivMinRecords;
}
