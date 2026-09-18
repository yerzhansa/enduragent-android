package icu.enduragent.coach

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IdentityTest {
    @Test
    fun chatIdRejectsDesktopAndPlanPrefix() {
        assertNull(ChatID.parse(""))
        assertNull(ChatID.parse("desktop"))
        assertNull(ChatID.parse("plan:week"))
        assertEquals("main", ChatID.MAIN.raw)
        assertTrue(ChatID.allocate().raw != ChatID.MAIN.raw)
    }

    @Test
    fun identitiesAreDistinctTypes() {
        val device = DeviceID.allocate()
        val athlete = CreditsAthleteId.allocate()
        assertTrue(device.raw != athlete.lowercased())
        assertEquals("0", IntervalsAthletePath.ACCOUNT.raw)
    }

    @Test
    fun visibleSlashOmitsPlan() {
        assertEquals(
            listOf(SlashCommand.Review, SlashCommand.Status, SlashCommand.Workout, SlashCommand.Language),
            SlashCommand.visible,
        )
        assertEquals(SlashCommand.Plan, SlashRouting.parse("/plan foo"))
        assertEquals(SlashCommand.Review, SlashRouting.parse("/review"))
        assertNull(SlashRouting.parse("hello /review"))
        assertTrue(slashListVisible("/rev"))
        assertTrue(!slashListVisible("/review "))
    }
}
