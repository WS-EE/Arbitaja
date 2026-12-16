package com.arbitaja.backend.scoring.adapter.config;

import com.arbitaja.backend.scoring.core.domain.model.builtin.BuiltinAgentProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The Server Built-in Agent's settings (spec 0042), {@code app.builtin-agent.*}. Its folder is checked by
 * {@code BuiltinAgentFilesAdapter} at start-up.
 */
@Configuration
public class BuiltinAgentSettingsConfig {

    @Bean
    public BuiltinAgentProperties builtinAgentProperties(
        @Value("${app.builtin-agent.enabled:false}") boolean enabled,
        @Value("${app.builtin-agent.server-url:http://frontend:8080/api/}") String serverUrl,
        @Value("${app.builtin-agent.local-user:scripts}") String localUser,
        @Value("${app.builtin-agent.temp-dir:/tmp}") String tempDir,
        @Value("${app.api-keys.expiry-warning-days:14}") int keyWarningDays) {
        String url = serverUrl.endsWith("/") ? serverUrl : serverUrl + "/";
        return new BuiltinAgentProperties(enabled, url, localUser, tempDir, keyWarningDays);
    }
}
