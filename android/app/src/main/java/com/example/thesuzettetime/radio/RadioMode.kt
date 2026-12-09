package com.example.thesuzettetime.radio

/**
 * V2 contract between the screens and the radio service (F32, F36): which broadcast to play.
 * Passed as the [EXTRA] string extra of the intent that starts [RadioService]; absent = [WAKE] for the alarm,
 * [JOURNAL] when the letter is opened.
 */
enum class RadioMode {
    /** Wake-up: greeting, weather, agenda, tasks with advice, horoscope (edition.wake); no news. */
    WAKE,

    /** 10 o'clock journal: edition.radio (intro, three features, in brief, closing); no agenda nor tasks. */
    JOURNAL;

    companion object {
        const val EXTRA = "com.example.thesuzettetime.RADIO_MODE"

        fun fromExtra(value: String?, default: RadioMode = JOURNAL): RadioMode =
            entries.firstOrNull { it.name == value } ?: default
    }
}
