package com.example.thesuzettetime.feedback

/** What a reason moves on the server (docs/contrat-edition.md, "Raisons du vote"). */
enum class ReasonEffect { FAMILY_AND_SOURCE, SOURCE_ONLY, NONE }

/** Optional reason of a vote. [id] travels in "raison"; the order here is the order of the drop-down list. */
enum class Reason(val id: String, val label: String, val vote: Int, val effect: ReasonEffect) {
    NOT_MY_TOPIC("pas_mon_sujet", "pas mon sujet", -1, ReasonEffect.FAMILY_AND_SOURCE),
    TOO_SHORT("trop_court", "trop court", -1, ReasonEffect.SOURCE_ONLY),
    LACKS_CONTEXT("manque_contexte", "pas assez de contexte", -1, ReasonEffect.SOURCE_ONLY),
    SHALLOW("superficiel", "superficiel", -1, ReasonEffect.SOURCE_ONLY),
    CONFUSING("confus", "confus ou mal expliqué", -1, ReasonEffect.SOURCE_ONLY),
    PARTIAL("partial", "partial", -1, ReasonEffect.SOURCE_ONLY),
    LIST("liste", "liste", -1, ReasonEffect.SOURCE_ONLY),
    AD("pub", "pub", -1, ReasonEffect.SOURCE_ONLY),
    ALREADY_SEEN("deja_vu", "déjà vu", -1, ReasonEffect.NONE),
    TOO_FAR("trop_loin", "trop loin de moi", -1, ReasonEffect.NONE),

    GOOD_TOPIC("bon_sujet", "bon sujet", 1, ReasonEffect.FAMILY_AND_SOURCE),
    INTERESTING("interessant", "intéressant", 1, ReasonEffect.FAMILY_AND_SOURCE),
    COMPLETE("complet", "complet", 1, ReasonEffect.SOURCE_ONLY),
    ORIGINAL("original", "original", 1, ReasonEffect.SOURCE_ONLY),
    INSTRUCTIVE("instructif", "instructif", 1, ReasonEffect.SOURCE_ONLY),
    WELL_TOLD("bien_raconte", "bien raconté", 1, ReasonEffect.SOURCE_ONLY),
    USEFUL("utile", "utile au quotidien", 1, ReasonEffect.SOURCE_ONLY),
    LIGHT("leger", "léger", 1, ReasonEffect.SOURCE_ONLY);

    /** Short line telling what the reason changes, or null when the vote acts as one without reason. */
    val note: String?
        get() = when (effect) {
            ReasonEffect.FAMILY_AND_SOURCE -> null
            ReasonEffect.SOURCE_ONLY ->
                "Noté : la forme, pas le sujet. La rubrique ne ${if (vote > 0) "monte" else "baisse"} pas."
            ReasonEffect.NONE -> "Noté, sans effet sur les rubriques."
        }

    companion object {
        fun forVote(vote: Int): List<Reason> = entries.filter { it.vote == vote }
        fun byId(id: String?): Reason? = entries.firstOrNull { it.id == id }
    }
}
