package icu.enduragent.android

import icu.enduragent.coach.Credits
import icu.enduragent.coach.CreditsAthleteId
import icu.enduragent.coach.GrantAbsence
import icu.enduragent.coach.MemorySecretStore
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.StarterGrant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class IntegrityStarterMintTest {
    @Test
    fun playNonceIsUrlSafeBase64OfLowercasedUuid() {
        val id = GrantAttemptId.parse("19980613-0000-4000-8000-000000000099")!!
        assertEquals("MTk5ODA2MTMtMDAwMC00MDAwLTgwMDAtMDAwMDAwMDAwMDk5", id.playNonce())
        assertTrue('+' !in id.playNonce())
        assertTrue('/' !in id.playNonce())
        assertTrue('=' !in id.playNonce())
    }

    @Test
    fun integrityTokenIsRedactedAndRejectsEmpty() {
        assertNull(IntegrityToken.parse(""))
        assertEquals("IntegrityToken(redacted)", IntegrityToken.parse("play-token")!!.toString())
        assertEquals("/integrity-grant", IntegrityGrantPath.LIVE.raw)
    }

    @Test
    fun mintedWritesKeyAndSecondResolveDoesNotAttest() {
        runBlocking {
            val secrets = MemorySecretStore()
            val attempts = MemoryGrantAttemptStore()
            val attestor = CountingAttestor()
            val mint = IntegrityStarterMint(
                attestor = attestor,
                grants = ScriptedGrants(
                    IntegrityGrantResult.Minted(OpenRouterKey("sk-or-minted"), Credits(200)),
                ),
                secrets = secrets,
                attempts = attempts,
            )
            val first = mint.resolve()
            assertIs<StarterGrant.Line>(first)
            assertEquals("200 credits", first.text)
            assertEquals(200, first.credits?.units)
            assertEquals("sk-or-minted", secrets.openRouterKey()?.secret)
            assertEquals(1, attestor.calls)
            val second = mint.resolve()
            assertEquals(first, second)
            assertEquals(1, attestor.calls)
            assertIs<GrantAttempt.Terminal>(attempts.load())
        }
    }

    @Test
    fun preparedAttemptIdIsReusedWhenAttestorThrows() {
        runBlocking {
            val attempts = MemoryGrantAttemptStore()
            val attestor = CountingAttestor(fail = true)
            val mint = IntegrityStarterMint(
                attestor = attestor,
                grants = ScriptedGrants(
                    IntegrityGrantResult.Minted(OpenRouterKey("sk-or-minted"), Credits(200)),
                ),
                secrets = MemorySecretStore(),
                attempts = attempts,
            )
            val grant = mint.resolve()
            assertIs<StarterGrant.Unavailable>(grant)
            assertEquals(GrantAbsence.PlayIntegrityUnavailable, grant.reason)
            val prepared = attempts.load()
            assertIs<GrantAttempt.Prepared>(prepared)
            attestor.fail = false
            val retried = mint.resolve()
            assertIs<StarterGrant.Line>(retried)
            assertEquals(2, attestor.calls)
            assertEquals(setOf(prepared.attemptId), attestor.ids.toSet())
        }
    }

    @Test
    fun storedKeyHealsCrashBeforeTerminalWithoutAttesting() {
        runBlocking {
            val secrets = MemorySecretStore()
            secrets.storeOpenRouterKey(OpenRouterKey("sk-or-healed"))
            val attestor = CountingAttestor()
            val mint = IntegrityStarterMint(
                attestor = attestor,
                grants = ScriptedGrants(
                    IntegrityGrantResult.Minted(OpenRouterKey("sk-or-other"), Credits(200)),
                ),
                secrets = secrets,
                attempts = MemoryGrantAttemptStore(),
            )
            val grant = mint.resolve()
            assertIs<StarterGrant.Line>(grant)
            assertEquals(Chrome.STARTER_READY, grant.text)
            assertEquals("sk-or-healed", secrets.openRouterKey()?.secret)
            assertEquals(0, attestor.calls)
        }
    }

    @Test
    fun alreadyGrantedWithoutKeyIsUnavailableCopy() {
        runBlocking {
            val mint = IntegrityStarterMint(
                attestor = CountingAttestor(),
                grants = ScriptedGrants(IntegrityGrantResult.AlreadyGranted),
                secrets = MemorySecretStore(),
                attempts = MemoryGrantAttemptStore(),
            )
            val grant = mint.resolve()
            assertIs<StarterGrant.Unavailable>(grant)
            assertEquals(GrantAbsence.AlreadyGranted, grant.reason)
            assertEquals(Chrome.STARTER_ALREADY_USED, grant.athleteLine)
        }
    }
}

class CountingAttestor(
    var fail: Boolean = false,
) : IntegrityAttestor {
    var calls: Int = 0
    val ids = mutableListOf<GrantAttemptId>()

    override suspend fun attest(attemptId: GrantAttemptId): IntegrityToken {
        calls += 1
        ids += attemptId
        if (fail) error("play unavailable")
        return IntegrityToken.parse("pi-test")!!
    }
}

class ScriptedGrants(
    private val result: IntegrityGrantResult,
    var calls: Int = 0,
) : IntegrityGrants {
    override suspend fun exchange(
        athleteId: CreditsAthleteId,
        attemptId: GrantAttemptId,
        token: IntegrityToken,
    ): IntegrityGrantResult {
        calls += 1
        return result
    }
}
