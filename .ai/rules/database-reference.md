---
paths:
  - "app/backend/src/main/resources/db.changelog/**"
  - "app/backend/src/main/java/com/arbitaja/backend/common/config/SeedChangeLogCustomizer.java"
  - "app/backend/src/main/java/com/arbitaja/backend/common/config/AdminSeedPasswordCheck.java"
  - "app/docker-build/arbitaja.sql"
  - "app/docker-build/postgres.dockerfile"
  - "docs/database/**"
---

# Database schema

Compare the [database diagram](../../docs/database/README.md) with the Liquibase schema and each module that maps the tables. See the [database rules](database.md) for implementation changes.
