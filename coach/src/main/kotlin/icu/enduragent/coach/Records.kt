package icu.enduragent.coach

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class RecordLocality { Durable, DeviceLocal }

enum class RecordKind(val locality: RecordLocality) {
    UserMessage(RecordLocality.Durable),
    AssistantMessage(RecordLocality.Durable),
    WindowStart(RecordLocality.Durable),
    PendingProposal(RecordLocality.DeviceLocal),
    ProposalCleared(RecordLocality.DeviceLocal),
    CompactionSummary(RecordLocality.Durable),
    MemorySection(RecordLocality.Durable),
    CoachReplyLanguage(RecordLocality.Durable),
}

data class RecordQuery(
    val kinds: Set<RecordKind>,
    val chatId: ChatID? = null,
    val from: CivilDate? = null,
    val to: CivilDate? = null,
    val deviceLocalOnly: Boolean = false,
)

sealed interface RecordBody {
    data class UserMessage(val chatId: ChatID, val athleteText: String) : RecordBody
    data class AssistantMessage(val chatId: ChatID, val text: String) : RecordBody
    data class WindowStart(val chatId: ChatID, val firstIncludedUlid: ULID) : RecordBody
    data class PendingProposal(val body: ProposalBody) : RecordBody
    data class ProposalCleared(val chatId: ChatID, val nonce: Nonce, val reason: ClearedReason) : RecordBody
}

enum class ClearedReason { Replaced, Executed }

data class AthleteRecord(
    val ulid: ULID,
    val deviceId: DeviceID,
    val hlc: HybridLogicalClock,
    val civilDate: CivilDate,
    val body: RecordBody,
) {
    val kind: RecordKind
        get() = when (body) {
            is RecordBody.UserMessage -> RecordKind.UserMessage
            is RecordBody.AssistantMessage -> RecordKind.AssistantMessage
            is RecordBody.WindowStart -> RecordKind.WindowStart
            is RecordBody.PendingProposal -> RecordKind.PendingProposal
            is RecordBody.ProposalCleared -> RecordKind.ProposalCleared
        }

    val locality: RecordLocality
        get() = when (body) {
            is RecordBody.PendingProposal, is RecordBody.ProposalCleared -> RecordLocality.DeviceLocal
            else -> RecordLocality.Durable
        }

    val chatId: ChatID
        get() = when (body) {
            is RecordBody.UserMessage -> body.chatId
            is RecordBody.AssistantMessage -> body.chatId
            is RecordBody.WindowStart -> body.chatId
            is RecordBody.PendingProposal -> body.body.chatId
            is RecordBody.ProposalCleared -> body.chatId
        }
}

interface RecordLog {
    val deviceId: DeviceID
    suspend fun append(record: AthleteRecord)
    suspend fun fetch(query: RecordQuery): List<AthleteRecord>
}

class InMemoryRecordLog(override val deviceId: DeviceID = DeviceID.allocate()) : RecordLog {
    private val gate = Mutex()
    private val records = mutableListOf<AthleteRecord>()

    override suspend fun append(record: AthleteRecord) {
        if (record.locality == RecordLocality.DeviceLocal && record.deviceId != deviceId) {
            throw ForeignDeviceLocalRecord(record.deviceId, deviceId)
        }
        gate.withLock { records.add(record) }
    }

    override suspend fun fetch(query: RecordQuery): List<AthleteRecord> {
        if (query.kinds.isEmpty()) return emptyList()
        val localities = query.kinds.map { it.locality }.toSet()
        if (localities.size > 1) throw MixedRecordLocalityQuery(query.kinds)
        return gate.withLock {
            records.filter { matches(it, query) }
        }
    }

    private fun matches(record: AthleteRecord, query: RecordQuery): Boolean {
        if (record.kind !in query.kinds) return false
        if (record.locality == RecordLocality.DeviceLocal && record.deviceId != deviceId) return false
        if (query.deviceLocalOnly && record.deviceId != deviceId) return false
        if (query.from != null && record.civilDate < query.from) return false
        if (query.to != null && record.civilDate > query.to) return false
        if (query.chatId != null && record.chatId != query.chatId) return false
        return true
    }
}

data class ForeignDeviceLocalRecord(val recordDeviceId: DeviceID, val logDeviceId: DeviceID) : RuntimeException()

data class MixedRecordLocalityQuery(val kinds: Set<RecordKind>) : RuntimeException()

internal fun pendingProposal(
    records: List<AthleteRecord>,
    chatId: ChatID,
    now: java.time.Instant,
): ProposalBody? {
    val ordered = records.sortedBy { it.hlc }
    val clearedAt = mutableMapOf<Nonce, HybridLogicalClock>()
    for (record in ordered) {
        val body = record.body
        if (body is RecordBody.ProposalCleared && body.chatId == chatId) {
            clearedAt[body.nonce] = record.hlc
        }
    }
    for (record in ordered.asReversed()) {
        val body = record.body
        if (body !is RecordBody.PendingProposal) continue
        if (body.body.chatId != chatId) continue
        if (body.body.expiresAt <= now) continue
        val cleared = clearedAt[body.body.nonce]
        if (cleared != null && record.hlc < cleared) continue
        return body.body
    }
    return null
}

internal fun latestUncleared(records: List<AthleteRecord>, chatId: ChatID): ProposalBody? {
    val ordered = records.sortedBy { it.hlc }
    val cleared = mutableSetOf<Nonce>()
    for (record in ordered) {
        val body = record.body
        if (body is RecordBody.ProposalCleared && body.chatId == chatId) {
            cleared.add(body.nonce)
        }
    }
    for (record in ordered.asReversed()) {
        val body = record.body
        if (body !is RecordBody.PendingProposal) continue
        if (body.body.chatId != chatId) continue
        if (body.body.nonce in cleared) continue
        return body.body
    }
    return null
}

internal suspend fun appendRecord(
    body: RecordBody,
    store: RecordLog,
    clock: Clock,
    last: HybridLogicalClock?,
): HybridLogicalClock {
    val hlc = HybridLogicalClock.tick(clock.now(), store.deviceId, last)
    store.append(
        AthleteRecord(
            ulid = ULID.generate(clock.now()),
            deviceId = store.deviceId,
            hlc = hlc,
            civilDate = CivilDates.today(clock),
            body = body,
        ),
    )
    return hlc
}
