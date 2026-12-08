package com.arbitaja.backend.pam.adapter.out.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * JPA Entity for User persistence.
 */
@Entity
@Table(name = "\"user\"")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(of = "id")
@ToString(exclude = {"saltedPassword"})
public class UserJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "username", nullable = false)
    @NonNull
    private String username;

    @Column(name = "salted_password", nullable = false)
    @NonNull
    private String saltedPassword;

    @OneToOne(fetch = FetchType.EAGER, cascade = CascadeType.REMOVE)
    @JoinColumn(name = "personal_data_id")
    private PersonalDataJpaEntity personalData;

    /** false: no password login (script accounts); personal API keys still work. */
    @Builder.Default
    @Column(name = "login_enabled", nullable = false)
    private boolean loginEnabled = true;

    /**
     * Read-only: assignments are written only through UserRoleRepositoryPort. Saving a user must
     * never rewrite them, because the domain User doesn't carry an assignment's competition or
     * grantor, and its Set holds one entry per role: with cascade and orphanRemoval, saving a
     * profile deleted a judge's assignment in their second competition.
     */
    @Builder.Default
    @OneToMany(mappedBy = "user", fetch = FetchType.EAGER)
    private Set<UserRoleJpaEntity> userRoles = new LinkedHashSet<>();
}

