package com.arbitaja.backend.common.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

/**
 * Reads a path variable of the current request, for the permission aspects' {@code competitionParam}:
 * the competition a check is scoped to (spec 0005 phase 4).
 */
public final class RequestPathVariables {

    private RequestPathVariables() {
    }

    /**
     * @return the variable as an integer, or {@code null} if {@code name} is empty or the request has no such variable
     * @throws IllegalArgumentException if the variable isn't a whole number
     */
    public static Integer integer(String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
            return null;
        }
        HttpServletRequest request = servletAttributes.getRequest();
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(variables instanceof Map<?, ?> map) || map.get(name) == null) {
            return null;
        }
        try {
            return Integer.valueOf(map.get(name).toString());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Path variable " + name + " must be a whole number");
        }
    }
}
