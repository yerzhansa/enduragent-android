package icu.enduragent.coach

import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking

class ChatMailboxTest {
    @Test
    fun secondSendDoesNotInterleaveWhileFirstStreams() = runBlocking {
        val transport = FakeModelTransport()
        transport.requestDelay = 80.milliseconds
        transport.script = listOf(
            TransportEvent.TextDelta("first"),
            TransportEvent.Finished("stop"),
            TransportEvent.TextDelta("second"),
            TransportEvent.Finished("stop"),
        )
        val mailbox = mailbox(transport)
        val language = LanguagePreference("en", null)
        val order = mutableListOf<String>()
        val first = async {
            mailbox.send("one", language).collect { event ->
                when (event) {
                    is CoachEvent.TextDelta -> order += "1:${event.delta}"
                    CoachEvent.Finished -> order += "1:done"
                    else -> Unit
                }
            }
        }
        delay(20)
        val second = async {
            mailbox.send("two", language).collect { event ->
                when (event) {
                    is CoachEvent.TextDelta -> order += "2:${event.delta}"
                    CoachEvent.Finished -> order += "2:done"
                    else -> Unit
                }
            }
        }
        first.await()
        second.await()
        assertEquals(listOf("1:first", "1:done", "2:second", "2:done"), order)
    }

    private fun mailbox(transport: FakeModelTransport): ChatMailbox {
        val store = InMemoryRecordLog()
        val clock = FixedClock(Instant.parse("1998-06-13T06:00:00Z"), ZoneId.of("Europe/Amsterdam"))
        val intervals = FakeIntervalsClient("Ada", 250)
        val tools = ToolRuntime(intervals, store, clock)
        val runner = TurnRunner(transport, intervals, store, clock, tools)
        return ChatMailbox(ChatID.MAIN, runner, store, clock, transport)
    }
}
