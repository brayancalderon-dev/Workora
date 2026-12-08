package com.workora.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.workora.app.data.local.dao.HiringRoomDao
import com.workora.app.data.local.dao.ProfileDao
import com.workora.app.data.local.dao.TargetCompanyDao
import com.workora.app.data.local.dao.TargetVacancyAnalysisDao
import com.workora.app.data.local.dao.VacancyDao
import com.workora.app.data.local.entity.HiringRoomJobEntity
import com.workora.app.data.local.entity.ProfileEntity
import com.workora.app.data.local.entity.TargetCompanyEntity
import com.workora.app.data.local.entity.TargetVacancyAnalysisEntity
import com.workora.app.data.local.entity.VacancyEntity

@Database(
    entities = [
        ProfileEntity::class,
        VacancyEntity::class,
        HiringRoomJobEntity::class,
        TargetCompanyEntity::class,
        TargetVacancyAnalysisEntity::class
    ],
    version = 10,
    exportSchema = false
)
abstract class WorkoraDatabase : RoomDatabase() {
    abstract val profileDao: ProfileDao
    abstract val vacancyDao: VacancyDao
    abstract val hiringRoomDao: HiringRoomDao
    abstract val targetCompanyDao: TargetCompanyDao
    abstract val targetVacancyAnalysisDao: TargetVacancyAnalysisDao

    companion object {
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vacancies ADD COLUMN companyName TEXT")
                db.execSQL("ALTER TABLE vacancies ADD COLUMN analysisSummary TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE vacancies ADD COLUMN analysisStatus TEXT NOT NULL DEFAULT 'Analizado'")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS target_companies (" +
                            "id TEXT NOT NULL PRIMARY KEY, " +
                            "name TEXT NOT NULL, " +
                            "jobPortalUrl TEXT NOT NULL, " +
                            "createdAt INTEGER NOT NULL DEFAULT 0)"
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS target_vacancy_analysis (" +
                            "vacancyId TEXT NOT NULL PRIMARY KEY, " +
                            "roleSummary TEXT NOT NULL, " +
                            "responsibilitiesJson TEXT NOT NULL, " +
                            "requirementsJson TEXT NOT NULL, " +
                            "technologiesJson TEXT NOT NULL, " +
                            "matchesWithCvJson TEXT NOT NULL, " +
                            "pointsToStrengthenJson TEXT NOT NULL, " +
                            "analyzedAtTimestamp INTEGER NOT NULL DEFAULT 0)"
                )
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE target_vacancy_analysis ADD COLUMN matchScore INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE target_vacancy_analysis ADD COLUMN requiredDegree TEXT NOT NULL DEFAULT 'No especificada'")
                db.execSQL("ALTER TABLE target_vacancy_analysis ADD COLUMN recommendationText TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}
