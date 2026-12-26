package com.minidrive.cleanup;

import java.util.concurrent.TimeUnit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Runs a minute after the start and then every hour while the server is awake. */
@Component
@EnableScheduling
@ConditionalOnProperty(name = "cleanup.scheduled", havingValue = "true")
public class CleanupSchedule {

    private static final int WAIT_HOURS = 24;

    private final CleanupService cleanupService;

    public CleanupSchedule(CleanupService cleanupService) {
        this.cleanupService = cleanupService;
    }

    @Scheduled(initialDelay = 1, fixedDelay = 60, timeUnit = TimeUnit.MINUTES)
    public void run() {
        cleanupService.cleanUp(WAIT_HOURS);
    }
}
