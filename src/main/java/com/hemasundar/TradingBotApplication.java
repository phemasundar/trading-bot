package com.hemasundar;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Main Spring Boot application class for Trading Bot Web UI.
 * Integrates a static HTML/JS frontend with Spring Boot REST APIs.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TradingBotApplication {

    /**
     * Application entry point. Disables the embedded web server when invoked with a
     * non-{@code NONE} {@code app.job.name} argument for headless scheduled jobs.
     *
     * @param args CLI and Spring Boot runtime arguments
     */
    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(TradingBotApplication.class);

        for (String arg : args) {
            if (arg.contains("app.job.name") && !arg.contains("NONE")) {
                app.setWebApplicationType(WebApplicationType.NONE);
                break;
            }
        }

        app.run(args);
    }
}
