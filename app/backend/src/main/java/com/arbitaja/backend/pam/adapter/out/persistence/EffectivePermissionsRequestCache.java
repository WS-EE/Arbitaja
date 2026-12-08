package com.arbitaja.backend.pam.adapter.out.persistence;

import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.Set;
import java.util.function.Supplier;

/**
 * Keeps the result of the CheckAccess query for the rest of the HTTP request, so an endpoint
 * that checks several times runs the query once. Outside a request (tests, start-up) nothing
 * is cached.
 */
@Component
public class EffectivePermissionsRequestCache {

    private static final String PREFIX = EffectivePermissionsRequestCache.class.getName() + ":";

    @SuppressWarnings("unchecked")
    public Set<String> get(Integer userId, Object competitionId, Supplier<Set<String>> loader) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return loader.get();
        }
        String key = PREFIX + userId + ":" + competitionId;
        Object cached = attributes.getAttribute(key, RequestAttributes.SCOPE_REQUEST);
        if (cached != null) {
            return (Set<String>) cached;
        }
        Set<String> loaded = Set.copyOf(loader.get());
        attributes.setAttribute(key, loaded, RequestAttributes.SCOPE_REQUEST);
        return loaded;
    }

    /** Forget every cached result of this request, after a change to assignments or grants. */
    public void clear() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return;
        }
        for (String name : attributes.getAttributeNames(RequestAttributes.SCOPE_REQUEST)) {
            if (name.startsWith(PREFIX)) {
                attributes.removeAttribute(name, RequestAttributes.SCOPE_REQUEST);
            }
        }
    }
}
