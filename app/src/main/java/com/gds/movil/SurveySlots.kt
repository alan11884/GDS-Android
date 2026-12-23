package com.gds.movil

import java.util.UUID

internal object SurveySlots {
    // A null selection means new. An empty string explicitly selects a pre-existing single draft.
    fun open(selection: String?): String = selection ?: UUID.randomUUID().toString()

    fun key(base: String, slot: String): String = if (slot.isEmpty()) base else "$base.$slot"

    fun list(base: String, keys: Set<String>): List<String> = keys.mapNotNull { key ->
        when {
            key == base -> ""
            key.startsWith("$base.") -> key.removePrefix("$base.").takeIf { it.isNotEmpty() }
            else -> null
        }
    }
}
