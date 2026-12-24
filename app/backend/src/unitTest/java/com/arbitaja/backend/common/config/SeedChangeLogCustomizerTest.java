package com.arbitaja.backend.common.config;

import liquibase.ChecksumVersion;
import liquibase.Liquibase;
import liquibase.changelog.ChangeSet;
import liquibase.changelog.DatabaseChangeLog;
import liquibase.changelog.RanChangeSet;
import liquibase.database.Database;
import liquibase.database.core.PostgresDatabase;
import liquibase.exception.PreconditionFailedException;
import liquibase.precondition.core.PreconditionContainer;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SeedChangeLogCustomizerTest {

    private DatabaseChangeLog changelog(String username) throws Exception {
        try (Liquibase liquibase = new Liquibase("db.changelog/db.changelog-master.xml",
            new ClassLoaderResourceAccessor(), new PostgresDatabase())) {
            liquibase.setChangeLogParameter("adminUsername", username);
            new SeedChangeLogCustomizer().customize(liquibase);
            return liquibase.getDatabaseChangeLog();
        }
    }

    private ChangeSet seed(DatabaseChangeLog log, String id) {
        return log.getChangeSet("db.changelog/data/seed-basic-data.xml", "heinrich.vannas", id);
    }

    @Test
    void changingTheAdminNameKeepsTheOriginalSeedsValid() throws Exception {
        DatabaseChangeLog original = changelog("first");
        DatabaseChangeLog restart = changelog("second");
        for (String id : new String[]{"seed-basic-013-user-role-admin", "seed-basic-019-competition-noor-meister"}) {
            var stored = seed(original, id).generateCheckSum(ChecksumVersion.latest());
            assertTrue(seed(restart, id).isCheckSumValid(stored));
            assertFalse(seed(restart, "seed-basic-003-role-user").isCheckSumValid(stored));
        }
    }

    @Test
    void onlyAnInstallationWithSampleDataNeedsTheLoginUpdate() throws Exception {
        DatabaseChangeLog log = changelog("competitor");
        ChangeSet update = log.getChangeSet("db.changelog/migration/0018-production-defaults.xml", "arbitaja",
            "0018-disable-seeded-sample-logins");
        Database database = mock(Database.class);
        var guard = update.getPreconditions();
        assertEquals(PreconditionContainer.FailOption.CONTINUE, guard.getOnFail());
        assertThrows(PreconditionFailedException.class, () -> guard.check(database, log, update, null));

        var sample = new RanChangeSet(seed(log, "seed-basic-010-user-competitor"), ChangeSet.ExecType.EXECUTED, 1);
        when(database.getRanChangeSet(argThat(sample::isSameAs))).thenReturn(sample);
        guard.check(database, log, update, null);
    }
}
