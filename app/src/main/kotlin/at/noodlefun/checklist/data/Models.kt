package at.noodlefun.checklist.data

/** Ein gespeicherter Eintrag. Geloeschte Eintraege bleiben als "deleted" erhalten (fuer die Synchronisierung). */
data class Entry(
    val id: String,
    val formId: String,
    val timeMillis: Long,
    val values: Map<String, String>,
    val signerName: String,
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
)

/** Eintrag einer verwaltbaren Liste (Geraete, Getraenke, Reinigungsplan, Ausgangsleuchten). */
data class ManagedItem(
    val id: String,
    val name: String,
    val attrs: Map<String, String> = emptyMap(),
    val active: Boolean = true,
    val updatedAt: Long = 0L,
) {
    fun attr(key: String): String = attrs[key].orEmpty()
}
