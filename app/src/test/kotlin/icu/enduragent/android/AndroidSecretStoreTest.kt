package icu.enduragent.android

import icu.enduragent.coach.Credits
import icu.enduragent.coach.GrantAbsence
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.StarterGrant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class AndroidSecretStoreTest {
    @Test
    fun persistsCreditsAthleteIdAndOpenRouterKey() {
        val prefs = MapStringStore()
        val first = AndroidSecretStore(prefs)
        val athlete = first.creditsAthleteId()
        first.storeOpenRouterKey(OpenRouterKey("sk-or-stored"))
        val second = AndroidSecretStore(prefs)
        assertEquals(athlete.lowercased(), second.creditsAthleteId().lowercased())
        assertEquals("sk-or-stored", second.openRouterKey()?.secret)
        assertEquals("OpenRouterKey(redacted)", second.openRouterKey().toString())
        assertTrue("sk-or-stored" in prefs.values.values)
        assertTrue(prefs.values.keys.none { it.contains("grant", ignoreCase = true) })
    }
}

class EncryptedGrantAttemptStoreTest {
    @Test
    fun roundTripPreparedAndTerminalWithoutAKey() {
        val prefs = MapStringStore()
        val store = EncryptedGrantAttemptStore(prefs)
        val id = GrantAttemptId.parse("19980613-0000-4000-8000-000000000099")!!
        store.save(GrantAttempt.Prepared(id))
        val prepared = store.load()
        assertIs<GrantAttempt.Prepared>(prepared)
        assertEquals(id, prepared.attemptId)
        store.save(
            GrantAttempt.Terminal(
                StarterGrant.Line(Chrome.starterCredits(200), Credits(200)),
            ),
        )
        val terminal = store.load()
        assertIs<GrantAttempt.Terminal>(terminal)
        val line = terminal.grant
        assertIs<StarterGrant.Line>(line)
        assertEquals("200 credits", line.text)
        assertEquals(200, line.credits?.units)
        assertTrue(prefs.values.values.none { it.startsWith("sk-or") })
        assertTrue("openrouter.key" !in prefs.values.keys)
        store.save(
            GrantAttempt.Terminal(
                StarterGrant.Unavailable(GrantAbsence.AlreadyGranted, Chrome.STARTER_ALREADY_USED),
            ),
        )
        val blocked = store.load()
        assertIs<GrantAttempt.Terminal>(blocked)
        val missing = blocked.grant
        assertIs<StarterGrant.Unavailable>(missing)
        assertEquals(GrantAbsence.AlreadyGranted, missing.reason)
        assertEquals(Chrome.STARTER_ALREADY_USED, missing.athleteLine)
    }
}

class PlayIntegrityAttestorTest {
    @Test
    fun zeroProjectNumberDoesNotRequestAToken() {
        runBlocking {
            var called = false
            val attestor = PlayIntegrityAttestor(0L) { called = true; "token" }
            assertFails { attestor.attest(GrantAttemptId.allocate()) }
            assertTrue(!called)
        }
    }

    @Test
    fun attestParsesThePlayToken() {
        runBlocking {
            val attempt = GrantAttemptId.parse("19980613-0000-4000-8000-000000000099")!!
            var nonce: String? = null
            val attestor = PlayIntegrityAttestor(123L) { value ->
                nonce = value
                "play-token"
            }
            val token = attestor.attest(attempt)
            assertEquals(attempt.playNonce(), nonce)
            assertEquals("play-token", token.asWire())
            assertEquals("IntegrityToken(redacted)", token.toString())
        }
    }
}
