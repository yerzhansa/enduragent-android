package icu.enduragent.android

object Chrome {
    const val NOTICE_HEALTH: String =
        "Training suggestions, not medical advice. Check with a doctor before big changes."
    const val CONTINUE: String = "Continue"
    const val CONNECT: String = "Connect"
    const val API_KEY_HINT: String = "intervals.icu API key"
    const val SKIP_FOR_NOW: String = "Skip for now"
    const val REQUESTING_STARTER: String = "Requesting starter credits"
    const val START_CHATTING: String = "Start chatting"
    const val COACH: String = "Coach"
    const val MENU: String = "Menu"
    const val MESSAGE: String = "Message"
    const val SEND: String = "Send"
    const val FITNESS: String = "Fitness"
    const val FATIGUE: String = "Fatigue"
    const val FORM: String = "Form"
    const val WORKING: String = "Working…"
    const val CHAT_FAILURE: String = "The coach couldn't respond. Please try again."
    const val DISCLAIMER: String =
        "Not medical advice, and not a substitute for a doctor or a certified coach."
    const val CREDITS: String = "Credits"
    const val HISTORY: String = "History"
    const val BUY: String = "Buy"
    const val ADD_TO_CALENDAR: String = "Add to calendar"
    const val CANCEL: String = "Cancel"
    const val PLANS_NEXT_TESTFLIGHT: String = "Plans arrive in the next TestFlight."
    const val CONNECT_REJECTED: String = "intervals.icu did not accept that key"
    const val PROPOSAL_EXPIRED: String = "That workout offer expired."
    const val TESTERS_CANNOT_BUY: String = "Testers cannot buy packs yet."
    const val NEW_CHAT: String = "New chat"
    const val HELLO: String = "Hello."

    const val STARTER_READY: String = "Starter credits ready"
    const val STARTER_ALREADY_USED: String = "This device already used its starter credits."

    fun hello(first: String?): String = if (first.isNullOrEmpty()) HELLO else "Hello, $first."
    fun done(summary: String): String = "Done — $summary."
    fun starterCredits(units: Int): String = "$units credits"
    fun starterAdded(units: Int): String = "Added $units credits"
}
