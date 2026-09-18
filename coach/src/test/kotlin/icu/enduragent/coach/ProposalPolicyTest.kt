package icu.enduragent.coach

import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking

class ProposalPolicyTest {
    @Test
    fun secondTakeSameNonceDoesNotWriteAgain() = runBlocking {
        val store = InMemoryRecordLog()
        val clock = FixedClock(Instant.parse("1998-06-13T06:00:00Z"), ZoneId.of("Europe/Amsterdam"))
        val date = CivilDate.parse("1998-06-14")!!
        val draft = ChatCalendarCreate(
            date = date,
            name = "Endurance",
            description = "Warmup",
            type = CalendarEventType.Ride,
            externalId = ChatExternalID(date, "endurance"),
            tags = listOf(IntervalsPolicy.COACH_TAG),
        )
        val input = GatedToolInput.CreateWorkout(date, "Endurance", "Warmup", draft)
        val pending = ProposalPolicy.propose(
            chatId = ChatID.MAIN,
            tool = CREATE_WORKOUT_TOOL,
            input = input,
            summary = ProposalPolicy.summary(input),
            description = "Warmup",
            now = clock.now(),
            store = store,
            clock = clock,
        )
        var writes = 0
        val first = ProposalPolicy.take(ChatID.MAIN, pending.nonce, store, clock) { writes += 1 }
        val second = ProposalPolicy.take(ChatID.MAIN, pending.nonce, store, clock) { writes += 1 }
        assertIs<ProposalLookup.Found>(first)
        assertEquals(ProposalLookup.None, second)
        assertEquals(1, writes)
    }
}
