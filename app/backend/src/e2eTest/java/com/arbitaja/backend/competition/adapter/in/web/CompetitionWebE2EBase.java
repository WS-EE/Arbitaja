package com.arbitaja.backend.competition.adapter.in.web;

import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitionJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorSchoolJpaRepository;
import com.arbitaja.backend.competition.adapter.out.persistence.repository.CompetitorPersonalDataJpaRepository;
import com.arbitaja.backend.pam.adapter.out.persistence.repository.UserJpaRepository;
import com.arbitaja.backend.common.E2EFixture;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;

public abstract class CompetitionWebE2EBase {

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected CompetitionJpaRepository competitionJpaRepository;

    @Autowired
    protected CompetitorJpaRepository competitorJpaRepository;

    @Autowired
    protected CompetitorSchoolJpaRepository schoolJpaRepository;

    @Autowired
    protected CompetitorPersonalDataJpaRepository personalDataJpaRepository;

    @Autowired
    protected UserJpaRepository userJpaRepository;

    /** Makes the test's own rows (spec 0022); never take "the first" row of a table. */
    protected E2EFixture fixture;

    @Autowired
    void createFixture(JdbcTemplate jdbc) {
        fixture = new E2EFixture(jdbc);
    }

    protected Integer adminId() {
        return userJpaRepository.findByUsername("admin").orElseThrow().getId();
    }

    protected String unique(String prefix) {
        return E2EFixture.unique(prefix);
    }

    protected Timestamp futureTimestamp(long hoursFromNow) {
        return new Timestamp(System.currentTimeMillis() + (hoursFromNow * 3600 * 1000));
    }

    protected Timestamp currentTimestamp() {
        return new Timestamp(System.currentTimeMillis());
    }
}

