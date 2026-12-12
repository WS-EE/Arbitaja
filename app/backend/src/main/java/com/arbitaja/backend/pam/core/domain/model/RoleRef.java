package com.arbitaja.backend.pam.core.domain.model;

/** A role by id and name, as the hierarchy lists its seniors and juniors. */
public record RoleRef(Integer id, String name) {
}
