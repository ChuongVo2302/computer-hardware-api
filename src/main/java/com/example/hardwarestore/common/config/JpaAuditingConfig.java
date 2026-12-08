package com.example.hardwarestore.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Turns on automatic filling of {@code @CreatedDate} / {@code @LastModifiedDate} fields.
 * Kept in its own class (not on the main application class) so slice tests like
 * {@code @WebMvcTest} don't try to load JPA.
 */
@Configuration
@EnableJpaAuditing
public class JpaAuditingConfig {
}
