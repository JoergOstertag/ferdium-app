package io.github.ferdiumandroid.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Kleine, tolerante Lesehilfen für JSON.
 *
 * Der Ferdium-Server (und ältere Franz-/Ferdi-Server) liefern Werte nicht
 * immer typtreu: Booleans kommen mal als `true`, mal als `"true"` oder `1`.
 * Statt bei jeder Abweichung abzustürzen, normalisieren wir hier zentral.
 */

internal fun JsonObject.str(key: String): String? {
    val el = this[key] ?: return null
    if (el is JsonNull) return null
    return (el as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
}

internal fun JsonObject.bool(key: String, default: Boolean): Boolean {
    val p = this[key] as? JsonPrimitive ?: return default
    if (p is JsonNull) return default
    return when (p.content.lowercase()) {
        "true", "1", "yes" -> true
        "false", "0", "no" -> false
        else -> default
    }
}

internal fun JsonObject.int(key: String, default: Int): Int {
    val p = this[key] as? JsonPrimitive ?: return default
    return p.content.toDoubleOrNull()?.toInt() ?: default
}

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonElement.asArrayOrEmpty(): List<JsonElement> = (this as? JsonArray) ?: emptyList()
