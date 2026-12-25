// @author 雾晚
package io.nekohasekai.sagernet.database.preference

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import java.util.WeakHashMap

/**
 * Bridges Room transaction boundaries (runInTransaction and withTransaction both call
 * SupportSQLiteDatabase beginTransaction/setTransactionSuccessful/endTransaction) to
 * per-database [PreferenceTransactionScope] instances used by [RoomPreferenceDataStore].
 */
object RoomTransactionTracker {
    private val scopesByHelper = WeakHashMap<SupportSQLiteOpenHelper, PreferenceTransactionScope>()

    @Synchronized
    fun register(helper: SupportSQLiteOpenHelper, scope: PreferenceTransactionScope) {
        scopesByHelper[helper] = scope
    }

    @Synchronized
    fun forDatabase(database: RoomDatabase?): PreferenceTransactionScope? =
        database?.let { scopesByHelper[it.openHelper] }

    /**
     * Ends the database transaction, then the tracked scope exactly once. Only a normal
     * return from [endDb] counts as committed; if it throws (commit failed and SQLite rolled
     * back), the scope runs rollback callbacks only and the original exception propagates.
     */
    internal fun endTracked(scope: PreferenceTransactionScope, endDb: () -> Unit) {
        var committed = false
        try {
            endDb()
            committed = true
        } finally {
            scope.end(committed)
        }
    }
}

/** OpenHelper factory installed on Room builders so transaction boundaries feed RoomTransactionTracker. */
class RoomTxOpenHelperFactory(
    private val tag: String,
    private val delegateFactory: SupportSQLiteOpenHelper.Factory = FrameworkSQLiteOpenHelperFactory(),
) : SupportSQLiteOpenHelper.Factory {

    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
        val scope = PreferenceTransactionScope()
        val helper = TrackingOpenHelper(delegateFactory.create(configuration), scope)
        RoomTransactionTracker.register(helper, scope)
        return helper
    }

    private inner class TrackingOpenHelper(
        private val delegate: SupportSQLiteOpenHelper,
        private val scope: PreferenceTransactionScope,
    ) : SupportSQLiteOpenHelper by delegate {

        @Volatile
        private var wrappedDb: SupportSQLiteDatabase? = null

        private fun wrap(db: SupportSQLiteDatabase): SupportSQLiteDatabase {
            wrappedDb?.let { return it }
            return synchronized(this) {
                wrappedDb ?: object : SupportSQLiteDatabase by db {
                    override fun beginTransaction() {
                        db.beginTransaction()
                        scope.begin()
                    }

                    override fun beginTransactionNonExclusive() {
                        db.beginTransactionNonExclusive()
                        scope.begin()
                    }

                    override fun beginTransactionReadOnly() {
                        db.beginTransactionReadOnly()
                        scope.begin()
                    }

                    override fun setTransactionSuccessful() {
                        db.setTransactionSuccessful()
                        scope.setSuccessful()
                    }

                    override fun endTransaction() {
                        RoomTransactionTracker.endTracked(scope) { db.endTransaction() }
                    }
                }.also { wrappedDb = it }
            }
        }

        override val writableDatabase: SupportSQLiteDatabase
            get() = wrap(delegate.writableDatabase)

        override val readableDatabase: SupportSQLiteDatabase
            get() = wrap(delegate.readableDatabase)
    }
}
