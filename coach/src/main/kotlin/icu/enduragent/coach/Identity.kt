package icu.enduragent.coach

import java.util.UUID

@JvmInline
value class DeviceID(val raw: String) {
    companion object {
        fun allocate(): DeviceID = DeviceID(UUID.randomUUID().toString())
    }
}

/** Worker athlete UUID. Not DeviceID. Not intervals "0". Unused on the wire until a Play Integrity route exists. */
@JvmInline
value class CreditsAthleteId(val uuid: UUID) {
    fun lowercased(): String = uuid.toString().lowercase()

    companion object {
        fun allocate(): CreditsAthleteId = CreditsAthleteId(UUID.randomUUID())
        fun parse(raw: String): CreditsAthleteId? =
            runCatching { CreditsAthleteId(UUID.fromString(raw)) }.getOrNull()
    }
}

@JvmInline
value class IntervalsAthletePath private constructor(val raw: String) {
    companion object {
        val ACCOUNT: IntervalsAthletePath = IntervalsAthletePath("0")
    }
}

data class PhoneIdentities(
    val recordDeviceId: DeviceID,
    val creditsAthleteId: CreditsAthleteId,
    val intervalsAthletePath: IntervalsAthletePath = IntervalsAthletePath.ACCOUNT,
)

@JvmInline
value class ChatID private constructor(val raw: String) {
    companion object {
        val MAIN: ChatID = ChatID("main")

        fun allocate(): ChatID = ChatID(UUID.randomUUID().toString().lowercase())

        fun parse(raw: String): ChatID? {
            if (raw.isEmpty() || raw == "desktop" || raw.startsWith("plan:")) return null
            return ChatID(raw)
        }
    }
}

@JvmInline
value class Nonce(val raw: UUID) {
    companion object {
        fun allocate(): Nonce = Nonce(UUID.randomUUID())
    }
}

@JvmInline
value class CivilDate private constructor(val raw: String) : Comparable<CivilDate> {
    override fun compareTo(other: CivilDate): Int = raw.compareTo(other.raw)

    override fun toString(): String = raw

    fun adding(days: Int): CivilDate {
        val shifted = java.time.LocalDate.parse(raw).plusDays(days.toLong())
        return parse(shifted.toString())!!
    }

    companion object {
        private val pattern = Regex("""^\d{4}-\d{2}-\d{2}$""")

        fun parse(raw: String): CivilDate? = if (pattern.matches(raw)) CivilDate(raw) else null
    }
}
