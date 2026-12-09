package com.arbitaja.backend.common.config;

import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;

/** Prints a refused setting as a short "APPLICATION FAILED TO START" report instead of a stack trace. */
public class UnsafeConfigurationFailureAnalyzer extends AbstractFailureAnalyzer<UnsafeConfigurationException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, UnsafeConfigurationException cause) {
        return new FailureAnalysis(
            "Unsafe setting " + cause.getSetting() + ": " + cause.getMessage(),
            cause.getAction() + " See docs/operations/configuration.md.",
            cause);
    }
}
