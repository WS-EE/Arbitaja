package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

import java.util.Map;

/** A competitor's placeholder values in one competition: names [a-z][a-z0-9_]*, values strings or numbers. */
public record CompetitorVariablesRequest(
    Map<String, Object> variables
) {
}
