package icu.enduragent.android

import icu.enduragent.coach.AbsentStarterMint
import icu.enduragent.coach.ChatID
import icu.enduragent.coach.Credits
import icu.enduragent.coach.FakeIntervalsClient
import icu.enduragent.coach.FakeModelTransport
import icu.enduragent.coach.GrantAbsence
import icu.enduragent.coach.MemorySecretStore
import icu.enduragent.coach.Nonce
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.OpenRouterTransport
import icu.enduragent.coach.PendingProposal
import icu.enduragent.coach.Role
import icu.enduragent.coach.SlashCommand
import icu.enduragent.coach.StarterGrant
import icu.enduragent.coach.TransportEvent
import icu.enduragent.coach.TurnPhase
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShellPolicyTest {
    private fun shell(
        persist: Boolean = true,
        session: SessionStore = MemorySessionStore(),
        index: ChatIndex = ChatIndex(),
    ): Shell = Shell(
        PhoneGraph(
            session = session,
            chatIndex = index,
            starterMint = AbsentStarterMint(),
            persistSession = persist,
        ),
    )

    @Test
    fun coldStartIsNoticeAndOnboardingNavKey() {
        val s = shell()
        assertEquals(ShellRoute.Notice, s.state().route)
        assertEquals(listOf(NavKey.Onboarding), s.state().navKeys())
    }

    @Test
    fun restoreSkipsOnboardingWhenCompleted() {
        val session = MemorySessionStore()
        val id = ChatID.allocate()
        session.markOnboardingCompleted(id)
        val s = shell(session = session)
        assertEquals(ShellRoute.Chat, s.state().route)
        assertEquals(id, s.state().chat.chatId)
        assertEquals(listOf(NavKey.Chat), s.state().navKeys())
    }

    @Test
    fun skipConnectClearsAthleteAndOpensStarter() {
        val s = shell()
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.SkipConnect)
        assertEquals(ShellRoute.Starter, s.state().route)
        assertNull(s.state().connect.athlete)
        assertTrue(!s.state().connect.accepted)
    }

    @Test
    fun loadStarterIsTypedAbsenceThenStartChatting() {
        val s = shell()
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.SkipConnect)
        s.dispatch(ShellIntent.StartChatting)
        assertEquals(ShellRoute.Starter, s.state().route)
        s.dispatch(ShellIntent.LoadStarter)
        val grant = s.state().starter.grant
        assertIs<StarterGrant.Unavailable>(grant)
        assertEquals(GrantAbsence.NoPlayIntegrityWorkerRoute, grant.reason)
        assertTrue(s.state().starter.resolved)
        s.dispatch(ShellIntent.StartChatting)
        assertEquals(ShellRoute.Chat, s.state().route)
        assertTrue(s.state().chat.transcript.isEmpty())
        assertIs<ChatDock.Composer>(s.state().chat.dock)
    }

    @Test
    fun thrownAttestorStillAllowsStartChatting() {
        val secrets = MemorySecretStore()
        val s = Shell(
            PhoneGraph(
                session = MemorySessionStore(),
                chatIndex = ChatIndex(),
                starterMint = IntegrityStarterMint(
                    attestor = CountingAttestor(fail = true),
                    grants = ScriptedGrants(
                        IntegrityGrantResult.Minted(OpenRouterKey("unused"), Credits(200)),
                    ),
                    secrets = secrets,
                    attempts = MemoryGrantAttemptStore(),
                ),
                persistSession = false,
                secrets = secrets,
            ),
        )
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.SkipConnect)
        s.dispatch(ShellIntent.LoadStarter)
        val grant = s.state().starter.grant
        assertIs<StarterGrant.Unavailable>(grant)
        assertEquals(GrantAbsence.PlayIntegrityUnavailable, grant.reason)
        assertTrue(s.state().starter.resolved)
        s.dispatch(ShellIntent.StartChatting)
        assertEquals(ShellRoute.Chat, s.state().route)
        assertNull(secrets.openRouterKey())
    }

    @Test
    fun planIsBlockedWithoutATranscriptRow() {
        val s = readyChat()
        s.dispatch(ShellIntent.EditComposer("/plan week"))
        s.dispatch(ShellIntent.Send)
        assertEquals(Chrome.PLANS_NEXT_TESTFLIGHT, s.state().errorLine)
        assertTrue(s.state().chat.transcript.isEmpty())
    }

    @Test
    fun fillSlashRejectsPlan() {
        val s = readyChat()
        s.dispatch(ShellIntent.FillSlash(SlashCommand.Plan))
        val dock = s.state().chat.dock
        assertIs<ChatDock.Composer>(dock)
        assertEquals("", dock.draft)
        s.dispatch(ShellIntent.FillSlash(SlashCommand.Review))
        val filled = s.state().chat.dock
        assertIs<ChatDock.Composer>(filled)
        assertEquals("/review ", filled.draft)
    }

    @Test
    fun confirmReplacesComposerAndCancelDoesNotNeedCoach() {
        val s = readyChat()
        val pending = PendingProposal(
            chatId = s.state().chat.chatId,
            nonce = Nonce.allocate(),
            summary = "Endurance",
            description = "Warmup",
            expiresAt = Instant.now().plusSeconds(600),
        )
        // Host-only: put a confirm dock as Appear would after a proposal.
        s.showConfirm(pending)
        s.dispatch(ShellIntent.Send)
        assertIs<ChatDock.Confirm>(s.state().chat.dock)
        s.dispatch(ShellIntent.CancelPending)
        assertIs<ChatDock.Composer>(s.state().chat.dock)
        assertEquals(TurnPhase.Idle, s.state().chat.phase)
    }

    @Test
    fun creditsAndHistoryAreSheetsNotRoutes() {
        val s = readyChat()
        s.dispatch(ShellIntent.OpenSheet(ShellSheet.Credits))
        assertEquals(ShellRoute.Chat, s.state().route)
        assertEquals(ShellSheet.Credits, s.state().sheet)
        assertEquals(listOf(NavKey.Chat), s.state().navKeys())
        assertEquals(1, s.state().history.size)
        assertEquals(Chrome.TESTERS_CANNOT_BUY, (s.state().credits.buy as CreditsBuy.Disabled).reason)
    }

    @Test
    fun newChatClearsTranscriptAndKeepsChatRoute() {
        val s = readyChat()
        s.dispatch(ShellIntent.EditComposer("hi"))
        s.dispatch(ShellIntent.Send)
        val previous = s.state().chat.chatId
        s.dispatch(ShellIntent.NewChat)
        assertEquals(ShellRoute.Chat, s.state().route)
        assertTrue(s.state().chat.chatId != previous)
        assertTrue(s.state().chat.transcript.isEmpty())
        assertIs<ChatDock.Composer>(s.state().chat.dock)
    }

    @Test
    fun loadCreditsKeepsBuyDisabled() {
        val s = readyChat()
        s.dispatch(ShellIntent.LoadCredits)
        assertEquals(200, s.state().credits.balance?.units)
        assertEquals(2, s.state().credits.catalog?.packs?.size)
        assertIs<CreditsBuy.Disabled>(s.state().credits.buy)
        assertEquals(Chrome.TESTERS_CANNOT_BUY, (s.state().credits.buy as CreditsBuy.Disabled).reason)
    }

    @Test
    fun sendCollectsAssistantTextFromCoach() {
        val transport = FakeModelTransport()
        transport.script = listOf(
            TransportEvent.TextDelta("Last week looked easy."),
            TransportEvent.Finished("stop"),
        )
        val s = Shell(
            PhoneGraph(
                session = MemorySessionStore(),
                chatIndex = ChatIndex(),
                starterMint = AbsentStarterMint(),
                persistSession = false,
                transport = transport,
            ),
        )
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.SkipConnect)
        s.dispatch(ShellIntent.LoadStarter)
        s.dispatch(ShellIntent.StartChatting)
        s.dispatch(ShellIntent.EditComposer("How did last week look?"))
        s.dispatch(ShellIntent.Send)
        val lines = s.state().chat.transcript
        assertEquals(Role.User, lines.first().role)
        assertEquals("How did last week look?", lines.first().text)
        assertEquals(Role.Assistant, lines.last().role)
        assertEquals("Last week looked easy.", lines.last().text)
        assertIs<ChatDock.Composer>(s.state().chat.dock)
    }

    @Test
    fun livePhoneGraphSeedsOpenRouterKeyWhenProvided() {
        val graph = livePhoneGraph(openRouter = OpenRouterKey("sk-or-test-seed"))
        assertTrue(graph.secrets.openRouterKey() != null)
        assertIs<OpenRouterTransport>(graph.transport)
    }

    @Test
    fun livePhoneGraphLeavesOpenRouterUnsetWithoutSeed() {
        val graph = livePhoneGraph()
        assertNull(graph.secrets.openRouterKey())
        assertIs<OpenRouterTransport>(graph.transport)
    }

    @Test
    fun livePhoneGraphBearerReadsKeyStoredAfterBuild() {
        val secrets = MemorySecretStore()
        val graph = livePhoneGraph(secrets = secrets)
        assertNull(graph.secrets.openRouterKey())
        secrets.storeOpenRouterKey(OpenRouterKey("minted-after-graph"))
        assertEquals("minted-after-graph", graph.secrets.openRouterKey()?.secret)
        assertIs<OpenRouterTransport>(graph.transport)
    }

    @Test
    fun submitIntervalsKeyAcceptsFakeAthlete() {
        val s = Shell(
            PhoneGraph(
                session = MemorySessionStore(),
                chatIndex = ChatIndex(),
                starterMint = AbsentStarterMint(),
                persistSession = false,
                newIntervals = { FakeIntervalsClient("Ada Kovač", 250) },
            ),
        )
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.EditConnectKey("abc"))
        s.dispatch(ShellIntent.SubmitIntervalsKey)
        assertEquals("Ada Kovač", s.state().connect.athlete?.name)
        assertTrue(s.state().connect.accepted)
        assertNull(s.state().connect.error)
    }

    private fun readyChat(): Shell {
        val s = shell()
        s.dispatch(ShellIntent.ContinueNotice)
        s.dispatch(ShellIntent.SkipConnect)
        s.dispatch(ShellIntent.LoadStarter)
        s.dispatch(ShellIntent.StartChatting)
        return s
    }
}
