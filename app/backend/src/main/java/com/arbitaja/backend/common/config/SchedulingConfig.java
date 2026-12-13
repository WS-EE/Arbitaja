package com.arbitaja.backend.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Turns on {@code @Scheduled} jobs, such as the daily purge of deleted data (spec 0024).
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
