package com.arbitaja.backend.common.config;

import lombok.Getter;

/** The backend refuses to start with this setting (spec 0018); {@link UnsafeConfigurationFailureAnalyzer} prints it. */
@Getter
public class UnsafeConfigurationException extends IllegalStateException {

    private final String setting;
    private final String action;

    public UnsafeConfigurationException(String setting, String problem, String action) {
        super(problem);
        this.setting = setting;
        this.action = action;
    }
}
