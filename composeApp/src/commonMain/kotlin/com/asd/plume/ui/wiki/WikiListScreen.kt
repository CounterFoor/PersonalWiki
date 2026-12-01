package com.asd.plume.ui.wiki

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asd.plume.domain.Topic
import com.asd.plume.domain.TopicRepository
import com.asd.plume.navigation.Screen
import com.asd.plume.ui.components.AppBadge
import com.asd.plume.ui.components.AppBottomBar
import com.asd.plume.ui.components.AppIcon
import com.asd.plume.ui.components.AppIconKind
import com.asd.plume.ui.components.ChipRow
import com.asd.plume.ui.components.EmptyState
import com.asd.plume.ui.components.Hairline
import com.asd.plume.ui.components.IconAction
import com.asd.plume.ui.components.PillSearchField
import com.asd.plume.ui.components.SectionHeader
import com.asd.plume.ui.components.StatPill
import com.asd.plume.ui.components.TagPill
import com.asd.plume.ui.components.TopicChip
import com.asd.plume.ui.theme.IconSize
import com.asd.plume.ui.theme.Radius
import com.asd.plume.ui.theme.Spacing
import com.asd.plume.wiki.PageKind
import com.asd.plume.wiki.SearchHit
import com.asd.plume.wiki.SourceKind
import com.asd.plume.wiki.WikiPage
import com.asd.plume.wiki.WikiRepository
import kotlinx.coroutines.launch

/**
 * 百科首页：渐变头图（页数/节点/边）+ 胶囊搜索 + 总览枢纽卡 + 分类列表。
 *
 * 搜索同时覆盖 wiki 页与源文件，命中结果带匹配类型标签（对应 llmwiki 的 search 工具）。
 */
@Composable
fun WikiListScreen(
    repository: WikiRepository,
    topicRepository: TopicRepository,
    onOpenPage: (String) -> Unit,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit,
    onOpenOrbit: (String?) -> Unit,
    onSelectTab: (Screen) -> Unit
) {
    val pages by repository.observePages().collectAsState()
    val topics by topicRepository.observeTopics().collectAsState(initial = emptyList())
    val graph by repository.observeGraph().collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    var showNewNetwork by remember { mutableStateOf(false) }
    var newNetworkName by remember { mutableStateOf("") }
    var showNetworkPicker by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val hits = remember(query, pages, graph) {
        if (query.isBlank()) emptyList() else repository.search(query)
    }
    val overview = pages.firstOrNull { it.kind == PageKind.Overview }
    val sourceCount = graph.nodes.count { it.sourceKind == SourceKind.Source }

    // 知识网络展示与筛选：第一行只放「最近使用」的 3 个网络 + 全量入口，
    // 网络一多时靠底部抽屉（搜索 + 全量列表）来找，避免横向 chips 滑不动。
    val docPages = remember(pages) { pages.filter { it.kind != PageKind.Overview } }
    val pagesPerNetwork = remember(docPages) { docPages.groupingBy { it.topicId }.eachCount() }
    val unassignedCount = pagesPerNetwork[null] ?: 0
    // 「最近使用」在进入页面时快照一次：点击其中某个网络不应让它重新排序（用户会以为点错了）。
    // 只有选到快照之外的网络时才把顺序调到最前；离开页面再回来会重新计算快照。
    var recentSnapshot by remember { mutableStateOf<List<Topic>?>(null) }
    // 只依赖 topics（打开时间已是持久化事实）而不是 docPages：
    // 否则切到某个网络后它的页面被 markUsed 影响排序键，页面「再进入就刷新」会刷出错的顺序。
    LaunchedEffect(topics) {
        // 只在「页面刚打开、还没有快照」时算一次；之后 topics 因 markUsed 变化也不重排，
        // 否则点一下 chip 整行顺序就跳动（用户反馈的 BUG）。
        if (recentSnapshot == null && topics.isNotEmpty()) {
            recentSnapshot = recentNetworks(topics, docPages, limit = 3)
        }
    }
    val recentTopics = recentSnapshot.orEmpty()
    // 展示层：选中的网络若不在快照里（用户从「全部网络」里挑了其它网络），
    // 临时提到最前；快照本身不动，所以「在三个之内点击」不会引起重排。
    val promotedRecent: List<Topic> = run {
        val snapshot = recentSnapshot ?: return@run recentTopics
        val selectedId = selectedTopicId ?: return@run snapshot
        if (selectedId == UnassignedNetworkId || snapshot.any { it.id == selectedId }) {
            return@run snapshot
        }
        val picked = topics.firstOrNull { it.id == selectedId } ?: return@run snapshot
        (listOf(picked) + snapshot).take(3)
    }
    val selectedTopic = topics.firstOrNull { it.id == selectedTopicId }
    val selectedIsUnassigned = selectedTopicId == UnassignedNetworkId
    val selectedIsRecent = selectedTopic != null && recentTopics.any { it.id == selectedTopic.id }
    // 全量入口的文案跟着当前选中态走：选中不在最近列表里的网络时，入口直接显示它的名字。
    val pickerEntryText = when {
        selectedIsUnassigned -> "未归属"
        selectedTopic != null && !selectedIsRecent -> selectedTopic.name
        else -> "全部网络"
    }
    val pickerEntrySelected = selectedIsUnassigned || (selectedTopic != null && !selectedIsRecent)

    // 切换网络时清空标签（与改造前一致）；标签切换则保留网络。
    val selectNetwork: (String?) -> Unit = { id ->
        selectedTopicId = id
        selectedTag = null
        val networkId: String? = id
        val topic = topics.firstOrNull { it.id == networkId }
        if (topic != null && networkId != null && networkId != UnassignedNetworkId) {
            // 只记录使用时间；顺序由 promotedRecent 这一层「声明式提升」决定，
            // 不在点击回调里改快照，避免重组时序导致的顺序抖动。
            scope.launch { topicRepository.markUsed(networkId) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = { AppBottomBar(selected = Screen.Wiki, onSelect = onSelectTab) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = Spacing.screenHorizontal,
                end = Spacing.screenHorizontal,
                top = Spacing.md,
                bottom = Spacing.listBottom
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            item(key = "hero") {
                WikiHero(
                    pageCount = pages.size,
                    sourceCount = sourceCount,
                    edgeCount = graph.edges.size,
                    onOpenGraph = onOpenGraph,
                    onOpenLint = onOpenLint
                )
            }
            item(key = "search") {
                PillSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索页面、源文件与批注"
                )
            }

            // 3D 入口做成整行卡片：hero 里的 3D 小按钮太隐蔽，用户找不到。
            item(key = "orbit-entry") {
                OrbitEntryCard(
                    networkName = selectedTopic?.name,
                    onClick = {
                        val topicForOrbit = selectedTopicId.takeIf { it != UnassignedNetworkId }
                        if (topicForOrbit != null) {
                            scope.launch { topicRepository.markUsed(topicForOrbit) }
                        }
                        onOpenOrbit(topicForOrbit)
                    }
                )
            }

            if (query.isNotBlank()) {
                item(key = "search-header") {
                    SectionHeader(title = "搜索结果", count = hits.size)
                }
                if (hits.isEmpty()) {
                    item(key = "search-empty") {
                        EmptyState(
                            icon = AppIconKind.Search,
                            title = "没有命中",
                            message = "「$query」在页面正文、源文件与批注里都没有出现"
                        )
                    }
                } else {
                    items(hits, key = { it.id }) { hit -> SearchHitCard(hit, onOpenPage) }
                }
                return@LazyColumn
            }

            overview?.let { page ->
                item(key = "hub") { HubCard(page, onOpenPage) }
            }

            // 知识网络：一行只放「最近使用」的 3 个 + 全量入口；
            // 网络再多也从入口进底部抽屉搜索/选择，不再需要横向滑动硬找。
            item(key = "networks") {
                NetworkFilterRow(
                    recentTopics = promotedRecent,
                    selectedTopicId = selectedTopicId,
                    entryText = pickerEntryText,
                    entrySelected = pickerEntrySelected,
                    onPickRecent = { topic ->
                        selectNetwork(if (selectedTopicId == topic.id) null else topic.id)
                    },
                    onOpenPicker = { showNetworkPicker = true }
                )
            }

            // 标签：文档的归类方式，一份文档可以有多个标签
            val allTags = pages.flatMap { it.tags }.distinct().sorted()
            if (allTags.isNotEmpty()) {
                item(key = "tags") {
                    TagFilterRow(
                        allTags = allTags,
                        selectedTag = selectedTag,
                        onSelectTag = { tag -> selectedTag = if (selectedTag == tag) null else tag },
                        onClearTag = { selectedTag = null }
                    )
                }
            }

            val body = docPages
                .filter { page ->
                    when {
                        selectedTopicId == null -> true
                        selectedIsUnassigned -> page.topicId == null
                        else -> page.topicId == selectedTopicId
                    }
                }
                .filter { page -> selectedTag == null || selectedTag in page.tags }
                .sortedByDescending { it.updatedAt }

            item(key = "header") {
                SectionHeader(
                    title = buildString {
                        append(
                            when {
                                selectedIsUnassigned -> "未归属文档"
                                selectedTopic != null -> selectedTopic.name
                                else -> "全部文档"
                            }
                        )
                        if (selectedTag != null) append(" · #").append(selectedTag)
                    },
                    count = body.size,
                    modifier = Modifier.padding(top = Spacing.xs)
                )
            }
            if (body.isEmpty()) {
                item(key = "body-empty") {
                    EmptyState(
                        icon = AppIconKind.Search,
                        title = "这个范围还没有文档",
                        message = "换个知识网络或标签看看"
                    )
                }
            } else {
                items(body, key = { it.path }) { page -> PageCard(page, onOpenPage) }
            }

            item(key = "sources") {
                SourcesSummaryCard(
                    sourceCount = sourceCount,
                    edgeCount = graph.edges.size,
                    danglingCount = graph.dangling.size,
                    onOpenGraph = onOpenGraph
                )
            }
        }
    }

    if (showNetworkPicker) {
        NetworkPickerSheet(
            topics = topics,
            selectedTopicId = selectedTopicId,
            totalCount = docPages.size,
            unassignedCount = unassignedCount,
            pagesPerNetwork = pagesPerNetwork,
            onSelect = { id ->
                selectNetwork(id)
                showNetworkPicker = false
            },
            onCreateNew = {
                // 先关抽屉再弹输入框，避免两个模态叠在一起
                showNetworkPicker = false
                showNewNetwork = true
            },
            onDismiss = { showNetworkPicker = false }
        )
    }

    if (showNewNetwork) {
        AlertDialog(
            onDismissRequest = { showNewNetwork = false; newNetworkName = "" },
            title = { Text("新建知识网络") },
            text = {
                OutlinedTextField(
                    value = newNetworkName,
                    onValueChange = { newNetworkName = it },
                    singleLine = true,
                    label = { Text("网络名") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newNetworkName.isNotBlank(),
                    onClick = {
                        val name = newNetworkName.trim()
                        showNewNetwork = false
                        newNetworkName = ""
                        scope.launch {
                            val created = topicRepository.ensure(name)
                            // 新建即最近使用：下一次打开百科页它就在第一行
                            topicRepository.markUsed(created.id)
                            selectedTopicId = created.id
                            selectedTag = null
                        }
                    }
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showNewNetwork = false; newNetworkName = "" }) { Text("取消") }
            }
        )
    }
}

/** 「未归属」不是真正的知识网络：用一个不会与网络 id 冲突的哨兵表示。 */
internal const val UnassignedNetworkId = "__unassigned__"

/**
 * 最近使用的 [limit] 个知识网络。
 *
 * 排序键取「最近打开时间」与「该网络下页面最近更新时间」的较大者：
 * - 最近打开：用户选中网络 / 新建网络 / 进入 3D 时写入 [Topic.lastUsedAt]（SQLDelight 持久化）；
 * - 最近归属：页面归到该网络后正文更新的时间，由 [WikiPage.updatedAt] 直接推导，无需额外存储。
 * 两者并列（例如全新安装）时按创建时间倒序，保证顺序稳定。
 */
internal fun recentNetworks(topics: List<Topic>, pages: List<WikiPage>, limit: Int = 3): List<Topic> =
    topics
        .map { topic ->
            val latestPageAt = pages.filter { it.topicId == topic.id }.maxOfOrNull { it.updatedAt } ?: 0L
            // 打开网络本身也标记使用：按页面更新时间参与排序时同样记账，
            // 否则「点了没用过的网络 → 页面更新时间盖过打开时间 → 再次进入顺序又变」。
            topic to maxOf(topic.lastUsedAt, latestPageAt)
        }
        .sortedWith(
            compareByDescending<Pair<Topic, Long>> { it.second }
                .thenByDescending { it.first.createdAt }
                .thenBy { it.first.name }
        )
        .take(limit)
        .map { it.first }

/** 全量网络选择抽屉：搜索 + 按名称排序的完整列表 + 未归属 + 新建入口。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetworkPickerSheet(
    topics: List<Topic>,
    selectedTopicId: String?,
    totalCount: Int,
    unassignedCount: Int,
    pagesPerNetwork: Map<String?, Int>,
    onSelect: (String?) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val sortedTopics = remember(topics) { topics.sortedBy { it.name } }
    val filteredTopics = remember(sortedTopics, query) {
        val keyword = query.trim()
        if (keyword.isEmpty()) {
            sortedTopics
        } else {
            sortedTopics.filter {
                it.name.contains(keyword, ignoreCase = true) ||
                    it.description.contains(keyword, ignoreCase = true)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "选择知识网络",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${topics.size} 个网络",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            PillSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索网络名称或描述"
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                item(key = "all-networks") {
                    NetworkOptionRow(
                        title = "全部网络",
                        meta = "共 $totalCount 篇文档",
                        selected = selectedTopicId == null,
                        onClick = { onSelect(null) }
                    )
                }
                item(key = "unassigned") {
                    NetworkOptionRow(
                        title = "未归属",
                        meta = "还没归到网络的 $unassignedCount 篇文档",
                        selected = selectedTopicId == UnassignedNetworkId,
                        onClick = { onSelect(UnassignedNetworkId) }
                    )
                }
                item(key = "divider") {
                    Hairline(modifier = Modifier.padding(vertical = Spacing.xs))
                }
                if (filteredTopics.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = if (topics.isEmpty()) "还没有知识网络，点下面新建一个" else "没有匹配的网络",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = Spacing.sm)
                        )
                    }
                } else {
                    items(filteredTopics, key = { it.id }) { topic ->
                        NetworkOptionRow(
                            title = topic.name,
                            meta = buildString {
                                append(pagesPerNetwork[topic.id] ?: 0).append(" 篇文档")
                                if (topic.description.isNotBlank()) {
                                    append(" · ").append(topic.description)
                                }
                            },
                            selected = selectedTopicId == topic.id,
                            onClick = { onSelect(topic.id) }
                        )
                    }
                }
                item(key = "create") {
                    Surface(
                        onClick = onCreateNew,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(Radius.md),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            AppIcon(
                                kind = AppIconKind.Plus,
                                size = IconSize.sm,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "新建网络",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 抽屉里的一行网络选项：单选框表达当前选中态，副标题给文档数（+ 网络描述）。 */
@Composable
private fun NetworkOptionRow(
    title: String,
    meta: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.md),
        color = if (selected) scheme.secondaryContainer else Color.Transparent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            RadioButton(selected = selected, onClick = null)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) scheme.onSecondaryContainer else scheme.onSurface
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) {
                        scheme.onSecondaryContainer.copy(alpha = 0.8f)
                    } else {
                        scheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/** 第一行筛选：最近使用的知识网络 + 全量入口。抽成独立 composable，供桌面渲染截图复用。 */
@Composable
internal fun NetworkFilterRow(
    recentTopics: List<Topic>,
    selectedTopicId: String?,
    entryText: String,
    entrySelected: Boolean,
    onPickRecent: (Topic) -> Unit,
    onOpenPicker: () -> Unit
) {
    ChipRow {
        recentTopics.forEach { topic ->
            item(key = "recent-${topic.id}") {
                TopicChip(
                    text = topic.name,
                    selected = selectedTopicId == topic.id,
                    onClick = { onPickRecent(topic) }
                )
            }
        }
        // 分隔线 + 描边胶囊：全量入口（打开抽屉）不是「第四个网络」，
        // 用描边/箭头与实心网络 chips 区分开。
        item(key = "all-networks-divider") {
            Box(
                modifier = Modifier
                    .padding(horizontal = Spacing.xs)
                    .width(1.dp)
                    .height(20.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }
        item(key = "all-networks") {
            NetworkPickerPill(
                text = entryText,
                selected = entrySelected,
                onClick = onOpenPicker
            )
        }
    }
}

/** 第二行筛选：标签（全部标签 + 每个 #标签）。 */
@Composable
internal fun TagFilterRow(
    allTags: List<String>,
    selectedTag: String?,
    onSelectTag: (String) -> Unit,
    onClearTag: () -> Unit
) {
    if (allTags.isEmpty()) return
    ChipRow {
        item {
            TopicChip(
                text = "全部标签",
                selected = selectedTag == null,
                onClick = onClearTag
            )
        }
        allTags.forEach { tag ->
            item(key = "tag-$tag") {
                TopicChip(
                    text = "#$tag",
                    selected = selectedTag == tag,
                    onClick = { onSelectTag(tag) }
                )
            }
        }
    }
}

@Composable
private fun WikiHero(
    pageCount: Int,
    sourceCount: Int,
    edgeCount: Int,
    onOpenGraph: () -> Unit,
    onOpenLint: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val brush = Brush.linearGradient(
        listOf(scheme.secondary, lerp(scheme.secondary, scheme.primary, 0.65f))
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.hero))
            .background(brush)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(kind = AppIconKind.Wiki, size = 18.dp, tint = scheme.onSecondary)
            Text(
                text = "  百科",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onSecondary
            )
            Spacer(modifier = Modifier.weight(1f))
            IconAction(
                kind = AppIconKind.Graph,
                label = "图谱",
                onClick = onOpenGraph,
                tint = scheme.onSecondary,
                container = scheme.onSecondary.copy(alpha = 0.18f)
            )
            IconAction(
                kind = AppIconKind.Lint,
                label = "体检",
                onClick = onOpenLint,
                tint = scheme.onSecondary,
                container = scheme.onSecondary.copy(alpha = 0.18f)
            )
        }
        Text(
            text = "知识网络",
            style = MaterialTheme.typography.displaySmall,
            color = scheme.onSecondary
        )
        Text(
            text = "页面之间靠脚注引用与跨页链接相连，写入即更新图谱。",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSecondary.copy(alpha = 0.85f)
        )
        Row(
            modifier = Modifier.padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            StatPill(
                value = pageCount.toString(),
                label = "页面",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
            StatPill(
                value = sourceCount.toString(),
                label = "源文件",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
            StatPill(
                value = edgeCount.toString(),
                label = "引用边",
                container = scheme.onSecondary.copy(alpha = 0.18f),
                content = scheme.onSecondary
            )
        }
    }
}

@Composable
private fun HubCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(page.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.primaryContainer
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            AppBadge(
                text = "总览 · 枢纽页",
                container = scheme.primary,
                content = scheme.onPrimary
            )
            Text(
                text = page.title,
                style = MaterialTheme.typography.headlineSmall,
                color = scheme.onPrimaryContainer
            )
            if (page.description.isNotBlank()) {
                Text(
                    text = page.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text = "进入枢纽页",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
                AppIcon(
                    kind = AppIconKind.Forward,
                    size = 12.dp,
                    tint = scheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
            }
        }
    }
}

@Composable
private fun PageCard(page: WikiPage, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(page.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surface
    ) {
        Row(
            modifier = Modifier.padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(kindContainer(page.kind)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(
                    kind = if (page.kind == PageKind.Entity) {
                        AppIconKind.Tag
                    } else {
                        AppIconKind.Notes
                    },
                    size = IconSize.sm,
                    tint = kindContent(page.kind)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (page.description.isNotBlank()) {
                    Text(
                        text = page.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = page.date,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = page.path,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (page.tags.isNotEmpty()) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        page.tags.take(3).forEach { tag -> TagPill(text = "#$tag") }
                    }
                }
            }
            AppIcon(
                kind = AppIconKind.Forward,
                size = 14.dp,
                tint = scheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }
    }
}

@Composable
private fun SearchHitCard(hit: SearchHit, onOpenPage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.card))
            .clickable { onOpenPage(hit.path) },
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surface
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Text(
                    text = hit.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                AppBadge(
                    text = if (hit.kind == SourceKind.Wiki) "页面" else "源文件",
                    container = if (hit.kind == SourceKind.Wiki) {
                        scheme.secondaryContainer
                    } else {
                        scheme.tertiaryContainer
                    },
                    content = if (hit.kind == SourceKind.Wiki) {
                        scheme.onSecondaryContainer
                    } else {
                        scheme.onTertiaryContainer
                    }
                )
            }
            Text(
                text = hit.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = hit.matchKind.label,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.primary
            )
        }
    }
}

@Composable
private fun SourcesSummaryCard(
    sourceCount: Int,
    edgeCount: Int,
    danglingCount: Int,
    onOpenGraph: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card),
        color = scheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            SectionHeader(
                title = "引用网络",
                actionLabel = "看图谱",
                onAction = onOpenGraph
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                NetworkMetric("源文件", sourceCount.toString())
                NetworkMetric("引用边", edgeCount.toString())
                NetworkMetric("悬空引用", danglingCount.toString())
            }
            Hairline()
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TagPill(text = "脚注引用")
                TagPill(text = "跨页链接")
                TagPill(text = "自动反链")
            }
        }
    }
}

@Composable
private fun NetworkMetric(label: String, value: String) {
    Column {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 页面类型 → 图标底色（概念=主色、实体=赭色、对比=青色）。 */
@Composable
private fun kindContainer(kind: PageKind) = when (kind) {
    PageKind.Entity -> MaterialTheme.colorScheme.tertiaryContainer
    PageKind.Comparison -> MaterialTheme.colorScheme.secondaryContainer
    else -> MaterialTheme.colorScheme.primaryContainer
}

@Composable
private fun kindContent(kind: PageKind) = when (kind) {
    PageKind.Entity -> MaterialTheme.colorScheme.onTertiaryContainer
    PageKind.Comparison -> MaterialTheme.colorScheme.onSecondaryContainer
    else -> MaterialTheme.colorScheme.onPrimaryContainer
}

/**
 * 3D 知识网络入口。
 *
 * 之前只做了 hero 右上角一个 「3D」 小按钮，实测用户根本找不到；
 * 这里改成整行卡片，写清「拖动旋转、点节点进入」，并按当前网络过滤。
 */
@Composable
private fun OrbitEntryCard(
    networkName: String?,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(Radius.card),
        color = scheme.primaryContainer,
        contentColor = scheme.onPrimaryContainer
    ) {
        Row(
            modifier = Modifier.padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(scheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(kind = AppIconKind.Sparkle, size = 20.dp, tint = scheme.primary)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "进入 3D 知识网络",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = networkName?.let { "「$it」的文档立成一座立方体，拖动旋转、点节点进入" }
                        ?: "所有文档立成一座立方体，拖动旋转、点节点进入",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.75f)
                )
            }
            AppIcon(
                kind = AppIconKind.Forward,
                size = 16.dp,
                tint = scheme.onPrimaryContainer.copy(alpha = 0.7f)
            )
        }
    }
}

/**
 * 全量网络入口：描边胶囊 + 向下箭头，明确表达「点开是选择器」，不是第四个网络。
 */
@Composable
private fun NetworkPickerPill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (selected) scheme.primaryContainer else Color.Transparent
    val content = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = container,
        contentColor = content,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) scheme.primary.copy(alpha = 0.45f) else scheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            Text(text = text, style = MaterialTheme.typography.labelLarge)
            AppIcon(
                kind = AppIconKind.Forward,
                size = 12.dp,
                tint = content.copy(alpha = 0.85f),
                modifier = Modifier.rotate(90f)
            )
        }
    }
}
