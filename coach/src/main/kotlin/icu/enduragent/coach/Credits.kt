package icu.enduragent.coach

@JvmInline
value class Credits(val units: Int) : Comparable<Credits> {
    override fun compareTo(other: Credits): Int = units.compareTo(other.units)
}

@JvmInline
value class CreditScale(val creditsPerUsd: Int)

data class CreditPack(val id: String, val credits: Credits)

data class PackCatalog(
    val purchasesEnabled: Boolean,
    val scale: CreditScale,
    val packs: List<CreditPack>,
)

@JvmInline
value class CreditBalance(val credits: Credits)

enum class GrantAbsence {
    NoPlayIntegrityWorkerRoute,
    PlayIntegrityUnavailable,
    PlayIntegrityRejected,
    WorkerUnavailable,
    AlreadyGranted,
    Banned,
}

sealed interface StarterGrant {
    data object Checking : StarterGrant
    data class Line(val text: String, val credits: Credits?) : StarterGrant
    data class Unavailable(
        val reason: GrantAbsence,
        val athleteLine: String = "Starter credits are not available on this device yet.",
    ) : StarterGrant
}

interface CreditsPort {
    suspend fun catalog(): PackCatalog
    suspend fun balance(scale: CreditScale): CreditBalance
}

interface StarterMint {
    suspend fun resolve(): StarterGrant
}

class AbsentStarterMint : StarterMint {
    override suspend fun resolve(): StarterGrant =
        StarterGrant.Unavailable(GrantAbsence.NoPlayIntegrityWorkerRoute)
}

class FixtureStarterMint(
    private val grant: StarterGrant = StarterGrant.Line("200 credits", Credits(200)),
) : StarterMint {
    override suspend fun resolve(): StarterGrant = grant
}

class FixtureCreditsPort(
    private val catalog: PackCatalog = PackCatalog(
        purchasesEnabled = false,
        scale = CreditScale(100),
        packs = listOf(
            CreditPack("icu.enduragent.credits.small", Credits(500)),
            CreditPack("icu.enduragent.credits.large", Credits(2000)),
        ),
    ),
    private val held: CreditBalance = CreditBalance(Credits(200)),
) : CreditsPort {
    override suspend fun catalog(): PackCatalog = catalog
    override suspend fun balance(scale: CreditScale): CreditBalance = held
}
