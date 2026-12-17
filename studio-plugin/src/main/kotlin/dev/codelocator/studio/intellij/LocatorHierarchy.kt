package dev.codelocator.studio.intellij

import dev.codelocator.studio.model.HitCandidate
import dev.codelocator.studio.model.LocatorSnapshot
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.TreePath

internal class LocatorHierarchy(snapshot: LocatorSnapshot) {
    val root = DefaultMutableTreeNode("窗口")

    private val nodes = snapshot.nodes.associateBy { it.key() }
    private val treeNodes = nodes.mapValues { (_, candidate) ->
        DefaultMutableTreeNode(candidate)
    }

    init {
        val reportedParents = buildMap {
            nodes.values.forEach { parent ->
                parent.childIds.forEach { childId ->
                    putIfAbsent(NodeKey(parent.windowId, childId), parent.key())
                }
            }
        }
        val windows = nodes.values.groupBy { it.windowId }
            .values
            .sortedByDescending { it.first().windowLayer }

        windows.forEach { candidates ->
            val first = candidates.first()
            val window = DefaultMutableTreeNode(
                WindowEntry(first.windowId, first.windowLayer, first.windowTitle, candidates.size)
            )
            root.add(window)
            candidates.forEach { candidate ->
                val child = treeNodes.getValue(candidate.key())
                val parentKey = candidate.parentId?.let { NodeKey(candidate.windowId, it) }
                    ?: reportedParents[candidate.key()]
                val parent = treeNodes[parentKey]
                if (parent != null && !parent.isNodeAncestor(child)) {
                    parent.add(child)
                } else {
                    window.add(child)
                }
            }
        }
    }

    fun pathFor(candidate: HitCandidate): TreePath? =
        treeNodes[candidate.key()]?.let { TreePath(it.path) }

    private fun HitCandidate.key() = NodeKey(windowId, id)

    private data class NodeKey(val windowId: Int, val id: Long)

    data class WindowEntry(val id: Int, val layer: Int, val title: String?, val nodeCount: Int) {
        override fun toString(): String = title?.substringAfterLast('/')?.substringAfterLast('.')
            ?.takeIf { it.isNotBlank() } ?: "窗口 $id"
    }
}
