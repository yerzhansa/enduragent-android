package icu.enduragent.android

object Chrome {
    const val CONTINUE: String = "Continue"
    const val SKIP_FOR_NOW: String = "Skip for now"
    const val START_CHATTING: String = "Start chatting"
    const val MENU: String = "Menu"
    const val BUY: String = "Buy"
    const val ADD_TO_CALENDAR: String = "Add to calendar"
    const val CANCEL: String = "Cancel"
    const val PLANS_NEXT_TESTFLIGHT: String = "Plans arrive in the next TestFlight."
    const val CONNECT_REJECTED: String = "intervals.icu did not accept that key"
    const val TESTERS_CANNOT_BUY: String = "Testers cannot buy packs yet."
    const val NEW_CHAT: String = "New chat"
    const val HELLO: String = "Hello."

    fun hello(first: String?): String = if (first.isNullOrEmpty()) HELLO else "Hello, $first."
    fun done(summary: String): String = "Done — $summary."
}
