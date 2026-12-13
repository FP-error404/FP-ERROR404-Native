package com.fperror404.data.local

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.fperror404.data.local.entity.SpamLogEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Upgrade tests for every migration path into the current schema (version 6).
 *
 * Each test builds a database in the exact shape of an old schema version with plain SQL, fills
 * it with sample rows, then opens it through Room with the real migrations. Room validates the
 * migrated schema against the current entities while opening, so a wrong migration fails here
 * with "Migration didn't properly handle ...", and the assertions check that user data survived.
 *
 * The old shapes are derived from the migration code: v1 is the v2 schema without
 * scan_run_findings.position, v2 -> v3 added the assets geo columns, v3 -> v4 added
 * geo_location_history, v4 -> v5 added its device columns.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FPError404MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseName = "migration-test.db"
    private var room: FPError404Database? = null

    @Before
    fun setUp() {
        context.deleteDatabase(databaseName)
    }

    @After
    fun tearDown() {
        room?.close()
        context.deleteDatabase(databaseName)
    }

    @Test fun upgradeFromVersion1() = upgradeAndVerify(1)

    @Test fun upgradeFromVersion2() = upgradeAndVerify(2)

    @Test fun upgradeFromVersion3() = upgradeAndVerify(3)

    @Test fun upgradeFromVersion4() = upgradeAndVerify(4)

    @Test fun upgradeFromVersion5() = upgradeAndVerify(5)

    private fun upgradeAndVerify(fromVersion: Int) {
        createLegacyDatabase(fromVersion)

        val database = Room.databaseBuilder(context, FPError404Database::class.java, databaseName)
            .addMigrations(*FPError404Database.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        room = database
        val db = database.openHelper.writableDatabase // opens, migrates and validates the schema

        // Rows written under the old schema are still there.
        assertEquals(1L, db.scalar("SELECT COUNT(*) FROM assets WHERE id = 'asset-1' AND value = '8.8.8.8'"))
        assertEquals(1L, db.scalar("SELECT COUNT(*) FROM scan_runs WHERE id = 'run-1'"))
        assertEquals(3L, db.scalar("SELECT COUNT(*) FROM findings WHERE assetId = 'asset-1'"))
        assertEquals(1L, db.scalar("SELECT COUNT(*) FROM evidence WHERE findingId = 'finding-1'"))

        // 1 -> 2 backfills position in insertion order; later versions keep the stored values.
        assertEquals(
            listOf("finding-1" to 0L, "finding-2" to 1L, "finding-3" to 2L),
            db.rows("SELECT findingId, position FROM scan_run_findings WHERE scanRunId = 'run-1' ORDER BY position") {
                it.getString(0) to it.getLong(1)
            },
        )

        // 2 -> 3: existing assets get the default lookup status.
        assertEquals(
            "NOT_REQUESTED",
            db.rows("SELECT ipLookupStatus FROM assets WHERE id = 'asset-1'") { it.getString(0) }.single(),
        )

        // 3 -> 4 / 4 -> 5: history table exists, keeps old rows and gained the device columns.
        if (fromVersion >= 4) {
            assertEquals(
                1L,
                db.scalar("SELECT COUNT(*) FROM geo_location_history WHERE id = 1 AND deviceModel IS NULL"),
            )
        } else {
            assertEquals(0L, db.scalar("SELECT COUNT(*) FROM geo_location_history"))
        }

        // 5 -> 6: the spam log table is usable through its DAO.
        runBlocking {
            database.spamLogDao().insert(SpamLogEntity(sender = "Alice", snippet = "x", timestamp = 1L))
        }
        assertEquals(1L, db.scalar("SELECT COUNT(*) FROM spam_logs"))

        // Cascading foreign keys are intact and the file is healthy.
        assertEquals(0L, db.scalar("SELECT COUNT(*) FROM pragma_foreign_key_check"))
        assertEquals("ok", db.rows("PRAGMA integrity_check") { it.getString(0) }.single())
        assertTrue(database.openHelper.readableDatabase.version == 6)
    }

    // --- legacy fixtures ------------------------------------------------------------------

    private fun createLegacyDatabase(version: Int) {
        val file = context.getDatabasePath(databaseName)
        file.parentFile?.mkdirs()
        val legacy = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            legacyStatements(version).forEach(legacy::execSQL)
            legacy.version = version
        } finally {
            legacy.close()
        }
    }

    private fun legacyStatements(version: Int): List<String> = buildList {
        val assetExtraColumns = if (version >= 3) {
            ", `geoCountry` TEXT, `geoCity` TEXT, `geoIsp` TEXT, `geoTimezone` TEXT, " +
                "`ipLookupStatus` TEXT NOT NULL DEFAULT 'NOT_REQUESTED', `ipLookupAtEpochMillis` INTEGER"
        } else {
            ""
        }
        add(
            "CREATE TABLE `assets` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `value` TEXT NOT NULL, " +
                "`normalizedValue` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL, " +
                "`updatedAtEpochMillis` INTEGER NOT NULL$assetExtraColumns, PRIMARY KEY(`id`))",
        )
        add("CREATE UNIQUE INDEX `index_assets_type_normalizedValue` ON `assets` (`type`, `normalizedValue`)")
        add("CREATE INDEX `index_assets_updatedAtEpochMillis` ON `assets` (`updatedAtEpochMillis`)")

        add(
            "CREATE TABLE `scan_runs` (`id` TEXT NOT NULL, `assetId` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                "`startedAtEpochSecond` INTEGER NOT NULL, `startedAtNano` INTEGER NOT NULL, " +
                "`finishedAtEpochSecond` INTEGER, `finishedAtNano` INTEGER, `errorSummary` TEXT, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`assetId`) REFERENCES `assets`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_scan_runs_assetId` ON `scan_runs` (`assetId`)")
        add(
            "CREATE INDEX `index_scan_runs_startedAtEpochSecond_startedAtNano` " +
                "ON `scan_runs` (`startedAtEpochSecond`, `startedAtNano`)",
        )

        add(
            "CREATE TABLE `provider_results` (`id` TEXT NOT NULL, `scanRunId` TEXT NOT NULL, " +
                "`providerId` TEXT NOT NULL, `status` TEXT NOT NULL, `observedAtEpochSecond` INTEGER NOT NULL, " +
                "`observedAtNano` INTEGER NOT NULL, `summary` TEXT, `errorCode` TEXT, `durationMillis` INTEGER, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`scanRunId`) REFERENCES `scan_runs`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_provider_results_scanRunId` ON `provider_results` (`scanRunId`)")
        add("CREATE INDEX `index_provider_results_providerId` ON `provider_results` (`providerId`)")

        add(
            "CREATE TABLE `findings` (`id` TEXT NOT NULL, `assetId` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, `description` TEXT NOT NULL, `severity` TEXT NOT NULL, " +
                "`confidence` REAL NOT NULL, `detectedAtEpochSecond` INTEGER NOT NULL, " +
                "`detectedAtNano` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`assetId`) REFERENCES `assets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_findings_assetId` ON `findings` (`assetId`)")
        add("CREATE INDEX `index_findings_category` ON `findings` (`category`)")
        add("CREATE INDEX `index_findings_severity` ON `findings` (`severity`)")
        add(
            "CREATE INDEX `index_findings_detectedAtEpochSecond_detectedAtNano` " +
                "ON `findings` (`detectedAtEpochSecond`, `detectedAtNano`)",
        )

        val positionColumn = if (version >= 2) ", `position` INTEGER NOT NULL DEFAULT 0" else ""
        add(
            "CREATE TABLE `scan_run_findings` (`scanRunId` TEXT NOT NULL, `findingId` TEXT NOT NULL" +
                "$positionColumn, PRIMARY KEY(`scanRunId`, `findingId`), " +
                "FOREIGN KEY(`scanRunId`) REFERENCES `scan_runs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(`findingId`) REFERENCES `findings`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_scan_run_findings_findingId` ON `scan_run_findings` (`findingId`)")
        if (version >= 2) {
            add(
                "CREATE UNIQUE INDEX `index_scan_run_findings_scanRunId_position` " +
                    "ON `scan_run_findings` (`scanRunId`, `position`)",
            )
        }

        add(
            "CREATE TABLE `evidence` (`id` TEXT NOT NULL, `findingId` TEXT NOT NULL, `sourceId` TEXT NOT NULL, " +
                "`type` TEXT NOT NULL, `summary` TEXT NOT NULL, `observedAtEpochSecond` INTEGER NOT NULL, " +
                "`observedAtNano` INTEGER NOT NULL, `validationStatus` TEXT NOT NULL, `rawReference` TEXT, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`findingId`) REFERENCES `findings`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_evidence_findingId` ON `evidence` (`findingId`)")
        add("CREATE INDEX `index_evidence_validationStatus` ON `evidence` (`validationStatus`)")
        add(
            "CREATE INDEX `index_evidence_observedAtEpochSecond_observedAtNano` " +
                "ON `evidence` (`observedAtEpochSecond`, `observedAtNano`)",
        )

        add(
            "CREATE TABLE `risk_assessments` (`id` TEXT NOT NULL, `assetId` TEXT NOT NULL, " +
                "`scanRunId` TEXT NOT NULL, `score` INTEGER NOT NULL, `level` TEXT NOT NULL, " +
                "`algorithmVersion` TEXT NOT NULL, `assessedAtEpochSecond` INTEGER NOT NULL, " +
                "`assessedAtNano` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`assetId`) REFERENCES `assets`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(`scanRunId`) REFERENCES `scan_runs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_risk_assessments_assetId` ON `risk_assessments` (`assetId`)")
        add("CREATE UNIQUE INDEX `index_risk_assessments_scanRunId` ON `risk_assessments` (`scanRunId`)")

        add(
            "CREATE TABLE `risk_contributions` (`assessmentId` TEXT NOT NULL, `findingId` TEXT NOT NULL, " +
                "`severity` TEXT NOT NULL, `confidence` REAL NOT NULL, `effectiveScore` REAL NOT NULL, " +
                "PRIMARY KEY(`assessmentId`, `findingId`), " +
                "FOREIGN KEY(`assessmentId`) REFERENCES `risk_assessments`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(`findingId`) REFERENCES `findings`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_risk_contributions_findingId` ON `risk_contributions` (`findingId`)")

        add(
            "CREATE TABLE `excluded_findings` (`assessmentId` TEXT NOT NULL, `findingId` TEXT NOT NULL, " +
                "`reason` TEXT NOT NULL, PRIMARY KEY(`assessmentId`, `findingId`), " +
                "FOREIGN KEY(`assessmentId`) REFERENCES `risk_assessments`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE, " +
                "FOREIGN KEY(`findingId`) REFERENCES `findings`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )
        add("CREATE INDEX `index_excluded_findings_findingId` ON `excluded_findings` (`findingId`)")

        if (version >= 4) {
            val deviceColumns = if (version >= 5) {
                ", `deviceManufacturer` TEXT, `deviceModel` TEXT, `androidVersion` TEXT, " +
                    "`operatorName` TEXT, `networkType` TEXT, `screenResolution` TEXT"
            } else {
                ""
            }
            add(
                "CREATE TABLE `geo_location_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`latitude` REAL NOT NULL, `longitude` REAL NOT NULL, `accuracyMeters` REAL, " +
                    "`provider` TEXT NOT NULL, `capturedAtEpochMillis` INTEGER NOT NULL$deviceColumns)",
            )
            add(
                "CREATE INDEX `index_geo_location_history_capturedAtEpochMillis` " +
                    "ON `geo_location_history` (`capturedAtEpochMillis`)",
            )
            add(
                "INSERT INTO geo_location_history (id, latitude, longitude, accuracyMeters, provider, " +
                    "capturedAtEpochMillis) VALUES (1, 10.0, 20.0, 5.0, 'network', 1000)",
            )
        }

        // Sample data, written in the old schema's shape.
        add(
            "INSERT INTO assets (id, type, value, normalizedValue, createdAtEpochMillis, updatedAtEpochMillis) " +
                "VALUES ('asset-1', 'IP', '8.8.8.8', '8.8.8.8', 1, 2)",
        )
        add(
            "INSERT INTO scan_runs (id, assetId, status, startedAtEpochSecond, startedAtNano, " +
                "finishedAtEpochSecond, finishedAtNano, errorSummary) " +
                "VALUES ('run-1', 'asset-1', 'COMPLETED', 100, 0, 101, 0, NULL)",
        )
        (1..3).forEach { n ->
            add(
                "INSERT INTO findings (id, assetId, category, title, description, severity, confidence, " +
                    "detectedAtEpochSecond, detectedAtNano) VALUES ('finding-$n', 'asset-1', 'NETWORK', " +
                    "'Finding $n', 'Description $n', 'LOW', 0.5, 100, 0)",
            )
            if (version >= 2) {
                add(
                    "INSERT INTO scan_run_findings (scanRunId, findingId, position) " +
                        "VALUES ('run-1', 'finding-$n', ${n - 1})",
                )
            } else {
                add("INSERT INTO scan_run_findings (scanRunId, findingId) VALUES ('run-1', 'finding-$n')")
            }
        }
        add(
            "INSERT INTO evidence (id, findingId, sourceId, type, summary, observedAtEpochSecond, " +
                "observedAtNano, validationStatus, rawReference) " +
                "VALUES ('evidence-1', 'finding-1', 'src', 'TEXT', 'summary', 100, 0, 'VALID', NULL)",
        )
    }

    // --- tiny query helpers -------------------------------------------------------------------

    private fun SupportSQLiteDatabase.scalar(sql: String): Long =
        rows(sql) { it.getLong(0) }.single()

    private fun <T> SupportSQLiteDatabase.rows(
        sql: String,
        map: (android.database.Cursor) -> T,
    ): List<T> = query(sql).use { cursor ->
        buildList { while (cursor.moveToNext()) add(map(cursor)) }
    }
}
