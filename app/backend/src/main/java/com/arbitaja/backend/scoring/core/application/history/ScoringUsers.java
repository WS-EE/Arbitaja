package com.arbitaja.backend.scoring.core.application.history;

import com.arbitaja.backend.scoring.core.domain.exception.AuthenticationRequiredException;
import com.arbitaja.backend.scoring.core.port.out.user.ScoringUserLookupPort;
import lombok.NonNull;

/** The signed-in user's id, for the rows and holds a person's change writes; 401 if the account is gone. */
public final class ScoringUsers {

    private ScoringUsers() {
    }

    public static Integer idOf(@NonNull ScoringUserLookupPort lookup, String username) {
        return lookup.findUserId(username).orElseThrow(AuthenticationRequiredException::new);
    }
}
