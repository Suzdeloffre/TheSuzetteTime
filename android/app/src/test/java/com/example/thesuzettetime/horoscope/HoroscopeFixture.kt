package com.example.thesuzettetime.horoscope

/** A weekly horoscope in the shape of "Version 3 du contrat" (docs/contrat-edition.md): Sunday 2026-12-20 to Saturday 2026-12-26. */
object HoroscopeFixture {
    private val weekdays = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")
    private val moods = listOf("favorable", "neutre", "delicat", "neutre", "favorable", "delicat", "neutre")

    fun json(audio: String? = "audio/horoscope.mp3", weekStart: String = "2026-12-20"): String {
        val days = weekdays.indices.joinToString(",") { i ->
            val watch = if (i % 2 == 0) """[{"domain":"travail","level":2,"text":"Ne vous dispersez pas ${weekdays[i]}."},{"domain":"amour","level":3,"text":"Une conversation à ne pas remettre."}]""" else "[]"
            """{"date":"2026-12-${20 + i}","weekday":"${weekdays[i]}","mood":"${moods[i]}","summary":"Résumé du ${weekdays[i]}.","watch":$watch}"""
        }
        val audioJson = if (audio == null) "null" else """{"audio":"$audio","duration_s":95.5,"subtitles":[{"start_s":0.0,"end_s":3.0,"text":"Bonjour."}]}"""
        return """{"week_start":"$weekStart","generated_at":"2026-12-20T04:10:00+01:00","title":"Une semaine de rééquilibrage",
            "chronicle":{"western":"Premier paragraphe occidental.\n\nSecond paragraphe occidental.","chinese":"Chronique chinoise de la semaine."},
            "days":[$days],"audio":$audioJson,"disclaimer":"Divertissement, rédigé par l'IA","ai":true,"champ_futur":42}"""
    }

    fun parsed(): WeeklyHoroscope = HoroscopeParser.parse(json())
}
