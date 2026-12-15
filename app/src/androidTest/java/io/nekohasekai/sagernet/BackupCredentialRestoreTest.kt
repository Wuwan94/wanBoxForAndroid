package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.database.BackupRestore
import io.nekohasekai.sagernet.database.preference.KeyValuePair
import io.nekohasekai.sagernet.database.preference.PublicDatabase
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupCredentialRestoreTest {
    @Test fun olderBackupsCannotReplaceOrClearLocalCredentials() {
        val dao = PublicDatabase.kvPairDao
        val original = dao.all()
        val keys = listOf("clashApiSecret", Key.WEBDAV_USERNAME, Key.WEBDAV_PASSWORD, Key.MIXED_PASSWORD)
        try {
            keys.forEach { dao.put(KeyValuePair(it).put("local-value")) }
            val oldBackup = keys.map { KeyValuePair(it).put("backup-value") } + KeyValuePair(Key.MTU).put("1450")
            BackupRestore.apply(BackupRestore.Plan(null, null, null, oldBackup), false, false, true)
            keys.forEach { assertEquals("local-value", dao[it]?.string) }
            assertEquals("1450", dao[Key.MTU]?.string)
            BackupRestore.apply(BackupRestore.Plan(null, null, null, emptyList()), false, false, true)
            keys.forEach { assertEquals("local-value", dao[it]?.string) }
        } finally {
            BackupRestore.apply(BackupRestore.Plan(null, null, null, original), false, false, true)
            keys.forEach { key ->
                val saved = original.firstOrNull { it.key == key }
                if (saved == null) dao.delete(key) else dao.put(saved)
            }
        }
    }
}
