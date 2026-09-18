package icu.enduragent.coach

enum class SlashCommand(val token: String) {
    Review("/review"),
    Status("/status"),
    Workout("/workout"),
    Plan("/plan"),
    Language("/language");

    val startsModelTurn: Boolean
        get() = this == Review || this == Status || this == Workout

    companion object {
        val all: List<SlashCommand> = entries
        val visible: List<SlashCommand> = entries.filter { it != Plan }
    }
}

object SlashRouting {
    fun parse(text: String): SlashCommand? {
        val token = text.trim().substringBefore(' ')
        return SlashCommand.entries.firstOrNull { it.token == token }
    }
}

fun slashListVisible(draft: String): Boolean =
    draft.startsWith("/") && !draft.any { it.isWhitespace() }
