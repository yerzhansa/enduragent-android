package icu.enduragent.coach

import java.security.SecureRandom
import java.time.Instant
import java.time.ZoneId
import kotlin.math.max

interface Clock {
    fun now(): Instant
    fun zone(): ZoneId
}

class SystemClock : Clock {
    override fun now(): Instant = Instant.now()
    override fun zone(): ZoneId = ZoneId.systemDefault()
}

class FixedClock(
    private var instant: Instant,
    private val zone: ZoneId,
) : Clock {
    override fun now(): Instant = instant
    override fun zone(): ZoneId = zone

    fun advance(seconds: Long) {
        instant = instant.plusSeconds(seconds)
    }
}

object CivilDates {
    fun today(clock: Clock): CivilDate =
        CivilDate.parse(clock.now().atZone(clock.zone()).toLocalDate().toString())!!
}

@JvmInline
value class ULID private constructor(val raw: String) {
    companion object {
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private val random = SecureRandom()

        fun parse(raw: String): ULID? {
            if (raw.length != 26) return null
            if (raw.any { it !in ALPHABET }) return null
            return ULID(raw)
        }

        fun generate(at: Instant): ULID {
            var time = max(0L, at.toEpochMilli())
            val chars = CharArray(26)
            for (index in 9 downTo 0) {
                chars[index] = ALPHABET[(time % 32).toInt()]
                time /= 32
            }
            val entropy = ByteArray(10)
            random.nextBytes(entropy)
            var leftover = 0
            var leftoverBits = 0
            var charIndex = 10
            for (byte in entropy) {
                leftover = (leftover shl 8) or (byte.toInt() and 0xff)
                leftoverBits += 8
                while (leftoverBits >= 5 && charIndex < 26) {
                    leftoverBits -= 5
                    chars[charIndex] = ALPHABET[(leftover ushr leftoverBits) and 31]
                    charIndex += 1
                }
            }
            return ULID(String(chars))
        }
    }
}

data class HybridLogicalClock(
    val wall: Instant,
    val count: Int,
    val deviceId: DeviceID,
) : Comparable<HybridLogicalClock> {
    override fun compareTo(other: HybridLogicalClock): Int {
        val walls = wall.compareTo(other.wall)
        if (walls != 0) return walls
        val counts = count.compareTo(other.count)
        if (counts != 0) return counts
        return deviceId.raw.compareTo(other.deviceId.raw)
    }

    companion object {
        fun tick(now: Instant, deviceId: DeviceID, last: HybridLogicalClock?): HybridLogicalClock {
            if (last == null) return HybridLogicalClock(now, 0, deviceId)
            val wall = maxOf(now, last.wall)
            val count = if (wall == last.wall) last.count + 1 else 0
            return HybridLogicalClock(wall, count, deviceId)
        }
    }
}
