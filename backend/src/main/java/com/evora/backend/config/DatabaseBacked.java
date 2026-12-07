package com.evora.backend.config;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Profile;

/**
 * Marks components that need JPA repositories. They are skipped by the database-free {@code local} profile
 * and by the Flyway-only {@code migrate} job, which create no application DataSource.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Profile("!local & !migrate")
public @interface DatabaseBacked {
}
