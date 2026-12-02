package com.example.thesuzettetime.edition

import android.content.Context

/** V0a: the edition comes from the assets (copy of serveur/exemples/edition-exemple.json). */
object DemoEdition {
    const val ASSET_DIR = "demo"

    fun load(context: Context): Edition =
        EditionParser.parse(context.assets.open("$ASSET_DIR/edition.json").bufferedReader().use { it.readText() })

    /**
     * Demo audio files are WAV (the sample edition names .mp3 files, produced later by the server):
     * the extension is swapped to .wav and the file is read from the assets.
     */
    fun audioUri(path: String): String = "asset:///$ASSET_DIR/" + path.substringBeforeLast('.') + ".wav"
}
