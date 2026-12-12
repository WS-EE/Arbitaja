package com.arbitaja.backend.common.config;

import liquibase.integration.spring.SpringLiquibase;
import lombok.extern.log4j.Log4j2;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Runs just before Liquibase migrates (spec 0018): in production, refuses a weak ADMIN_PASSWORD when
 * the admin is about to be created. After the admin exists, ADMIN_PASSWORD is not used, so it isn't
 * checked then.
 */
@Log4j2
@Component
public class AdminSeedPasswordCheck implements BeanPostProcessor {

    static final String ADMIN_SEED_CHANGESET = "seed-basic-009-user-admin";

    private final Environment environment;

    public AdminSeedPasswordCheck(Environment environment) {
        this.environment = environment;
    }

    @Override
    public Object postProcessBeforeInitialization(Object bean, String beanName) throws BeansException {
        if (bean instanceof SpringLiquibase liquibase
            && AppEnvironment.parse(environment.getProperty(AppEnvironment.PROPERTY, "production")) == AppEnvironment.PRODUCTION
            && !adminSeeded(liquibase.getDataSource())) {
            StartupSafetyChecks.assertAdminPasswordSafe(
                environment.getProperty("spring.liquibase.parameters.adminPasswordPlain"));
        }
        return bean;
    }

    static boolean adminSeeded(DataSource dataSource) {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                 "SELECT to_regclass('databasechangelog') IS NOT NULL")) {
            try (ResultSet table = statement.executeQuery()) {
                if (!table.next() || !table.getBoolean(1)) {
                    return false;
                }
            }
            try (PreparedStatement seeded = connection.prepareStatement(
                "SELECT EXISTS (SELECT 1 FROM databasechangelog WHERE id = ?)")) {
                seeded.setString(1, ADMIN_SEED_CHANGESET);
                try (ResultSet row = seeded.executeQuery()) {
                    return row.next() && row.getBoolean(1);
                }
            }
        } catch (SQLException e) {
            // Liquibase reports an unreachable database itself; don't hide that behind this check.
            log.warn("Could not tell whether the admin is already seeded: {}", e.getMessage());
            return true;
        }
    }
}
