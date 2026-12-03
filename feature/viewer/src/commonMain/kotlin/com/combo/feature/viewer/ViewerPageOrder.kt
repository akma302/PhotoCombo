package com.combo.feature.viewer

/** Resolve the opening gallery's order against the current originals. */
internal fun <T> List<T>.inViewerOrder(pageIds: List<String>?, idOf: (T) -> String): List<T> {
    if (pageIds == null) return this
    val byId = associateBy(idOf)
    return pageIds.mapNotNull(byId::get)
}
