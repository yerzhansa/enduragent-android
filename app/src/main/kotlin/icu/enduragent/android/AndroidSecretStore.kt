package icu.enduragent.android

import android.content.Context
import icu.enduragent.coach.CreditsAthleteId
import icu.enduragent.coach.IntervalsApiKey
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.SecretStore

class AndroidSecretStore internal constructor(private val store: StringStore) : SecretStore {
    override fun creditsAthleteId(): CreditsAthleteId {
        val stored = store.get(ATHLETE)
        val parsed = stored?.let { CreditsAthleteId.parse(it) }
        if (parsed != null) return parsed
        val allocated = CreditsAthleteId.allocate()
        store.set(ATHLETE, allocated.lowercased())
        return allocated
    }

    override fun openRouterKey(): OpenRouterKey? {
        val secret = store.get(OPENROUTER) ?: return null
        if (secret.isEmpty()) return null
        return OpenRouterKey(secret)
    }

    override fun storeOpenRouterKey(key: OpenRouterKey) {
        store.set(OPENROUTER, key.secret)
    }

    override fun intervalsApiKey(): IntervalsApiKey? {
        val secret = store.get(INTERVALS) ?: return null
        if (secret.isEmpty()) return null
        return IntervalsApiKey(secret)
    }

    override fun storeIntervalsApiKey(key: IntervalsApiKey) {
        store.set(INTERVALS, key.secret)
    }

    companion object {
        private const val FILE = "enduragent.secrets"
        private const val ATHLETE = "credits.athlete.id"
        private const val OPENROUTER = "openrouter.key"
        private const val INTERVALS = "intervals.api.key"

        fun encrypted(context: Context): AndroidSecretStore =
            AndroidSecretStore(encryptedStringStore(context.applicationContext, FILE))
    }
}
