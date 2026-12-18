package com.example.suzettereveil.data

import com.example.suzettereveil.settings.Settings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WeatherTest {
    private val day = LocalDate.of(2026, 12, 9)

    /** A fake Open-Meteo answer: [hourly] gives the WMO code of each hour of the day. */
    private fun answer(daily: Int, min: Double, max: Double, hourly: (Int) -> Int): String {
        val times = (0..23).joinToString(",") { "\"2026-12-09T%02d:00\"".format(it) }
        val codes = (0..23).joinToString(",") { hourly(it).toString() }
        return """{"latitude":47.24,"longitude":6.02,"timezone":"Europe/Paris",
            "daily":{"time":["2026-12-09"],"weather_code":[$daily],"temperature_2m_max":[$max],"temperature_2m_min":[$min]},
            "hourly":{"time":[$times],"weather_code":[$codes]}}"""
    }

    @Test fun A201_sentenceFromAnOpenMeteoAnswer() {
        val raw = answer(daily = 80, min = 1.6, max = 8.2) { if (it in 13..16) 80 else 3 }
        val forecast = WeatherText.parse(raw, day)!!
        assertEquals(DayForecast(2, 8, 80, listOf("l'après-midi" to 80)), forecast)
        assertEquals("Il fera entre 2 et 8 degrés, averses l'après-midi.", WeatherText.sentence(forecast))
    }

    @Test fun A201_dryDayReadsTheSkyAndSeveralRainyPartsAreListed() {
        val dry = WeatherText.parse(answer(2, 4.0, 11.0) { 2 }, day)!!
        assertEquals("Il fera entre 4 et 11 degrés, ciel partiellement nuageux.", WeatherText.sentence(dry))
        val wet = WeatherText.parse(answer(61, 4.0, 11.0) { if (it in 7..9) 61 else if (it >= 19) 65 else 3 }, day)!!
        assertEquals("Il fera entre 4 et 11 degrés, pluie faible le matin, puis pluie forte le soir.", WeatherText.sentence(wet))
    }

    @Test fun A201_clientAsksOpenMeteoWithThePlaceOfTheSettings() = runBlocking {
        var asked = ""
        val client = WeatherClient { url, _, _ -> asked = url; answer(3, 2.0, 5.0) { 3 } }
        val f = client.forecast(Settings(weatherLatitude = 47.2378, weatherLongitude = 6.0241), day)
        assertEquals("Il fera entre 2 et 5 degrés, ciel couvert.", WeatherText.sentence(f!!))
        assertTrue(asked, asked.startsWith("https://api.open-meteo.com/v1/forecast?latitude=47.2378&longitude=6.0241"))
        assertTrue(asked.contains("temperature_2m_max") && asked.contains("hourly=weather_code"))
        // no key, no token
        assertTrue(!asked.contains("key") && !asked.contains("apikey"))
    }

    @Test fun A202_wmoCodesInFrenchAndNegativeTemperatures() {
        val expected = mapOf(
            0 to "ciel dégagé", 3 to "ciel couvert", 45 to "brouillard", 53 to "bruine", 63 to "pluie", 73 to "neige",
            81 to "averses", 86 to "averses de neige", 95 to "orages", 99 to "orages avec grêle",
        )
        expected.forEach { (code, text) -> assertEquals("code $code", text, WeatherText.sky(code)) }
        assertEquals("moins 3", WeatherText.degrees(-3))
        assertEquals(
            "Il fera entre moins 3 et 2 degrés, neige le matin.",
            WeatherText.sentence(DayForecast(-3, 2, 73, listOf("le matin" to 73))),
        )
        assertEquals("Il fera 5 degrés, ciel dégagé.", WeatherText.sentence(DayForecast(5, 5, 0, emptyList())))
    }

    @Test fun A202_unreadableAnswerOrNoNetworkGivesAnApologyNotACrash() = runBlocking {
        assertNull(WeatherText.parse("not json", day))
        val offline = WeatherClient { _, _, _ -> throw java.io.IOException("offline") }
        assertNull(offline.forecast(Settings(), day))
        assertEquals("La météo n'est pas disponible ce matin.", com.example.suzettereveil.radio.WakeTexts.weather("Besançon", null))
    }
}
