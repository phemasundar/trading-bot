package com.hemasundar.api;

import com.hemasundar.utils.FilePaths;
import com.hemasundar.utils.JavaUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * REST controller serving strategies and column display YAML configurations as JSON.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ConfigController {

    /**
     * Returns the {@code strategies-config.yml} configuration formatted as JSON.
     *
     * @return JSON representation of strategies configuration
     * @throws IOException if the resource file cannot be read
     */
    @GetMapping("/config")
    public ResponseEntity<String> getConfig() throws IOException {
        String yamlContent = FilePaths.readResource(FilePaths.strategiesConfig);
        String jsonContent = JavaUtils.convertYamlToJson(yamlContent);
        return ResponseEntity.ok()
                .header("Content-Type", "application/json")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(jsonContent);
    }

    /**
     * Returns the {@code strategy-columns.yml} UI column configuration formatted as JSON.
     *
     * @return JSON representation of strategy column configuration
     * @throws IOException if the resource file cannot be read
     */
    @GetMapping("/config/columns")
    public ResponseEntity<String> getStrategyColumnsConfig() throws IOException {
        String yamlContent = FilePaths.readResource(FilePaths.strategyColumnsConfig);
        String jsonContent = JavaUtils.convertYamlToJson(yamlContent);
        return ResponseEntity.ok()
                .header("Content-Type", "application/json")
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .body(jsonContent);
    }
}
