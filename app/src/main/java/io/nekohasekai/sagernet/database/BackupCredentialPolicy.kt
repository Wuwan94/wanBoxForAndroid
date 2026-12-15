package io.nekohasekai.sagernet.database

import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.database.preference.KeyValuePair

/** Credentials belong to this device, not to exported or imported settings. */
internal object BackupCredentialPolicy {
    val keys = setOf("clashApiSecret", Key.WEBDAV_USERNAME, Key.WEBDAV_PASSWORD, Key.MIXED_PASSWORD)
    fun exportable(settings: List<KeyValuePair>): List<KeyValuePair> = settings.filterNot { it.key in keys }
}
