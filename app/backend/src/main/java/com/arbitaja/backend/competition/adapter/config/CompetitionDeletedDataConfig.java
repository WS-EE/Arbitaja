package com.arbitaja.backend.competition.adapter.config;

import com.arbitaja.backend.competition.core.domain.model.DeletedDataRetention;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The retention of deleted data (spec 0024): {@code app.deleted-data.retention-days}, from
 * {@code DELETED_DATA_RETENTION_DAYS}. A value below 1 stops the start.
 */
@Configuration
public class CompetitionDeletedDataConfig {

    @Bean
    public DeletedDataRetention competitionDeletedDataRetention(
        @Value("${app.deleted-data.retention-days:90}") int days) {
        return new DeletedDataRetention(days);
    }
}
