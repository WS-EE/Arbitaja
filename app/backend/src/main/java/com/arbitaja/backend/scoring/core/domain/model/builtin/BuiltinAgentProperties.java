package com.arbitaja.backend.scoring.core.domain.model.builtin;

/**
 * How this installation runs the Server Built-in Agent (spec 0042), from {@code app.builtin-agent.*}:
 * whether it exists ({@code BUILTIN_AGENT_ENABLED}), where it reaches Arbitaja (the stack's nginx on the
 * Compose network), the user local scripts run as, their temporary folder, and when a key counts as about to
 * expire.
 */
public record BuiltinAgentProperties(boolean enabled, String serverUrl, String localUser, String tempDir,
                                     int keyWarningDays) {
}
