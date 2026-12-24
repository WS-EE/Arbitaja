package com.arbitaja.backend.common.config;

import liquibase.Liquibase;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.Customizer;
import liquibase.precondition.core.ChangeSetExecutedPrecondition;
import liquibase.precondition.core.PreconditionContainer;
import org.springframework.stereotype.Component;

/** Apply seed checks before validation. Keep the original migrations and their stored checksums. */
@Component
class SeedChangeLogCustomizer implements Customizer<Liquibase> {

    private static final String SEED = "db.changelog/data/seed-basic-data.xml";
    private static final String AUTHOR = "heinrich.vannas";

    @Override
    public void customize(Liquibase liquibase) {
        try {
            DatabaseChangeLog log = liquibase.getDatabaseChangeLog();
            // These two inserts also contain ADMIN_USERNAME. Like the password seed, each runs once.
            log.getChangeSet(SEED, AUTHOR, "seed-basic-013-user-role-admin").addValidCheckSum("ANY");
            log.getChangeSet(SEED, AUTHOR, "seed-basic-019-competition-noor-meister").addValidCheckSum("ANY");

            // Only an installation that received sample accounts needs the production login update.
            // A new administrator can have the same name as a sample account.
            ChangeSetExecutedPrecondition sample = new ChangeSetExecutedPrecondition();
            sample.setChangeLogFile(SEED);
            sample.setAuthor(AUTHOR);
            sample.setId("seed-basic-010-user-competitor");
            PreconditionContainer guard = new PreconditionContainer();
            guard.setOnFail(PreconditionContainer.FailOption.CONTINUE);
            guard.addNestedPrecondition(sample);
            log.getChangeSet("db.changelog/migration/0018-production-defaults.xml", "arbitaja",
                "0018-disable-seeded-sample-logins").setPreconditions(guard);
        } catch (LiquibaseException ex) {
            throw new IllegalStateException("Cannot read the seed changesets.", ex);
        }
    }
}
