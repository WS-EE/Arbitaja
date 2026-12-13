package com.arbitaja.backend.scoring.adapter.config;

import com.arbitaja.backend.scoring.core.domain.model.DeletedDataRetention;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The retention of deleted data (spec 0024), {@code app.deleted-data.retention-days}.
 */
@Configuration
public class ScoringDeletedDataConfig {

    @Bean
    public DeletedDataRetention scoringDeletedDataRetention(@Value("${app.deleted-data.retention-days:90}") int days) {
        return new DeletedDataRetention(days);
    }
}
