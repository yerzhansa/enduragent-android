package icu.enduragent.android

import icu.enduragent.coach.Credits
import icu.enduragent.coach.CreditsAthleteId
import icu.enduragent.coach.GrantAbsence
import icu.enduragent.coach.OpenRouterKey
import icu.enduragent.coach.SecretStore
import icu.enduragent.coach.StarterGrant
import icu.enduragent.coach.StarterMint
import java.net.URI
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@JvmInline
value class GrantAttemptId private constructor(val uuid: UUID) {
    fun nonceBytes(): ByteArray = uuid.toString().lowercase().toByteArray(Charsets.UTF_8)

    fun playNonce(): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(nonceBytes())

    fun wire(): String = uuid.toString().lowercase()

    companion object {
        fun allocate(): GrantAttemptId = GrantAttemptId(UUID.randomUUID())

        fun parse(raw: String): GrantAttemptId? =
            runCatching { GrantAttemptId(UUID.fromString(raw)) }.getOrNull()
    }
}

@JvmInline
value class IntegrityToken private constructor(val raw: String) {
    override fun toString(): String = "IntegrityToken(redacted)"

    fun asWire(): String = raw

    companion object {
        fun parse(raw: String): IntegrityToken? =
            if (raw.isEmpty()) null else IntegrityToken(raw)
    }
}

@JvmInline
value class IntegrityGrantPath private constructor(val raw: String) {
    companion object {
        val LIVE: IntegrityGrantPath = IntegrityGrantPath("/integrity-grant")
    }
}

object CreditsWorker {
    val TESTFLIGHT: URI =
        URI.create("https://enduragent-credits-testflight.yerzhan-st.workers.dev")
}

fun interface IntegrityAttestor {
    suspend fun attest(attemptId: GrantAttemptId): IntegrityToken
}

sealed interface GrantAttempt {
    data object Idle : GrantAttempt
    data class Prepared(val attemptId: GrantAttemptId) : GrantAttempt
    data class Terminal(val grant: StarterGrant) : GrantAttempt
}

interface GrantAttemptStore {
    fun load(): GrantAttempt
    fun save(attempt: GrantAttempt)
}

class MemoryGrantAttemptStore : GrantAttemptStore {
    private val lock = Any()
    private var attempt: GrantAttempt = GrantAttempt.Idle

    override fun load(): GrantAttempt = synchronized(lock) { attempt }

    override fun save(attempt: GrantAttempt) {
        synchronized(lock) { this.attempt = attempt }
    }
}

sealed interface IntegrityGrantResult {
    data class Minted(val key: OpenRouterKey, val credits: Credits) : IntegrityGrantResult
    data class ToppedUp(val added: Credits) : IntegrityGrantResult
    data object AlreadyGranted : IntegrityGrantResult
}

class IntegrityGrantFailure(val absence: GrantAbsence) : RuntimeException(absence.name)

fun interface IntegrityGrants {
    suspend fun exchange(
        athleteId: CreditsAthleteId,
        attemptId: GrantAttemptId,
        token: IntegrityToken,
    ): IntegrityGrantResult
}

class IntegrityGrantClient(
    private val http: OkHttpClient,
    private val workerBase: URI,
    private val path: IntegrityGrantPath = IntegrityGrantPath.LIVE,
) : IntegrityGrants {
    init {
        require(path.raw == IntegrityGrantPath.LIVE.raw)
    }

    override suspend fun exchange(
        athleteId: CreditsAthleteId,
        attemptId: GrantAttemptId,
        token: IntegrityToken,
    ): IntegrityGrantResult {
        val payload = buildJsonObject {
            put("athleteId", athleteId.lowercased())
            put("attemptId", attemptId.wire())
            put("integrityToken", token.asWire())
        }.toString()
        val request = Request.Builder()
            .url(workerBase.toString().trimEnd('/') + path.raw)
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val response = http.newCall(request).execute()
        response.use { body ->
            val text = body.body.string()
            if (body.code == 403) throw IntegrityGrantFailure(GrantAbsence.Banned)
            if (!body.isSuccessful) {
                val absence =
                    if (body.code in 400..499) GrantAbsence.PlayIntegrityRejected
                    else GrantAbsence.WorkerUnavailable
                throw IntegrityGrantFailure(absence)
            }
            return parseGrantResult(text)
        }
    }

    private fun parseGrantResult(text: String): IntegrityGrantResult {
        val json = runCatching { JSON.parseToJsonElement(text).jsonObject }
            .getOrElse { throw IntegrityGrantFailure(GrantAbsence.WorkerUnavailable) }
        return when (json["kind"]?.jsonPrimitive?.contentOrNull) {
            "grantMinted" -> {
                val key = json["key"]?.jsonPrimitive?.contentOrNull
                val credits = json["credits"]?.jsonPrimitive?.intOrNull
                if (key.isNullOrEmpty() || credits == null) {
                    throw IntegrityGrantFailure(GrantAbsence.WorkerUnavailable)
                }
                IntegrityGrantResult.Minted(OpenRouterKey(key), Credits(credits))
            }
            "grantToppedUp" -> {
                val added = json["added"]?.jsonPrimitive?.intOrNull
                    ?: throw IntegrityGrantFailure(GrantAbsence.WorkerUnavailable)
                IntegrityGrantResult.ToppedUp(Credits(added))
            }
            "grantAlreadyGranted" -> IntegrityGrantResult.AlreadyGranted
            else -> throw IntegrityGrantFailure(GrantAbsence.WorkerUnavailable)
        }
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        private val JSON = Json { ignoreUnknownKeys = true }
    }
}

class IntegrityStarterMint(
    private val attestor: IntegrityAttestor,
    private val grants: IntegrityGrants,
    private val secrets: SecretStore,
    private val attempts: GrantAttemptStore,
) : StarterMint {
    private val gate = Mutex()

    override suspend fun resolve(): StarterGrant = gate.withLock {
        when (val loaded = attempts.load()) {
            is GrantAttempt.Terminal -> return loaded.grant
            else -> Unit
        }
        val storedKey = secrets.openRouterKey()
        if (storedKey != null && storedKey.secret.isNotEmpty()) {
            val grant = StarterGrant.Line(Chrome.STARTER_READY, credits = null)
            attempts.save(GrantAttempt.Terminal(grant))
            return grant
        }
        val loaded = attempts.load()
        val attemptId = when (loaded) {
            is GrantAttempt.Prepared -> loaded.attemptId
            is GrantAttempt.Idle -> GrantAttemptId.allocate().also {
                attempts.save(GrantAttempt.Prepared(it))
            }
            is GrantAttempt.Terminal -> return loaded.grant
        }
        val token = try {
            attestor.attest(attemptId)
        } catch (_: Exception) {
            return StarterGrant.Unavailable(GrantAbsence.PlayIntegrityUnavailable)
        }
        val result = try {
            grants.exchange(secrets.creditsAthleteId(), attemptId, token)
        } catch (failure: IntegrityGrantFailure) {
            if (failure.absence == GrantAbsence.Banned) {
                val grant = StarterGrant.Unavailable(GrantAbsence.Banned)
                attempts.save(GrantAttempt.Terminal(grant))
                return grant
            }
            return StarterGrant.Unavailable(failure.absence)
        } catch (_: Exception) {
            return StarterGrant.Unavailable(GrantAbsence.WorkerUnavailable)
        }
        val grant = when (result) {
            is IntegrityGrantResult.Minted -> {
                secrets.storeOpenRouterKey(result.key)
                StarterGrant.Line(Chrome.starterCredits(result.credits.units), result.credits)
            }
            is IntegrityGrantResult.ToppedUp ->
                StarterGrant.Line(Chrome.starterAdded(result.added.units), result.added)
            IntegrityGrantResult.AlreadyGranted -> {
                val existing = secrets.openRouterKey()
                if (existing != null && existing.secret.isNotEmpty()) {
                    StarterGrant.Line(Chrome.STARTER_READY, credits = null)
                } else {
                    StarterGrant.Unavailable(
                        GrantAbsence.AlreadyGranted,
                        Chrome.STARTER_ALREADY_USED,
                    )
                }
            }
        }
        attempts.save(GrantAttempt.Terminal(grant))
        return grant
    }
}
