package com.hemasundar.jobs;

import com.hemasundar.config.properties.JobConfig;
import com.hemasundar.utils.SchwabTokenGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

/**
 * Boot-time {@link CommandLineRunner} that executes standalone scheduled jobs
 * ({@code IV_DATA}, {@code SCREENER}, or {@code GENERATE_TOKEN}) when {@code app.job.name}
 * is configured to a value other than {@code NONE}.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class ScheduledJobRunner implements CommandLineRunner {

    private final JobConfig jobConfig;
    private final IVDataJobService ivDataJobService;
    private final ScreenerJobService screenerJobService;
    private final SchwabTokenGenerator schwabTokenGenerator;

    @Override
    public void run(String... args) throws Exception {
        String jobName = jobConfig.getName();
        if ("NONE".equalsIgnoreCase(jobName)) {
            // Normal Web Application Startup
            return;
        }

        log.info("Starting Scheduled Job execution for job: {}", jobName);

        int exitCode = 0;
        try {
            if ("IV_DATA".equalsIgnoreCase(jobName)) {
                ivDataJobService.runIVDataCollection();
            } else if ("SCREENER".equalsIgnoreCase(jobName)) {
                screenerJobService.runScheduledScreeners();
            } else if ("GENERATE_TOKEN".equalsIgnoreCase(jobName)) {
                schwabTokenGenerator.runInteractiveGenerator();
            } else {
                log.error("Unknown job name provided: {}", jobName);
                exitCode = 1;
            }
        } catch (Throwable t) {
            log.error("Job encountered a critical error: {}", t.getMessage(), t);
            exitCode = 1;
        } finally {
            log.info("Job {} execution finished. System exiting...", jobName);
            this.exit(exitCode); // Exit the application explicitly when running as a scheduled job
        }
    }

    /** Terminates the JVM with the given status; overridable so tests can avoid exiting. */
    protected void exit(int status) {
        System.exit(status);
    }
}
