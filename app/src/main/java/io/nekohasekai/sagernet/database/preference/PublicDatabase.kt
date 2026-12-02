// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dev.matrix.roomigrant.GenerateRoomMigrations
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.SagerNet
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

@Database(entities = [KeyValuePair::class], version = 1)
@GenerateRoomMigrations
abstract class PublicDatabase : RoomDatabase() {
    companion object {
        val instance by lazy {
            SagerNet.application.getDatabasePath(Key.DB_PROFILE).parentFile?.mkdirs()
            Room.databaseBuilder(SagerNet.application, PublicDatabase::class.java, Key.DB_PUBLIC)
                // L6: TRUNCATE stays on purpose. WAL is deferred until the
                // backup flow is verified for it: BackupRestore ATTACHes this
                // file and hard-checks journal_mode=TRUNCATE, and the export
                // path does not handle -wal/-shm sidecar files. Revisit only
                // after backup/multiprocess verification.
                .setJournalMode(JournalMode.TRUNCATE)
                // L6 phase 1: main-thread queries stay allowed for now.
                // RoomPreferenceDataStore reads are cache-served after
                // warm-up, but its miss fallback can still sync-query from
                // the caller's thread, and several direct DAO call sites
                // (group editor preparation, backup export/import,
                // DataStore.clashApiSecret) are not cache-covered yet.
                // Removing this is a follow-up phase once every remaining
                // synchronous path is cache-covered or moved off the main
                // thread; removing it now would crash those call sites.
                .allowMainThreadQueries()
                .enableMultiInstanceInvalidation()
                .setQueryExecutor(java.util.concurrent.Executors.newFixedThreadPool(2))
                .build()
        }

        val kvPairDao get() = instance.keyValuePairDao()
    }

    abstract fun keyValuePairDao(): KeyValuePair.Dao

}
