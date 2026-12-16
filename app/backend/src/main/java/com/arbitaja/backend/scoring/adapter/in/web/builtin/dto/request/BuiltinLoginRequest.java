package com.arbitaja.backend.scoring.adapter.in.web.builtin.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The non-secret part of a built-in agent login (spec 0042): the default ({@code host_id} null) or a target
 * host's, for the host itself or its jump host. An empty user and port remove them.
 */
public record BuiltinLoginRequest(
    @JsonProperty("host_id") Integer hostId,
    Boolean jump,
    String user,
    Integer port
) {
}
