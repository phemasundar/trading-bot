package com.hemasundar.api;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Handles legacy {@code /favicon.ico} browser requests cleanly with HTTP 204
 * so unmapped icon probes never trigger {@code NoResourceFoundException} errors.
 */
@RestController
public class FaviconController {

    /**
     * Returns an empty cacheable response for default browser {@code /favicon.ico} requests.
     *
     * @return HTTP 204 No Content cached for 7 days
     */
    @GetMapping("/favicon.ico")
    public ResponseEntity<Void> favicon() {
        return ResponseEntity.noContent()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)))
                .build();
    }
}
