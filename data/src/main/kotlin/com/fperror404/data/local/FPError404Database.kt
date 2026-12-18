package com.fperror404.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fperror404.data.local.dao.AssetDao
import com.fperror404.data.local.dao.EvidenceDao
import com.fperror404.data.local.dao.FindingDao
import com.fperror404.data.local.dao.GeoLocationHistoryDao
import com.fperror404.data.local.dao.ProviderResultDao
import com.fperror404.data.local.dao.RiskAssessmentDao
import com.fperror404.data.local.dao.ScanRunDao
import com.fperror404.data.local.dao.SpamLogDao
import com.fperror404.data.local.entity.AssetEntity
import com.fperror404.data.local.entity.EvidenceEntity
import com.fperror404.data.local.entity.ExcludedFindingEntity
import com.fperror404.data.local.entity.FindingEntity
import com.fperror404.data.local.entity.GeoLocationHistoryEntity
import com.fperror404.data.local.entity.ProviderResultEntity
import com.fperror404.data.local.entity.RiskAssessmentEntity
import com.fperror404.data.local.entity.RiskContributionEntity
import com.fperror404.data.local.entity.ScanRunEntity
import com.fperror404.data.local.entity.ScanRunFindingCrossRef
import com.fperror404.data.local.entity.SpamLogEntity

@Database(
    entities = [
        AssetEntity::class,
        ScanRunEntity::class,
        ProviderResultEntity::class,
        FindingEntity::class,
        ScanRunFindingCrossRef::class,
        EvidenceEntity::class,
        RiskAssessmentEntity::class,
        RiskContributionEntity::class,
        ExcludedFindingEntity::class,
        GeoLocationHistoryEntity::class,
        SpamLogEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class FPError404Database : RoomDatabase() {
    abstract fun assetDao(): AssetDao
    abstract fun scanRunDao(): ScanRunDao
    abstract fun providerResultDao(): ProviderResultDao
    abstract fun findingDao(): FindingDao
    abstract fun geoLocationHistoryDao(): GeoLocationHistoryDao
    abstract fun spamLogDao(): SpamLogDao
    abstract fun evidenceDao(): EvidenceDao
    abstract fun riskAssessmentDao(): RiskAssessmentDao

    companion object {
        const val DATABASE_NAME = "fp-error404.db"

        /**
         * Creates a persistent database. Keep the returned instance in the app's
         * application-level dependency container; tests should use inMemoryDatabaseBuilder.
         * No destructive migration fallback is configured.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE scan_run_findings " +
                        "ADD COLUMN position INTEGER NOT NULL DEFAULT 0",
                )
                // Preserve the existing relation insertion order while upgrading.
                db.execSQL(
                    """
                    UPDATE scan_run_findings
                    SET position = (
                        SELECT COUNT(*) - 1
                        FROM scan_run_findings AS earlier
                        WHERE earlier.scanRunId = scan_run_findings.scanRunId
                          AND earlier.rowid <= scan_run_findings.rowid
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS " +
                        "index_scan_run_findings_scanRunId_position " +
                        "ON scan_run_findings(scanRunId, position)",
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE assets ADD COLUMN geoCountry TEXT")
                db.execSQL("ALTER TABLE assets ADD COLUMN geoCity TEXT")
                db.execSQL("ALTER TABLE assets ADD COLUMN geoIsp TEXT")
                db.execSQL("ALTER TABLE assets ADD COLUMN geoTimezone TEXT")
                db.execSQL(
                    "ALTER TABLE assets ADD COLUMN ipLookupStatus TEXT NOT NULL " +
                        "DEFAULT 'NOT_REQUESTED'",
                )
                db.execSQL("ALTER TABLE assets ADD COLUMN ipLookupAtEpochMillis INTEGER")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `geo_location_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `accuracyMeters` REAL,
                        `provider` TEXT NOT NULL,
                        `capturedAtEpochMillis` INTEGER NOT NULL
                    )""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS " +
                        "`index_geo_location_history_capturedAtEpochMillis` " +
                        "ON `geo_location_history` (`capturedAtEpochMillis`)",
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN deviceManufacturer TEXT")
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN deviceModel TEXT")
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN androidVersion TEXT")
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN operatorName TEXT")
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN networkType TEXT")
                db.execSQL("ALTER TABLE geo_location_history ADD COLUMN screenResolution TEXT")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS `spam_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `sender` TEXT NOT NULL,
                        `snippet` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )""".trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_spam_logs_timestamp` " +
                        "ON `spam_logs` (`timestamp`)",
                )
            }
        }

        /** Every migration, in order. Shared by [create] and the upgrade tests. */
        internal val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
        )

        fun create(context: Context): FPError404Database =
            Room.databaseBuilder(
                context.applicationContext,
                FPError404Database::class.java,
                DATABASE_NAME,
            )
                .addMigrations(*ALL_MIGRATIONS)
                .build()
    }
}
