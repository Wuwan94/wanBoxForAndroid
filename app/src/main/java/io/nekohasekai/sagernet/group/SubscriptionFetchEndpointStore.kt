// SPDX-License-Identifier: GPL-3.0-or-later
package io.nekohasekai.sagernet.group

import io.nekohasekai.sagernet.SagerNet
import java.io.File
import java.io.IOException

/**
 * Keeps the current generation's subscription fetch endpoint.
 *
 * The endpoint lives in a private app file instead of DataStore on purpose:
 * DataStore settings are part of portable backups, and credentials must never
 * leave the device through a backup, a diagnostics package or an exported
 * configuration. The file is readable by this app only.
 */
object SubscriptionFetchEndpointStore {

    private const val FILE_NAME = "sub-fetch-endpoint"

    private val file: File get() = File(SagerNet.application.filesDir, FILE_NAME)

    /** Generates and stores a new generation. Called whenever a runtime config is built. */
    @Synchronized
    fun rotate(excludedPorts: Set<Int> = emptySet()): SubscriptionFetchEndpoint {
        val endpoint = SubscriptionFetchCredentials.generate(excludedPorts = excludedPorts)
        write(endpoint)
        return endpoint
    }

    /** The generation the running core was configured with, or `null` when unknown. */
    @Synchronized
    fun load(): SubscriptionFetchEndpoint? = read()

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun write(endpoint: SubscriptionFetchEndpoint) {
        val target = file
        val parent = target.parentFile ?: throw IOException("no files directory")
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("cannot create files directory")
        val part = File(parent, target.name + ".part")
        part.writeText(
            "${endpoint.port}\n${endpoint.username}\n${endpoint.password}\n",
            Charsets.US_ASCII,
        )
        restrict(part)
        if (!part.renameTo(target)) {
            target.delete()
            if (!part.renameTo(target)) {
                part.delete()
                throw IOException("cannot store the subscription fetch endpoint")
            }
        }
        restrict(target)
    }

    private fun read(): SubscriptionFetchEndpoint? {
        val target = file
        if (!target.isFile) return null
        val lines = runCatching { target.readLines(Charsets.US_ASCII) }.getOrNull() ?: return null
        if (lines.size < 3) return null
        val port = lines[0].trim().toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val username = lines[1].trim()
        val password = lines[2].trim()
        if (username.isEmpty() || password.isEmpty()) return null
        return SubscriptionFetchEndpoint(port, username, password)
    }

    private fun restrict(target: File) {
        // Owner-only on every platform that models POSIX modes; a no-op elsewhere.
        target.setReadable(false, false)
        target.setWritable(false, false)
        target.setReadable(true, true)
        target.setWritable(true, true)
    }
}
