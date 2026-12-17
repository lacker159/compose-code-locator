package dev.codelocator.studio.model

data class LocatorSnapshot(
    val nodes: List<HitCandidate>,
    val hasHierarchy: Boolean,
)
