package com.arbitaja.backend.scoring.adapter.in.web.check.dto.request;

/** A script (spec 0023): interpreter bash, sh, python3, powershell, cmd or pwsh; the body at most 64 KB. */
public record CheckScriptRequest(
    String name,
    String interpreter,
    String body
) {
}
