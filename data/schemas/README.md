# Room schema snapshots

Room Gradle Plugin exports versioned schema JSON into this directory during Gradle compilation.
Run the **Bootstrap Gradle Wrapper and Room schema** GitHub Actions workflow once to generate the
Gradle Wrapper and the current database schema snapshot, then commit the generated files. CI
requires at least one tracked schema JSON and fails when a generated schema differs from the
committed snapshot.

Keep historical JSON snapshots for every released database version. Migration upgrade tests
remain an additional safety layer; they do not replace Room's schema snapshots.

Do not enable `fallbackToDestructiveMigration()`; future schema changes must use explicit Room
migrations.
