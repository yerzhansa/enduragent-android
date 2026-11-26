package icu.enduragent.android

import android.content.Context
import icu.enduragent.coach.Credits
import icu.enduragent.coach.GrantAbsence
import icu.enduragent.coach.StarterGrant

class EncryptedGrantAttemptStore internal constructor(
    private val store: StringStore,
) : GrantAttemptStore {
    override fun load(): GrantAttempt {
        return when (store.get(PHASE)) {
            PREPARED -> {
                val id = store.get(ATTEMPT)?.let { GrantAttemptId.parse(it) }
                    ?: return GrantAttempt.Idle
                GrantAttempt.Prepared(id)
            }
            TERMINAL -> {
                val grant = loadGrant() ?: return GrantAttempt.Idle
                GrantAttempt.Terminal(grant)
            }
            else -> GrantAttempt.Idle
        }
    }

    override fun save(attempt: GrantAttempt) {
        when (attempt) {
            GrantAttempt.Idle -> {
                store.remove(PHASE)
                store.remove(ATTEMPT)
                clearGrant()
            }
            is GrantAttempt.Prepared -> {
                store.set(PHASE, PREPARED)
                store.set(ATTEMPT, attempt.attemptId.wire())
                clearGrant()
            }
            is GrantAttempt.Terminal -> {
                store.set(PHASE, TERMINAL)
                writeGrant(attempt.grant)
            }
        }
    }

    private fun loadGrant(): StarterGrant? {
        return when (store.get(KIND)) {
            LINE -> StarterGrant.Line(
                text = store.get(TEXT).orEmpty(),
                credits = store.get(CREDITS)?.toIntOrNull()?.let { Credits(it) },
            )
            UNAVAILABLE -> {
                val reason = store.get(REASON)?.let { name ->
                    runCatching { GrantAbsence.valueOf(name) }.getOrNull()
                } ?: return null
                StarterGrant.Unavailable(
                    reason = reason,
                    athleteLine = store.get(LINE_TEXT) ?: StarterGrant.Unavailable(reason).athleteLine,
                )
            }
            else -> null
        }
    }

    private fun writeGrant(grant: StarterGrant) {
        when (grant) {
            StarterGrant.Checking -> clearGrant()
            is StarterGrant.Line -> {
                store.set(KIND, LINE)
                store.set(TEXT, grant.text)
                val credits = grant.credits
                if (credits != null) store.set(CREDITS, credits.units.toString())
                else store.remove(CREDITS)
                store.remove(REASON)
                store.remove(LINE_TEXT)
            }
            is StarterGrant.Unavailable -> {
                store.set(KIND, UNAVAILABLE)
                store.set(REASON, grant.reason.name)
                store.set(LINE_TEXT, grant.athleteLine)
                store.remove(TEXT)
                store.remove(CREDITS)
            }
        }
    }

    private fun clearGrant() {
        store.remove(KIND)
        store.remove(TEXT)
        store.remove(CREDITS)
        store.remove(REASON)
        store.remove(LINE_TEXT)
    }

    companion object {
        private const val FILE = "enduragent.grant"
        private const val PHASE = "phase"
        private const val ATTEMPT = "attemptId"
        private const val KIND = "grantKind"
        private const val TEXT = "text"
        private const val CREDITS = "credits"
        private const val REASON = "reason"
        private const val LINE_TEXT = "athleteLine"
        private const val PREPARED = "prepared"
        private const val TERMINAL = "terminal"
        private const val LINE = "line"
        private const val UNAVAILABLE = "unavailable"

        fun encrypted(context: Context): EncryptedGrantAttemptStore =
            EncryptedGrantAttemptStore(encryptedStringStore(context.applicationContext, FILE))
    }
}
