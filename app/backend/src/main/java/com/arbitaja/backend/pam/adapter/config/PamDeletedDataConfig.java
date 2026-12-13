package com.arbitaja.backend.pam.adapter.config;

import com.arbitaja.backend.pam.core.domain.model.DeletedDataRetention;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The retention of deleted data (spec 0024), {@code app.deleted-data.retention-days}.
 */
@Configuration
public class PamDeletedDataConfig {

    @Bean
    public DeletedDataRetention pamDeletedDataRetention(@Value("${app.deleted-data.retention-days:90}") int days) {
        return new DeletedDataRetention(days);
    }
}
