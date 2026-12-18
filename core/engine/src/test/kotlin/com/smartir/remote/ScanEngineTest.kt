package com.smartir.remote

import com.smartir.remote.data.model.CommandDef
import com.smartir.remote.data.model.IrProfile
import com.smartir.remote.ir.IrEncoder
import com.smartir.remote.ir.IrException
import com.smartir.remote.ir.IrProtocol
import com.smartir.remote.ir.IrSignal
import com.smartir.remote.ir.IrTransmitter
import com.smartir.remote.scan.ScanEngine
import com.smartir.remote.scan.ScanStatus
import com.smartir.remote.scan.ScanTarget
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ScanEngineTest {
    private fun TestScope.tick() { advanceTimeBy(500); runCurrent() }

    private class Fake(val broken: Set<Int> = emptySet()) : IrTransmitter {
        override val isAvailable = true
        val sent = mutableListOf<IrSignal>()
        var calls = 0
        override fun transmit(signal: IrSignal) {
            if (calls++ in broken) throw IrException("refused")
            sent += signal
        }
    }

    private fun targets(n: Int) = (0 until n).map { i ->
        val p = IrProfile(
            "p$i", "B$i", categories = listOf("TV"), protocol = IrProtocol.NEC, address = i,
            commands = mapOf("VOLUME_UP" to CommandDef(code = 2)),
        )
        ScanTarget(p.id, p.brand, "", IrProtocol.NEC, "VOLUME_UP", IrEncoder.encode(p, p.commands.getValue("VOLUME_UP")))
    }

    private fun TestScope.engine(tx: IrTransmitter) =
        ScanEngine(tx, backgroundScope, StandardTestDispatcher(testScheduler), clock = { currentTime })

    @Test fun sendsOnePerPeriodThenFinishes() = runTest {
        val tx = Fake()
        val e = engine(tx)
        e.load(targets(3), 1000)
        assertEquals(0, tx.sent.size) // nothing is sent before START
        e.start(); runCurrent()
        assertEquals(1, tx.sent.size)
        advanceTimeBy(1001); runCurrent()
        assertEquals(2, tx.sent.size)
        advanceTimeBy(1000); runCurrent()
        assertEquals(3, tx.sent.size)
        advanceTimeBy(1500); runCurrent()
        assertEquals(ScanStatus.FINISHED, e.state.value.status)
        assertEquals(3, tx.sent.size)
    }

    @Test fun turboTestsAtLeastSixCodesPerSecond() = runTest {
        val tx = Fake()
        val e = engine(tx)
        e.load(targets(100), 150)
        e.start(); runCurrent()
        advanceTimeBy(5_000); runCurrent()
        assertTrue("sent ${tx.sent.size}", tx.sent.size in 30..36)
    }

    @Test fun signalsNeverOverlapEvenAtTheShortestPeriod() = runTest {
        val times = ArrayList<Long>()
        val scope = this
        val tx = object : IrTransmitter {
            override val isAvailable = true
            override fun transmit(signal: IrSignal) { times += scope.currentTime }
        }
        val e = engine(tx)
        val list = targets(20)
        e.load(list, 1)
        e.start(); runCurrent()
        advanceTimeBy(10_000); runCurrent()
        assertEquals(20, times.size)
        times.zipWithNext().forEachIndexed { i, (a, b) -> assertTrue(b - a >= list[i].signal.durationMs + ScanEngine.GAP_MS) }
    }

    @Test fun oneRefusedCodeIsSkipped() = runTest {
        val tx = Fake(broken = setOf(1))
        val e = engine(tx)
        e.load(targets(4), 1000)
        e.start(); runCurrent()
        advanceTimeBy(10_000); runCurrent()
        assertEquals(ScanStatus.FINISHED, e.state.value.status)
        assertEquals(3, tx.sent.size)
        assertEquals(1, e.state.value.skipped)
    }

    @Test fun deadTransmitterStopsTheScan() = runTest {
        val tx = Fake(broken = (0..100).toSet())
        val e = engine(tx)
        e.load(targets(50), 1000)
        e.start(); runCurrent()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(ScanStatus.ERROR, e.state.value.status)
        assertEquals(ScanEngine.MAX_FAILURES, tx.calls)
    }

    @Test fun foundStopsImmediatelyAndListsCandidates() = runTest {
        val tx = Fake()
        val e = engine(tx)
        e.load(targets(40), 200)
        e.start(); runCurrent()
        advanceTimeBy(2_050); runCurrent()
        val before = tx.sent.size
        e.found(); runCurrent()
        val s = e.state.value
        assertEquals(ScanStatus.FOUND, s.status)
        assertEquals((0 until before).toSet(), s.candidates.toSet())
        // 650 ms of reaction time at 200 ms per code: the fourth code from the end is the best guess
        assertEquals(before - 1 - 3, s.candidateIndex)
        advanceTimeBy(10_000); runCurrent()
        assertEquals(before, tx.sent.size)
        e.nextCandidate(); tick()
        assertEquals(before + 1, tx.sent.size)
        assertEquals(1, e.state.value.candidate)
        assertEquals(e.state.value.candidateIndex, e.state.value.sentIndex)
    }

    @Test fun slowScanSuggestsTheLastCodeFirst() = runTest {
        val e = engine(Fake())
        e.load(targets(10), 1000)
        e.start(); runCurrent()
        advanceTimeBy(3_100); runCurrent()
        e.found()
        assertEquals(e.state.value.sentIndex, e.state.value.candidateIndex)
    }

    @Test fun pauseResumeAndManualNavigation() = runTest {
        val tx = Fake()
        val e = engine(tx)
        e.load(targets(5), 1000)
        e.start(); runCurrent()
        e.pause(); tick()
        advanceTimeBy(5000); runCurrent()
        assertEquals(1, tx.sent.size) // paused: nothing more is sent
        e.next(); tick()
        assertEquals(1, e.state.value.sentIndex)
        e.retest(); tick()
        assertEquals(3, tx.sent.size)
        e.previous(); tick()
        assertEquals(0, e.state.value.sentIndex)
        e.resume(); tick()
        assertEquals(1, e.state.value.sentIndex) // resumes after the current index
        e.stop(); runCurrent()
        val n = tx.sent.size
        advanceTimeBy(10_000); runCurrent()
        assertEquals(n, tx.sent.size)
    }

    @Test fun emptyListDoesNotStart() = runTest {
        val tx = Fake()
        val e = engine(tx)
        e.load(emptyList(), 1000)
        e.start(); runCurrent()
        assertEquals(ScanStatus.IDLE, e.state.value.status)
        assertTrue(tx.sent.isEmpty())
    }
}
