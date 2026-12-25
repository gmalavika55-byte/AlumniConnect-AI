package com.alumniconnect.auth.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Ensures the STORED_RESUME table exists on startup even when JPA_DDL_AUTO=none.
 * Uses an idempotent CREATE TABLE IF NOT EXISTS statement that never touches existing tables or rows.
 */
@Component
public class StoredResumeSchemaInitializer {

    private static final String CREATE_STORED_RESUME_SQL = """
            CREATE TABLE IF NOT EXISTS STORED_RESUME (
                ID BIGINT NOT NULL AUTO_INCREMENT,
                OWNER_TYPE VARCHAR(20) NOT NULL,
                OWNER_ID INT NOT NULL,
                FILE_NAME VARCHAR(255) NOT NULL,
                CONTENT_TYPE VARCHAR(150) NOT NULL,
                FILE_SIZE BIGINT NOT NULL,
                FILE_DATA LONGBLOB NOT NULL,
                UPDATED_AT DATETIME NOT NULL,
                PRIMARY KEY (ID),
                CONSTRAINT uk_stored_resume_owner UNIQUE (OWNER_TYPE, OWNER_ID)
            )
            """;

    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    @PostConstruct
    public void ensureStoredResumeTableExists() {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            jdbcTemplate.execute(CREATE_STORED_RESUME_SQL);
        } catch (Exception e) {
            System.err.println("[StoredResumeSchemaInitializer] Non-fatal error ensuring STORED_RESUME table exists: " + e.getMessage());
        }
    }
}
