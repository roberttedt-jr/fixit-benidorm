package com.fixit.benidorm.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.fixit.benidorm.data.local.dao.CategoryDao
import com.fixit.benidorm.data.local.dao.CommentDao
import com.fixit.benidorm.data.local.dao.IncidentDao
import com.fixit.benidorm.data.local.dao.PhotoDao
import com.fixit.benidorm.data.local.dao.StatisticsDao
import com.fixit.benidorm.data.local.dao.StatusChangeDao
import com.fixit.benidorm.data.local.dao.TechnicianDao
import com.fixit.benidorm.data.local.dao.UserDao
import com.fixit.benidorm.data.local.dao.ZoneDao
import com.fixit.benidorm.data.local.entity.Category
import com.fixit.benidorm.data.local.entity.Comment
import com.fixit.benidorm.data.local.entity.Incident
import com.fixit.benidorm.data.local.entity.Photo
import com.fixit.benidorm.data.local.entity.StatusChange
import com.fixit.benidorm.data.local.entity.Technician
import com.fixit.benidorm.data.local.entity.User
import com.fixit.benidorm.data.local.entity.Zone

@Database(
    entities = [
        User::class,
        Category::class,
        Zone::class,
        Technician::class,
        Incident::class,
        Photo::class,
        Comment::class,
        StatusChange::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class FixItDatabase : RoomDatabase() {
    abstract fun userDao(): UserDao
    abstract fun categoryDao(): CategoryDao
    abstract fun zoneDao(): ZoneDao
    abstract fun technicianDao(): TechnicianDao
    abstract fun incidentDao(): IncidentDao
    abstract fun photoDao(): PhotoDao
    abstract fun commentDao(): CommentDao
    abstract fun statusChangeDao(): StatusChangeDao
    abstract fun statisticsDao(): StatisticsDao

    companion object {
        const val DATABASE_NAME = "fixit_benidorm.db"

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE incidencia ADD COLUMN latitud REAL")
                db.execSQL("ALTER TABLE incidencia ADD COLUMN longitud REAL")
            }
        }

        fun build(context: Context, callback: Callback): FixItDatabase =
            Room.databaseBuilder(context.applicationContext, FixItDatabase::class.java, DATABASE_NAME)
                .addMigrations(MIGRATION_1_2)
                .addCallback(callback)
                .build()
    }
}
