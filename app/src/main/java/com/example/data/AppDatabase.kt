package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File
import java.io.FileInputStream

@Database(entities = [SipAccount::class, Contact::class, CallLog::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao
    abstract fun callLogDao(): CallLogDao

    companion object {
        const val DB_NAME = "aerosip_client_db"
        private const val TAG = "AppDatabase"
        private val SQLITE_MAGIC_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        @Volatile
        private var INSTANCE: AppDatabase? = null

        @Volatile
        private var INSTANCE_APP: java.lang.ref.WeakReference<Context>? = null

        @Volatile
        var lastRecoveryOccurred: Boolean = false
            private set

        fun getDatabase(context: Context): AppDatabase {
            val appCtx = context.applicationContext ?: context
            val existing = INSTANCE
            if (existing != null && INSTANCE_APP?.get() === appCtx && existing.isOpen) {
                return existing
            }
            return synchronized(this) {
                val lockedExisting = INSTANCE
                if (lockedExisting != null && INSTANCE_APP?.get() === appCtx && lockedExisting.isOpen) {
                    lockedExisting
                } else {
                    try {
                        lockedExisting?.close()
                    } catch (_: Throwable) {}

                    // Pre-open integrity verification so corrupted disk files never cause persistent startup crashes
                    val recovered = sanitizeCorruptedDatabaseFilesIfNeeded(appCtx)
                    lastRecoveryOccurred = recovered

                    val instance = buildDatabase(appCtx)
                    INSTANCE = instance
                    INSTANCE_APP = java.lang.ref.WeakReference(appCtx)
                    instance
                }
            }
        }

        /**
         * Closes any active Room instance, purges corrupted SQLite + journal/WAL/SHM files,
         * and rebuilds a clean database so corruption is never persistent across app launches.
         */
        fun recoverIfCorrupted(context: Context): AppDatabase {
            val appCtx = context.applicationContext ?: context
            return synchronized(this) {
                try {
                    INSTANCE?.close()
                } catch (_: Throwable) {}
                INSTANCE = null
                INSTANCE_APP = null
                purgeDatabaseFiles(appCtx)
                lastRecoveryOccurred = true
                val rebuilt = buildDatabase(appCtx)
                INSTANCE = rebuilt
                INSTANCE_APP = java.lang.ref.WeakReference(appCtx)
                rebuilt
            }
        }

        /**
         * Verifies SQLite magic header and runs PRAGMA quick_check on an existing database file.
         * Returns true if the file does not yet exist or passes integrity verification.
         */
        internal fun isDatabaseFileHealthy(dbFile: File): Boolean {
            if (!dbFile.exists()) return true
            val size = dbFile.length()
            if (size == 0L) return true
            if (size < 100L) return false

            val header = ByteArray(SQLITE_MAGIC_HEADER.size)
            val bytesRead = try {
                FileInputStream(dbFile).use { it.read(header) }
            } catch (_: Throwable) {
                return false
            }
            if (bytesRead != SQLITE_MAGIC_HEADER.size || !header.contentEquals(SQLITE_MAGIC_HEADER)) {
                return false
            }

            var sqliteDb: SQLiteDatabase? = null
            return try {
                sqliteDb = SQLiteDatabase.openDatabase(
                    dbFile.path,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                )
                sqliteDb.rawQuery("PRAGMA quick_check", null).use { cursor ->
                    cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "SQLite integrity check failed for ${dbFile.name}: ${t.message}")
                false
            } finally {
                try {
                    sqliteDb?.close()
                } catch (_: Throwable) {}
            }
        }

        internal fun sanitizeCorruptedDatabaseFilesIfNeeded(context: Context): Boolean {
            val dbFile = context.getDatabasePath(DB_NAME)
            if (dbFile.exists() && !isDatabaseFileHealthy(dbFile)) {
                Log.w(TAG, "Corrupted database detected at ${dbFile.path}; purging for clean rebuild.")
                purgeDatabaseFiles(context)
                return true
            }
            // Remove orphaned WAL/SHM sidecars when main DB does not exist
            if (!dbFile.exists()) {
                val parent = dbFile.parentFile
                listOf("-wal", "-shm", "-journal").forEach { suffix ->
                    val orphan = File(parent, DB_NAME + suffix)
                    if (orphan.exists()) {
                        try { orphan.delete() } catch (_: Throwable) {}
                    }
                }
            }
            return false
        }

        internal fun purgeDatabaseFiles(context: Context) {
            try {
                context.deleteDatabase(DB_NAME)
            } catch (_: Throwable) {}
            val dbFile = context.getDatabasePath(DB_NAME)
            val parent = dbFile.parentFile
            listOf("", "-wal", "-shm", "-journal", "-backup").forEach { suffix ->
                val f = if (suffix.isEmpty()) dbFile else File(parent, DB_NAME + suffix)
                if (f.exists()) {
                    try { f.delete() } catch (_: Throwable) {}
                }
            }
        }

        private fun buildDatabase(appCtx: Context): AppDatabase {
            return Room.databaseBuilder(
                appCtx,
                AppDatabase::class.java,
                DB_NAME
            )
                // TRUNCATE avoids orphaned WAL/SHM sidecars after sudden power loss or process kill
                .setJournalMode(JournalMode.TRUNCATE)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
        }
    }
}
