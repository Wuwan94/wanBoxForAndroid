package moe.matsuri.nb4a

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.nekohasekai.sagernet.SagerNet
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.RoomTxOpenHelperFactory
import java.util.concurrent.Executors

@Database(entities = [KeyValuePair::class], version = 1)
abstract class TempDatabase : RoomDatabase() {

    companion object {
        // 固定 2 线程：内存库查询本身很短，用协程逐条起任务会在大批量写入时造成调度风暴
        private val queryExecutor = Executors.newFixedThreadPool(2) { runnable ->
            Thread(runnable, "temp-db-query")
        }

        @Suppress("EXPERIMENTAL_API_USAGE")
        private val instance by lazy {
            Room.inMemoryDatabaseBuilder(SagerNet.application, TempDatabase::class.java)
                // P2-12: no main-thread queries; profileCacheStore defers main-thread writes.
                .fallbackToDestructiveMigration()
                .setQueryExecutor(queryExecutor)
                .openHelperFactory(RoomTxOpenHelperFactory("temp"))
                .build()
        }

        val profileCacheDao get() = instance.profileCacheDao()

        fun roomDatabase(): TempDatabase = instance

    }

    abstract fun profileCacheDao(): KeyValuePair.Dao
}