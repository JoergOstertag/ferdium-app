package io.github.ferdiumandroid.core

/**
 * Namen der WebView-Profile (eins je Dienst, getrennte Cookies/Speicher).
 *
 * Liegt im core-Modul, damit die Aufräumlogik ohne Android testbar ist.
 */
object Profiles {
    /** Präfix aller Dienst-Profile; andere Profile (z. B. „Default“) fasst die App nie an. */
    const val PREFIX = "svc-"

    /** Profilname zu einer Service-ID (nur `[A-Za-z0-9_-]`, Rest wird `_`). */
    fun nameFor(serviceId: String): String = PREFIX + serviceId.replace(Regex("[^A-Za-z0-9_-]"), "_")

    /**
     * Dienst-Profile, zu denen es keinen Dienst mehr gibt.
     *
     * Hintergrund: `ProfileStore.deleteProfile` schlägt fehl, solange noch eine
     * (gerade erst zerstörte) WebView das Profil nutzt. Beim Entfernen eines
     * Dienstes bleiben Cookies/Logins deshalb oft liegen. Beim nächsten
     * Prozessstart – bevor eine WebView existiert – räumt die App sie mit
     * dieser Liste auf.
     */
    fun orphans(existingProfiles: Collection<String>, serviceIds: Collection<String>): List<String> {
        val wanted = serviceIds.map { nameFor(it) }.toSet()
        return existingProfiles.filter { it.startsWith(PREFIX) && it !in wanted }.sorted()
    }
}
