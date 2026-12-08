package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.Immutable;

/**
 * Read-only view of a user's id and username, for showing who owns or created a row
 * (see {@link ApiKeyJpaEntity}) without loading {@link UserJpaEntity} and its relations.
 * A {@code @Formula} can't read the name instead: Hibernate prefixes the quoted
 * {@code "user"} table in a formula with the entity's alias, which breaks the SQL.
 */
@Entity
@Immutable
@Table(name = "\"user\"")
@Getter
public class UsernameRefJpaEntity {

    @Id
    private Integer id;

    @Column(name = "username", insertable = false, updatable = false)
    private String username;
}
