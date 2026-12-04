package io.nekohasekai.sagernet.bg

import kotlinx.coroutines.Job
import org.junit.Assert.*
import org.junit.Test

class ExitQueryGateTest {
    @Test fun `changing exit cancels the active query and retires queued lookups`() {
        var switching = false
        var cleared = 0
        val gate = ExitQueryGate({ switching }) { cleared++ }
        val oldGeneration = gate.generation
        val oldJob = Job()
        assertTrue(gate.admit(oldGeneration, oldJob))
        switching = true
        gate.invalidate()
        assertTrue(oldJob.isCancelled)
        assertEquals(1, cleared)
        assertFalse(gate.admit(gate.generation, Job()))
        switching = false
        assertFalse(gate.admit(oldGeneration, Job()))
        val newJob = Job()
        assertTrue(gate.admit(gate.generation, newJob))
        gate.release(oldJob)
        gate.invalidate()
        assertTrue(newJob.isCancelled)
        assertEquals(2, cleared)
    }
}
