package icu.enduragent.coach

@JvmInline
value class OpenRouterKey(val secret: String) {
    override fun toString(): String = "OpenRouterKey(redacted)"
}

@JvmInline
value class IntervalsApiKey(val secret: String) {
    override fun toString(): String = "IntervalsApiKey(redacted)"
}

interface SecretStore {
    fun creditsAthleteId(): CreditsAthleteId
    fun openRouterKey(): OpenRouterKey?
    fun storeOpenRouterKey(key: OpenRouterKey)
    fun intervalsApiKey(): IntervalsApiKey?
    fun storeIntervalsApiKey(key: IntervalsApiKey)
}

class MemorySecretStore : SecretStore {
    private val lock = Any()
    private val creditsId: CreditsAthleteId = CreditsAthleteId.allocate()
    private var openRouter: OpenRouterKey? = null
    private var intervals: IntervalsApiKey? = null

    override fun creditsAthleteId(): CreditsAthleteId = creditsId

    override fun openRouterKey(): OpenRouterKey? = synchronized(lock) { openRouter }

    override fun storeOpenRouterKey(key: OpenRouterKey) {
        synchronized(lock) { openRouter = key }
    }

    override fun intervalsApiKey(): IntervalsApiKey? = synchronized(lock) { intervals }

    override fun storeIntervalsApiKey(key: IntervalsApiKey) {
        synchronized(lock) { intervals = key }
    }
}
