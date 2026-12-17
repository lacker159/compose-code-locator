package dev.codelocator.studio.intellij

import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.ui.OnePixelSplitter
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import dev.codelocator.studio.device.DeviceDescriptor
import dev.codelocator.studio.model.HitCandidate
import dev.codelocator.studio.model.LocatorSnapshot
import dev.codelocator.studio.ui.LocatorToolWindow
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.FlowLayout
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Image
import java.awt.Rectangle
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.image.BufferedImage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.swing.BorderFactory
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.JTable
import javax.swing.JTree
import javax.swing.JViewport
import javax.swing.Scrollable
import javax.swing.SwingConstants
import javax.swing.table.DefaultTableCellRenderer
import javax.swing.table.DefaultTableModel
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeCellRenderer
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel

class ComposeLocatorPanel(project: Project) : JPanel(BorderLayout(6, 6)) {
    private val statusLabel = JBLabel("正在读取设备…")
    private val deviceComboBox = JComboBox<DeviceDescriptor>()
    private val captureButton = JButton("抓取")
    private val hierarchyTitle = JBLabel("布局层级")
    private var hierarchy: LocatorHierarchy? = null
    private var hasCapturedNodes = false
    private var selectedCandidate: HitCandidate? = null
    private var captureInProgress = false
    private var requestId = 0
    private val hierarchyTree = JTree(DefaultMutableTreeNode()).apply {
        isRootVisible = false
        showsRootHandles = true
        selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
        cellRenderer = object : DefaultTreeCellRenderer() {
            override fun getTreeCellRendererComponent(
                tree: JTree, value: Any?, selected: Boolean, expanded: Boolean,
                leaf: Boolean, row: Int, hasFocus: Boolean,
            ): java.awt.Component {
                super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus)
                putClientProperty("html.disable", true)
                val candidate = (value as? DefaultMutableTreeNode)?.userObject as? HitCandidate
                if (candidate != null) {
                    val name = candidate.composableName ?: candidate.role ?: "节点"
                    val label = candidate.text ?: candidate.semanticsTag
                    text = if (label.isNullOrBlank() || label == name) name
                        else "$name · ${label.lineSequence().first().take(70)}"
                }
                return this
            }
        }
    }
    private val propertyModel = object : DefaultTableModel(arrayOf("属性", "值"), 0) {
        override fun isCellEditable(row: Int, column: Int) = false
    }
    private val propertyTable = object : JTable(propertyModel) {
        override fun getToolTipText(event: MouseEvent): String? {
            val row = rowAtPoint(event.point)
            val column = columnAtPoint(event.point)
            if (row < 0 || column != 1) return null
            val value = getValueAt(row, column)?.toString()?.take(4096) ?: return null
            val safe = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\n", "<br>")
            return "<html><body style='width:320px'>$safe</body></html>"
        }
    }.apply {
        tableHeader.reorderingAllowed = false
        columnModel.getColumn(0).preferredWidth = 92
        columnModel.getColumn(1).preferredWidth = 265
        rowHeight = maxOf(rowHeight, getFontMetrics(font).height + 8)
        fillsViewportHeight = true
        setDefaultRenderer(Any::class.java, DefaultTableCellRenderer().apply {
            putClientProperty("html.disable", true)
        })
    }
    private val toolWindow = LocatorToolWindow(
        projectRoot = File(project.basePath ?: "."),
        navigator = IdeNavigator(project),
    )
    private val screenshotCanvas = ScreenshotCanvas(::handleScreenshotClick)
    private val zoomLabel = JBLabel("适应").apply {
        horizontalAlignment = SwingConstants.CENTER
        preferredSize = Dimension(48, 24)
    }

    init {
        border = BorderFactory.createEmptyBorder(4, 6, 4, 6)
        deviceComboBox.isEnabled = false
        captureButton.isEnabled = false
        captureButton.addActionListener { capture() }
        add(JPanel(BorderLayout(0, 4)).apply {
            add(JPanel(BorderLayout(6, 0)).apply {
                add(JBLabel("设备"), BorderLayout.WEST)
                add(deviceComboBox, BorderLayout.CENTER)
                add(captureButton, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(JPanel(FlowLayout(FlowLayout.LEFT, 4, 0)).apply {
                add(zoomButton("适应") { screenshotCanvas.setZoomMode(ZoomMode.Fit) })
                add(zoomButton("−") { screenshotCanvas.zoomBy(0.85) })
                add(zoomLabel)
                add(zoomButton("+") { screenshotCanvas.zoomBy(1.18) })
                add(zoomButton("100%") { screenshotCanvas.setZoomScale(1.0) })
            }, BorderLayout.CENTER)
        }, BorderLayout.NORTH)

        hierarchyTree.addTreeSelectionListener {
            when (val value = (hierarchyTree.lastSelectedPathComponent as? DefaultMutableTreeNode)?.userObject) {
                is HitCandidate -> showCandidate(value)
                is LocatorHierarchy.WindowEntry -> {
                    showCandidate(null)
                    showProperties(listOf("窗口" to value.toString(), "窗口 ID" to value.id.toString(),
                        "层级" to value.layer.toString(), "节点数" to value.nodeCount.toString()))
                }
                else -> showCandidate(null)
            }
        }
        hierarchyTree.addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(event: MouseEvent) {
                if (event.clickCount == 2 && hierarchyTree.getPathForLocation(event.x, event.y) != null) {
                    selectedCandidate?.let(toolWindow::openCandidate)
                }
            }
        })

        val preview = JBScrollPane(screenshotCanvas).apply {
            minimumSize = Dimension(132, 80)
            preferredSize = Dimension(540, 425)
        }
        val inspection = OnePixelSplitter(true, "composeLocator.hierarchyProportion", 0.55f).apply {
            firstComponent = section(hierarchyTitle, JBScrollPane(hierarchyTree), 245)
            secondComponent = section(JBLabel("节点属性"), JBScrollPane(propertyTable), 180)
            minimumSize = Dimension(200, 160)
        }
        add(OnePixelSplitter(false, "composeLocator.previewProportion", 0.55f).apply {
            firstComponent = preview
            secondComponent = inspection
        }, BorderLayout.CENTER)
        add(statusLabel, BorderLayout.SOUTH)

        runInBackground(onFailure = {
            captureButton.isEnabled = true
            showFailure("读取设备失败", it)
        }) {
            val devices = toolWindow.listDevices()
            runOnUi {
                setDevices(devices, null)
                statusLabel.text = if (devices.isEmpty()) "连接设备后点击「抓取」" else "点击「抓取」查看设备画面和布局"
                captureButton.isEnabled = true
            }
        }
    }

    private fun section(title: JBLabel, content: JComponent, height: Int) = JPanel(BorderLayout(0, 4)).apply {
        title.border = BorderFactory.createEmptyBorder(3, 4, 1, 4)
        add(title, BorderLayout.NORTH)
        add(content, BorderLayout.CENTER)
        preferredSize = Dimension(365, height)
        minimumSize = Dimension(175, 75)
    }

    private fun zoomButton(text: String, action: () -> Unit) = JButton(text).apply {
        addActionListener {
            action()
            zoomLabel.text = screenshotCanvas.zoomLabel()
        }
    }

    private fun capture() {
        val requested = deviceComboBox.selectedItem as? DeviceDescriptor
        val request = ++requestId
        captureInProgress = true
        captureButton.isEnabled = false
        statusLabel.text = "抓取中…"
        runInBackground(onFailure = { error ->
            finishCapture()
            showFailure("抓取失败", error)
        }) {
            val devices = toolWindow.listDevices()
            val selected = devices.firstOrNull { it.serial == requested?.serial }
                ?: devices.firstOrNull() ?: error("未检测到已连接的 ADB 设备")
            val (viewModel, snapshotResult) = synchronized(toolWindow) {
                toolWindow.selectDevice(selected)
                toolWindow.connect()
                val (screenshot, session) = toolWindow.captureScreenshot()
                ScreenshotDecoder.decode(screenshot, session) to runCatching { toolWindow.snapshot() }
            }
            runOnUi {
                if (request != requestId) return@runOnUi
                setDevices(devices, selected)
                screenshotCanvas.setScreenshot(viewModel)
                val snapshot = snapshotResult.getOrNull()
                hasCapturedNodes = snapshot?.nodes?.isNotEmpty() == true
                showHierarchy(snapshot)
                zoomLabel.text = screenshotCanvas.zoomLabel()
                finishCapture()
                statusLabel.text = if (snapshotResult.isFailure) "画面已抓取。读取布局失败，可点击画面查看命中节点"
                    else "已抓取 ${SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(viewModel.capturedAtMillis))}"
            }
        }
    }

    private fun finishCapture() {
        captureInProgress = false
        captureButton.isEnabled = true
    }

    private fun handleScreenshotClick(imageX: Int, imageY: Int) {
        if (captureInProgress) return
        val request = ++requestId
        statusLabel.text = "正在定位 ($imageX, $imageY)…"
        runInBackground(onFailure = { error ->
            if (request == requestId) showFailure("定位失败", error)
        }) {
            val result = synchronized(toolWindow) { toolWindow.locateCandidates(imageX, imageY) }
            runOnUi {
                if (request != requestId) return@runOnUi
                val candidate = result.candidates.firstOrNull { it.location?.isNavigable == true }
                    ?: result.candidates.firstOrNull()
                if (candidate == null) {
                    hierarchyTree.clearSelection()
                    showCandidate(null)
                    statusLabel.text = "此处没有命中节点"
                    return@runOnUi
                }
                if (!hasCapturedNodes) showHierarchy(LocatorSnapshot(result.candidates, false))
                val path = hierarchy?.pathFor(candidate)
                hierarchyTree.selectionPath = path
                path?.let(hierarchyTree::scrollPathToVisible)
                showCandidate(candidate)
                if (candidate.location?.isNavigable == true) toolWindow.openCandidate(candidate)
                statusLabel.text = "命中 ${result.candidates.size} 个节点"
            }
        }
    }

    private fun showHierarchy(snapshot: LocatorSnapshot?) {
        showCandidate(null)
        val tree = snapshot?.takeIf { it.nodes.isNotEmpty() }?.let(::LocatorHierarchy)
        hierarchy = tree
        val root = tree?.root ?: DefaultMutableTreeNode()
        hierarchyTree.model = DefaultTreeModel(root)
        hierarchyTitle.text = when {
            snapshot == null -> "布局层级"
            snapshot.hasHierarchy -> "布局层级 · ${snapshot.nodes.size} 个节点"
            else -> "窗口分组 · 调试包未提供父子关系"
        }
        for (i in 0 until root.childCount) {
            val window = root.getChildAt(i) as DefaultMutableTreeNode
            hierarchyTree.expandPath(TreePath(window.path))
            for (j in 0 until window.childCount) {
                val windowRoot = window.getChildAt(j) as DefaultMutableTreeNode
                if (!windowRoot.isLeaf) hierarchyTree.expandPath(TreePath(windowRoot.path))
            }
        }
    }

    private fun setDevices(devices: List<DeviceDescriptor>, preferred: DeviceDescriptor?) {
        deviceComboBox.removeAllItems()
        devices.forEach(deviceComboBox::addItem)
        if (preferred != null) deviceComboBox.selectedItem = preferred
        deviceComboBox.isEnabled = devices.isNotEmpty()
    }

    private fun showCandidate(candidate: HitCandidate?) {
        selectedCandidate = candidate
        screenshotCanvas.setSelectedCandidate(candidate)
        showProperties(candidate?.let(::propertiesFor).orEmpty())
    }

    private fun showProperties(rows: List<Pair<String, String>>) {
        propertyModel.rowCount = 0
        rows.forEach { (name, value) -> propertyModel.addRow(arrayOf(name, value)) }
    }

    private fun propertiesFor(node: HitCandidate): List<Pair<String, String>> = buildList {
        val b = node.bounds
        val kind = buildList {
            if (node.flags and 1 != 0) add("语义")
            if (node.flags and 2 != 0) add("合并")
            if (node.flags and 4 != 0) add("布局")
            if (node.flags and 8 != 0) add("窗口根节点")
        }.joinToString(" / ").ifBlank { "手动标记" }
        add("组件" to (node.composableName ?: node.label))
        add("类型" to kind)
        node.text?.let { add("文本" to it) }
        node.role?.let { add("角色" to it) }
        node.semanticsTag?.let { add("测试标签" to it) }
        add("尺寸" to "${b.right - b.left} × ${b.bottom - b.top} px")
        add("边界" to "[${b.left}, ${b.top}, ${b.right}, ${b.bottom}]")
        add("Z 轴" to node.zIndex.toString())
        add("窗口" to (node.windowTitle ?: node.windowId.toString()))
        add("窗口层级" to node.windowLayer.toString())
        add("节点 ID" to node.id.toString())
        node.parentId?.let { add("父节点 ID" to it.toString()) }
        node.sourceId?.let { add("源码 ID" to it.toString()) }
        node.location?.takeIf { it.isNavigable }?.let {
            add("源码" to "${it.relativePath}:${it.line}:${it.column}")
            it.symbol?.let { symbol -> add("符号" to symbol) }
        }
    }

    private fun showFailure(action: String, error: Throwable) {
        statusLabel.text = "$action。${error.message ?: error.javaClass.simpleName}"
        statusLabel.toolTipText = statusLabel.text
    }

    private fun runInBackground(onFailure: (Throwable) -> Unit, action: () -> Unit) {
        ApplicationManager.getApplication().executeOnPooledThread {
            runCatching(action).onFailure { error -> runOnUi { onFailure(error) } }
        }
    }

    private fun runOnUi(action: () -> Unit) {
        ApplicationManager.getApplication().invokeLater(action)
    }
}



private enum class ZoomMode {
    Fit,
    Manual,
}

private class ScreenshotCanvas(
    private val onClick: (x: Int, y: Int) -> Unit,
) : JComponent(), Scrollable {
    private var model: ScreenshotViewModel? = null
    private var selectedCandidate: HitCandidate? = null
    private var zoomMode: ZoomMode = ZoomMode.Fit
    private var manualScale: Double = 1.0

    init {
        preferredSize = Dimension(360, 720)
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(event: MouseEvent) {
                val current = model ?: return
                val placement = placementFor(current.image)
                val imageX = ((event.x - placement.x) / placement.scale).toInt()
                val imageY = ((event.y - placement.y) / placement.scale).toInt()
                if (imageX !in 0 until current.image.width || imageY !in 0 until current.image.height) return
                onClick(imageX, imageY)
            }
        })
    }

    fun setScreenshot(model: ScreenshotViewModel?) {
        this.model = model
        revalidate()
        repaint()
    }

    fun setZoomMode(mode: ZoomMode) {
        zoomMode = mode
        revalidate()
        repaint()
    }

    fun setZoomScale(scale: Double) {
        zoomMode = ZoomMode.Manual
        manualScale = scale.coerceIn(0.1, 4.0)
        revalidate()
        repaint()
    }

    fun zoomBy(factor: Double) {
        val current = model
        val base = if (zoomMode == ZoomMode.Fit && current != null) {
            fitScaleFor(current.image)
        } else {
            manualScale
        }
        setZoomScale(base * factor)
    }

    fun zoomLabel(): String {
        val current = model
        if (zoomMode == ZoomMode.Fit) return "适应"
        return "${(effectiveScale(current?.image) * 100).toInt()}%"
    }

    fun setSelectedCandidate(candidate: HitCandidate?) {
        selectedCandidate = candidate
        repaint()
    }

    override fun paintComponent(graphics: Graphics) {
        super.paintComponent(graphics)
        val current = model ?: return
        val placement = placementFor(current.image)
        graphics.drawImage(
            current.image.getScaledInstance(placement.width, placement.height, Image.SCALE_SMOOTH),
            placement.x,
            placement.y,
            null,
        )
        paintSelectionOutline(graphics as Graphics2D, placement)
    }

    override fun getPreferredSize(): Dimension {
        if (zoomMode == ZoomMode.Fit) return super.getPreferredSize()
        val current = model ?: return super.getPreferredSize()
        val scale = effectiveScale(current.image)
        return Dimension(
            (current.image.width * scale).toInt().coerceAtLeast(DEFAULT_WIDTH),
            (current.image.height * scale).toInt().coerceAtLeast(DEFAULT_HEIGHT),
        )
    }

    override fun getPreferredScrollableViewportSize(): Dimension = preferredSize

    override fun getScrollableUnitIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) = 24

    override fun getScrollableBlockIncrement(visibleRect: Rectangle, orientation: Int, direction: Int) =
        if (orientation == SwingConstants.HORIZONTAL) visibleRect.width else visibleRect.height

    override fun getScrollableTracksViewportWidth() =
        zoomMode == ZoomMode.Fit || ((parent as? JViewport)?.width ?: 0) >= preferredSize.width

    override fun getScrollableTracksViewportHeight() =
        zoomMode == ZoomMode.Fit || ((parent as? JViewport)?.height ?: 0) >= preferredSize.height

    private fun placementFor(image: BufferedImage): ImagePlacement {
        val scale = effectiveScale(image)
        val width = (image.width * scale).toInt().coerceAtLeast(1)
        val height = (image.height * scale).toInt().coerceAtLeast(1)
        val x = ((this.width - width) / 2).coerceAtLeast(0)
        val y = ((this.height - height) / 2).coerceAtLeast(0)
        return ImagePlacement(x, y, width, height, scale)
    }

    private fun effectiveScale(image: BufferedImage?): Double {
        return if (zoomMode == ZoomMode.Fit && image != null) {
            fitScaleFor(image)
        } else {
            manualScale
        }
    }

    private fun fitScaleFor(image: BufferedImage): Double {
        val viewport = (parent as? JViewport)?.extentSize
        val availableWidth = (viewport?.width ?: width).takeIf { it > 0 } ?: DEFAULT_WIDTH
        val availableHeight = (viewport?.height ?: height).takeIf { it > 0 } ?: DEFAULT_HEIGHT
        return minOf(1.0, availableWidth / image.width.toDouble(), availableHeight / image.height.toDouble())
    }

    private fun paintSelectionOutline(graphics: Graphics2D, placement: ImagePlacement) {
        val bounds = selectedCandidate?.bounds ?: return
        val screenshot = Rectangle(placement.x, placement.y, placement.width, placement.height)
        val left = (bounds.left * placement.scale).toInt()
        val top = (bounds.top * placement.scale).toInt()
        val right = (bounds.right * placement.scale).toInt()
        val bottom = (bounds.bottom * placement.scale).toInt()
        val outline = Rectangle(placement.x + left, placement.y + top, right - left, bottom - top)
            .intersection(screenshot)
        if (outline.isEmpty) return

        val overlay = graphics.create() as Graphics2D
        try {
            overlay.clip(screenshot)
            overlay.color = Color(0xE2, 0x58, 0x22)
            overlay.stroke = BasicStroke(2f)
            overlay.drawRect(outline.x, outline.y, outline.width - 1, outline.height - 1)
        } finally {
            overlay.dispose()
        }
    }

    private data class ImagePlacement(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int,
        val scale: Double,
    )

    private companion object {
        const val DEFAULT_WIDTH = 360
        const val DEFAULT_HEIGHT = 720
    }
}
