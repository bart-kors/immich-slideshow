package com.immichframe.app

import kotlin.random.Random

/**
 * Combines a freshly loaded album with the list that is playing now. The
 * result starts at the current photo, so the caller must make the current page
 * the new start page. Known photos keep their order, new ones are mixed in
 * between the next and the previous photo, and removed ones are dropped. The
 * photo on screen is always kept so it does not change under the viewer.
 */
fun mergeRefreshedAssets(
    old: List<AssetDto>,
    fresh: List<AssetDto>,
    currentIndex: Int,
    random: Random = Random.Default,
): List<AssetDto> {
    if (old.isEmpty() || fresh.isEmpty()) return fresh
    val freshById = fresh.associateBy { it.id }
    val oldIds = old.mapTo(HashSet()) { it.id }
    val current = old[currentIndex]

    val merged = mutableListOf(freshById[current.id] ?: current)
    for (step in 1 until old.size) {
        freshById[old[(currentIndex + step) % old.size].id]?.let { merged += it }
    }
    for (asset in fresh) {
        if (asset.id in oldIds) continue
        val position = if (merged.size < 3) merged.size else random.nextInt(2, merged.size)
        merged.add(position, asset)
    }
    return merged
}
