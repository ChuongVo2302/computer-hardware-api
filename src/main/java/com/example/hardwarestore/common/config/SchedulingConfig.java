package com.example.hardwarestore.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on {@code @Scheduled} methods (e.g. cancelling unpaid orders after the payment timeout). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
