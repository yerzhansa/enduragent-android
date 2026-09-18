package icu.enduragent.coach

data class AthleteProfile(val id: String, val name: String, val ftp: Int? = null)

data class WellnessDay(
    val date: CivilDate,
    val fitness: Double?,
    val fatigue: Double?,
    val form: Double?,
)
