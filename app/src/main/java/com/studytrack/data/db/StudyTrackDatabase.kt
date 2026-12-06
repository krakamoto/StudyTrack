package com.studytrack.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.studytrack.data.dao.ProjectDao
import com.studytrack.data.dao.TimeEntryDao
import com.studytrack.data.entities.ProjectEntity
import com.studytrack.data.entities.TimeEntryEntity

@Database(
    entities = [TimeEntryEntity::class, ProjectEntity::class],
    version = 2,
    exportSchema = false
)
abstract class StudyTrackDatabase : RoomDatabase() {
    abstract fun timeEntryDao(): TimeEntryDao
    abstract fun projectDao(): ProjectDao

    companion object {
        const val DATABASE_NAME = "studytrack.db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE projects ADD COLUMN targetMinutes INTEGER")
                db.execSQL("ALTER TABLE projects ADD COLUMN examDateEpochDay INTEGER")
            }
        }
    }
}
