// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import dev.matrix.roomigrant.GenerateRoomMigrations
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.SagerNet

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
                // P2-12: main-thread queries are no longer allowed.
                // RoomPreferenceDataStore never queries on the main thread
                // (cache + ordered deferred writes), clashApiSecret is cached
                // and warmed off the main thread, and the remaining direct
                // DAO callers run on IO or through DatabaseThreads.
                .enableMultiInstanceInvalidation()
                .openHelperFactory(RoomTxOpenHelperFactory("public"))
                .setQueryExecutor(java.util.concurrent.Executors.newFixedThreadPool(2))
                .build()
        }

        val kvPairDao get() = instance.keyValuePairDao()
    }

    abstract fun keyValuePairDao(): KeyValuePair.Dao

}
