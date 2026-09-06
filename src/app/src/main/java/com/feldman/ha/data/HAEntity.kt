package com.feldman.ha.data

data class HAEntity(
    val entity_id: String,
    var state: String,
    val attributes: Map<String, Any>,
    val last_changed: String? = null,
    val last_updated: String? = null
)

data class HAHistoryState(
    val entity_id: String? = null,
    val state: String,
    val attributes: Map<String, Any> = emptyMap(),
    val last_changed: String? = null
)

data class HALogbookEntry(
    val context_user_id: String? = null,
    val domain: String? = null,
    val entity_id: String? = null,
    val message: String? = null,
    val name: String? = null,
    val state: String? = null,
    val `when`: String
)
