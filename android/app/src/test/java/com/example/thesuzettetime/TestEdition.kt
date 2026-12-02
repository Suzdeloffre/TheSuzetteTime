package com.example.thesuzettetime

import com.example.thesuzettetime.edition.Edition
import com.example.thesuzettetime.edition.EditionParser

/** The shared sample edition (copy of serveur/exemples/edition-exemple.json). */
object TestEdition {
    fun sample(): Edition =
        EditionParser.parse(javaClass.classLoader!!.getResourceAsStream("edition-exemple.json")!!.bufferedReader().readText())
}
