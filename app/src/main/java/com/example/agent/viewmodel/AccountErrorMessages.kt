package com.example.agent.viewmodel

/**
 * Turns technical failures into one short, calm sentence for the Account > DexCalc AI screens.
 * Raw exception text (class names, "not implemented", HTTP dumps) is never shown to people.
 */
internal fun friendlyAccountMessage(raw: String?): String {
    val text = raw?.trim().orEmpty()
    val lower = text.lowercase()
    return when {
        text.isEmpty() -> GENERIC
        "unable to resolve host" in lower || "failed to connect" in lower || "timeout" in lower || "timed out" in lower ||
            "network" in lower || "offline" in lower || "connection" in lower ->
            "You appear to be offline. Check your connection and try again."
        "session expired" in lower || "unauthorized" in lower || "auth_required" in lower || "sign in" in lower ->
            "Your session has expired. Please sign in again."
        "memory_feature_disabled" in lower || "not enabled on this backend" in lower ->
            "DexCalc memory isn’t available on your account yet."
        "memory_consent_required" in lower ->
            "Please confirm the memory notice to turn memory on."
        "avatar_type_not_allowed" in lower || "unsupported image format" in lower ->
            "That photo format isn’t supported. Choose a JPEG, PNG or WebP image."
        "avatar_size" in lower || "5 mb" in lower || "too large" in lower ->
            "That photo is too large. Try a smaller one."
        // Technical or unreadable text: never surface it.
        "exception" in lower || "not implemented" in lower || "not stubbed" in lower || "retrofit" in lower ||
            "java." in lower || "kotlin" in lower || "http " in lower || text.length > 140 || text.contains('{') -> GENERIC
        else -> text
    }
}

private const val GENERIC = "Something went wrong on our side. Please try again."
