// @author 雾晚
package io.nekohasekai.sagernet.bg.proto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** R3: the controller port is chosen once, persisted, and only reselected on conflict. */
class ClashControllerPortSelectorTest {
    private class Store(var value: Int = 0)

    @Test
    fun firstRunKeepsLegacyPortWhenItIsFree() {
        val store = Store()
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { true },
            randomPort = { 30000 },
        )
        assertEquals(9090, selector.current())
        assertEquals(9090, store.value)
    }

    @Test
    fun firstRunPicksAndPersistsARandomPortWhenLegacyPortIsTaken() {
        val store = Store()
        val probes = mutableListOf<Int>()
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { port -> probes += port; port != 9090 },
            randomPort = { 30000 },
        )
        assertEquals(30000, selector.current())
        assertEquals(30000, store.value)
        assertEquals(listOf(9090, 30000), probes)
    }

    @Test
    fun aStoredPortIsTrustedWithoutProbing() {
        val store = Store(41234)
        var probes = 0
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { probes++; true },
            randomPort = { 30000 },
        )
        assertEquals(41234, selector.current())
        assertEquals(41234, selector.current())
        assertEquals(0, probes)
    }

    @Test
    fun reselectMovesToAFreeRandomPortAndPersistsIt() {
        val store = Store(41234)
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { true },
            randomPort = { 45678 },
        )
        assertEquals(45678, selector.reselect())
        assertEquals(45678, store.value)
        assertNotEquals(ClashControllerPortSelector.LEGACY_PORT, store.value)
    }

    @Test
    fun rejectsRandomCandidatesOutsideTheHighRange() {
        val store = Store()
        val candidates = ArrayDeque(listOf(9090, 1024, 65535, 30001))
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { port -> port != 9090 },
            randomPort = { candidates.removeFirst() },
        )
        assertEquals(30001, selector.current())
    }

    @Test
    fun failsClosedWhenNoRandomPortIsFree() {
        val store = Store()
        val selector = ClashControllerPortSelector(
            readStored = { store.value },
            writeStored = { store.value = it },
            isFree = { false },
            randomPort = { 30000 },
        )
        val error = assertThrows(IOException::class.java) { selector.current() }
        assertTrue(error.message.orEmpty().contains("no free loopback port"))
        assertEquals(0, store.value)
    }
}
