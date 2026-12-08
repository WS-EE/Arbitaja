package com.arbitaja.backend.pam.adapter.out.session;

import com.arbitaja.backend.common.security.ApiKeyAuthenticationToken;
import com.arbitaja.backend.pam.core.port.out.session.SessionRolesPort;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.Set;

/** Keeps the switched-on dynamic-set roles in the login session (the session cookie). */
@Component
public class HttpSessionRolesAdapter implements SessionRolesPort {

    static final String ATTRIBUTE = HttpSessionRolesAdapter.class.getName() + ".chosenDynamicRoleIds";

    @Override
    @SuppressWarnings("unchecked")
    public Set<Integer> chosenDynamicRoleIds() {
        HttpSession session = session(false);
        if (session == null) {
            return Set.of();
        }
        Object value = session.getAttribute(ATTRIBUTE);
        return value instanceof Set<?> set ? Set.copyOf((Set<Integer>) set) : Set.of();
    }

    @Override
    public void setChosenDynamicRoleIds(Set<Integer> roleIds) {
        HttpSession session = session(true);
        if (session != null) {
            session.setAttribute(ATTRIBUTE, new java.util.HashSet<>(roleIds));
        }
    }

    @Override
    public boolean isApiKeyRequest() {
        return SecurityContextHolder.getContext().getAuthentication() instanceof ApiKeyAuthenticationToken;
    }

    private static HttpSession session(boolean create) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest().getSession(create);
        }
        return null;
    }
}
