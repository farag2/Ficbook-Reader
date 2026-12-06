package dev.ficreader.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ficreader.Graph
import dev.ficreader.data.ChapterContent
import dev.ficreader.data.FicDetails
import dev.ficreader.data.HistoryEntry
import dev.ficreader.data.Paragraph
import dev.ficreader.data.ReaderFont
import dev.ficreader.data.ReaderTheme
import dev.ficreader.data.Settings
import dev.ficreader.data.SpanKind
import dev.ficreader.ui.components.ErrorView
import dev.ficreader.ui.components.Load
import dev.ficreader.ui.components.LoadingView
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.LocalSettings
import dev.ficreader.ui.theme.ReaderColors
import dev.ficreader.ui.theme.family
import dev.ficreader.ui.theme.readerColors
import dev.ficreader.ui.theme.readerColorScheme
import dev.ficreader.ui.theme.isAppDark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class ReaderViewModel(private val ficUrl: String, startUrl: String, startItem: Int, startOffset: Int) : ViewModel() {
    private val repo = Graph.repo

    private val _chapter = MutableStateFlow<Load<ChapterContent>>(Load.Loading)
    val chapter = _chapter.asStateFlow()
    private val _fic = MutableStateFlow<FicDetails?>(null)
    val fic = _fic.asStateFlow()

    var currentUrl: String = startUrl.substringBefore('#')
        private set
    /** The position to jump to after the chapter loads. */
    var restoreItem = startItem
        private set
    var restoreOffset = startOffset
        private set

    init {
        viewModelScope.launch { val _ = runCatching { _fic.value = repo.ficForReader(ficUrl) } }
        load()
        viewModelScope.launch { Graph.session.drop(1).collect { if (_chapter.value is Load.Error) load() } }
    }

    fun load() {
        _chapter.value = Load.Loading
        val url = currentUrl
        viewModelScope.launch {
            _chapter.value = try { Load.Ready(repo.chapter(url)) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Load.Error(e) }
            if (_chapter.value is Load.Ready) save(restoreItem, restoreOffset)
        }
    }

    fun open(url: String) {
        currentUrl = url.substringBefore('#')
        restoreItem = 0
        restoreOffset = 0
        load()
    }

    fun chapterIndex(): Int {
        val chapters = _fic.value?.chapters ?: return 0
        return chapters.indexOfFirst { it.url == currentUrl }.coerceAtLeast(0)
    }

    fun save(item: Int, offset: Int) {
        restoreItem = item
        restoreOffset = offset
        val ch = (_chapter.value as? Load.Ready)?.value ?: return
        val fic = _fic.value
        viewModelScope.launch {
            Graph.store.saveProgress(
                HistoryEntry(
                    ficId = ch.ficId.ifBlank { fic?.id.orEmpty() },
                    title = fic?.title ?: ch.title,
                    author = fic?.authors?.joinToString { it.name }.orEmpty(),
                    chapterUrl = currentUrl,
                    chapterTitle = ch.title.ifBlank { fic?.title.orEmpty() },
                    chapterIndex = chapterIndex(),
                    chapterCount = fic?.chapters?.size?.coerceAtLeast(1) ?: 1,
                    paragraph = item,
                    offset = offset,
                    updatedAt = System.currentTimeMillis(),
                )
            )
        }
    }
}

private fun Context.findActivity(): Activity? {
    var c = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun Paragraph.annotated(): AnnotatedString = buildAnnotatedString {
    append(text)
    styles.forEach { r ->
        val style = when (r.kind) {
            SpanKind.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            SpanKind.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            SpanKind.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
            SpanKind.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
        }
        addStyle(style, r.start, r.end)
    }
}

@OptIn(ExperimentalMaterial3Api::class, FlowPreview::class)
@Composable
fun ReaderScreen(ficUrl: String, chapterUrl: String, startItem: Int, startOffset: Int) {
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val colors = readerColors(settings)
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val vm: ReaderViewModel = viewModel(key = "reader-$ficUrl") { ReaderViewModel(ficUrl, chapterUrl, startItem, startOffset) }
    val state by vm.chapter.collectAsStateWithLifecycle()
    val fic by vm.fic.collectAsStateWithLifecycle()
    var bars by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }

    // The screen stays on, volume keys turn pages, system bars are hidden.
    DisposableEffect(settings.keepScreenOn) {
        view.keepScreenOn = settings.keepScreenOn
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(settings.volumeKeys) {
        Graph.volumeKeysActive = settings.volumeKeys
        onDispose { Graph.volumeKeysActive = false }
    }
    val appDark = isAppDark(settings)
    val window = view.context.findActivity()?.window
    DisposableEffect(bars, window, colors.isDark) {
        val ctl = window?.let { WindowCompat.getInsetsController(it, view) }
        ctl?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (bars) ctl?.show(WindowInsetsCompat.Type.systemBars()) else ctl?.hide(WindowInsetsCompat.Type.systemBars())
        ctl?.isAppearanceLightStatusBars = !colors.isDark
        ctl?.isAppearanceLightNavigationBars = !colors.isDark
        onDispose {
            ctl?.show(WindowInsetsCompat.Type.systemBars())
            ctl?.isAppearanceLightStatusBars = !appDark
            ctl?.isAppearanceLightNavigationBars = !appDark
        }
    }

    MaterialTheme(colorScheme = readerColorScheme(settings, colors)) {
    Box(Modifier.fillMaxSize().background(colors.background)) {
        when (val s = state) {
            Load.Loading -> LoadingView()
            is Load.Error -> Box(Modifier.statusBarsPadding()) { ErrorView(s.error, onRetry = { vm.load() }) }
            is Load.Ready -> {
                val content = s.value
                val listState = remember(content) { LazyListState(vm.restoreItem, vm.restoreOffset) }
                LaunchedEffect(listState) {
                    snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                        .debounce(700)
                        .collect { (i, o) -> vm.save(i, o) }
                }
                LaunchedEffect(listState) {
                    Graph.volumeKeys.collect { dir ->
                        val h = listState.layoutInfo.viewportSize.height
                        listState.animateScrollBy(dir * h * 0.9f)
                    }
                }
                ChapterText(
                    content = content,
                    settings = settings,
                    colors = colors,
                    listState = listState,
                    onTap = { bars = !bars },
                    onPrev = content.prevUrl?.let { u -> { vm.open(u) } },
                    onNext = content.nextUrl?.let { u -> { vm.open(u) } },
                    onToc = { sheet = "toc" },
                )
                // Bottom bar: chapter progress and navigation.
                val progress by remember(listState) {
                    derivedStateOf {
                        val total = listState.layoutInfo.totalItemsCount
                        if (total <= 1) 0f else (listState.firstVisibleItemIndex.toFloat() / (total - 1)).coerceIn(0f, 1f)
                    }
                }
                AnimatedVisibility(
                    bars, Modifier.align(Alignment.BottomCenter),
                    enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                ) {
                    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
                        Column(Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
                            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { content.prevUrl?.let(vm::open) }, enabled = content.prevUrl != null) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Предыдущая часть")
                                }
                                Text(
                                    fic?.let { f -> if (f.chapters.size > 1) "Часть ${vm.chapterIndex() + 1} из ${f.chapters.size}" else null }
                                        ?: "${(progress * 100).roundToInt()}%",
                                    modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                                IconButton(onClick = { content.nextUrl?.let(vm::open) }, enabled = content.nextUrl != null) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "Следующая часть")
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            bars || state !is Load.Ready, Modifier.align(Alignment.TopCenter),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            TopAppBar(
                title = {
                    Column {
                        Text(fic?.title ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        (state as? Load.Ready)?.value?.title?.takeIf { it.isNotBlank() && it != fic?.title }?.let {
                            Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") } },
                actions = {
                    if ((fic?.chapters?.size ?: 0) > 1) IconButton(onClick = { sheet = "toc" }) { Icon(Icons.AutoMirrored.Filled.List, "Содержание") }
                    IconButton(onClick = { sheet = "settings" }) { Icon(Icons.Outlined.TextFields, "Оформление") }
                    IconButton(onClick = { nav.web(vm.currentUrl) }) { Icon(Icons.Outlined.Public, "Открыть на сайте") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        }
    }
    }

    when (sheet) {
        "settings" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                ReaderSettingsPanel(settings) { f -> scope.launch { Graph.store.update(f) } }
            }
        }
        "toc" -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            val chapters = fic?.chapters.orEmpty()
            val current = vm.chapterIndex()
            val tocState = rememberLazyListState((current - 3).coerceAtLeast(0))
            LazyColumn(state = tocState, contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(chapters, key = { _, c -> c.id }) { i, c ->
                    ListItem(
                        modifier = Modifier.clickable { sheet = null; vm.open(c.url) },
                        leadingContent = { Text("${i + 1}", style = MaterialTheme.typography.labelLarge) },
                        supportingContent = c.date?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
                        colors = if (i == current) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
                    ) { Text(c.title, fontWeight = if (i == current) FontWeight.Bold else null) }
                }
            }
        }
    }
}

@Composable
private fun ChapterText(
    content: ChapterContent,
    settings: Settings,
    colors: ReaderColors,
    listState: LazyListState,
    onTap: () -> Unit,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onToc: () -> Unit,
) {
    // Styles are computed once per settings, not for every paragraph on every recomposition.
    val base = remember(settings.font, settings.fontSize, settings.lineHeight, colors.text) {
        TextStyle(
            fontFamily = settings.font.family(),
            fontSize = settings.fontSize.sp,
            lineHeight = (settings.fontSize * settings.lineHeight).sp,
            color = colors.text,
            hyphens = Hyphens.Auto,
            lineBreak = LineBreak.Paragraph,
            localeList = LocaleList("ru"),
        )
    }
    val bodyStyle = remember(base, settings.justify, settings.paragraphIndent) {
        base.copy(
            textAlign = if (settings.justify) TextAlign.Justify else TextAlign.Start,
            textIndent = if (settings.paragraphIndent) TextIndent(firstLine = 1.5.em) else null,
        )
    }
    val centeredStyle = remember(base) { base.copy(textAlign = TextAlign.Center) }
    val paragraphs = remember(content) { content.paragraphs.map { it to it.annotated() } }
    val gap = if (settings.paragraphIndent) 2.dp else (settings.fontSize * 0.6f).dp

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        item(key = "header") {
            Column(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing).padding(top = 24.dp, bottom = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    content.title, style = base.copy(fontSize = (settings.fontSize * 1.3f).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                        lineHeight = (settings.fontSize * 1.3f * 1.25f).sp),
                )
                content.date?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = colors.secondary, modifier = Modifier.padding(top = 6.dp)) }
            }
        }
        if (content.notesBefore.isNotEmpty()) item(key = "notes-before") { Notes("Примечания", content.notesBefore, base, colors) }
        itemsIndexed(paragraphs, key = { i, _ -> i }, contentType = { _, _ -> "p" }) { _, (p, text) ->
            Text(
                text,
                style = if (p.centered) centeredStyle else bodyStyle,
                modifier = Modifier.fillMaxWidth().padding(vertical = gap / 2),
            )
        }
        if (content.notesAfter.isNotEmpty()) item(key = "notes-after") { Notes("Примечания", content.notesAfter, base, colors) }
        item(key = "footer") {
            Column(
                Modifier.fillMaxWidth().padding(top = 32.dp, bottom = 48.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HorizontalDivider(color = colors.secondary.copy(alpha = 0.3f))
                if (onNext != null) {
                    Button(onClick = onNext, modifier = Modifier.fillMaxWidth()) {
                        Text("Следующая часть")
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.padding(start = 8.dp))
                    }
                } else {
                    Text("Конец", style = MaterialTheme.typography.titleMedium, color = colors.secondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPrev != null) OutlinedButton(onClick = onPrev) { Text("Предыдущая") }
                    if (onPrev != null || onNext != null) OutlinedButton(onClick = onToc) { Text("Содержание") }
                }
            }
        }
    }
}

@Composable
private fun Notes(title: String, paragraphs: List<Paragraph>, base: TextStyle, colors: ReaderColors) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.secondary.copy(alpha = 0.10f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = colors.secondary)
        val small = remember(base, colors.text) {
            base.copy(fontSize = base.fontSize * 0.85f, lineHeight = base.lineHeight * 0.85f, color = colors.text.copy(alpha = 0.85f))
        }
        val texts = remember(paragraphs) { paragraphs.map { it.annotated() } }
        texts.forEach { Text(it, style = small) }
    }
}

// --------------------------------------------- reading settings panel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsPanel(settings: Settings, update: ((Settings) -> Settings) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Тема страницы", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderTheme.entries.forEach { t ->
                FilterChip(
                    selected = settings.readerTheme == t,
                    onClick = { update { it.copy(readerTheme = t) } },
                    label = { Text(t.title) },
                    leadingIcon = {
                        Box(
                            Modifier.padding(2.dp).clip(RoundedCornerShape(50)).background(themeSwatch(t))
                                .padding(8.dp)
                        )
                    },
                )
            }
        }
        Text("Шрифт", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReaderFont.entries.forEach { f ->
                FilterChip(
                    selected = settings.font == f,
                    onClick = { update { it.copy(font = f) } },
                    label = { Text(f.title, fontFamily = f.family()) },
                )
            }
        }
        Text("Размер текста: ${settings.fontSize.roundToInt()}", style = MaterialTheme.typography.labelLarge)
        SettingSlider(settings.fontSize, 12f..32f, steps = 19) { v -> update { it.copy(fontSize = v.roundToInt().toFloat()) } }
        Text("Межстрочный интервал: ${"%.1f".format(settings.lineHeight)}", style = MaterialTheme.typography.labelLarge)
        SettingSlider(settings.lineHeight, 1.1f..2.2f, steps = 10) { v -> update { it.copy(lineHeight = (v * 10).roundToInt() / 10f) } }
        SwitchRow("Красная строка", settings.paragraphIndent) { v -> update { it.copy(paragraphIndent = v) } }
        SwitchRow("Выравнивание по ширине", settings.justify) { v -> update { it.copy(justify = v) } }
        SwitchRow("Не гасить экран", settings.keepScreenOn) { v -> update { it.copy(keepScreenOn = v) } }
        SwitchRow("Листать клавишами громкости", settings.volumeKeys) { v -> update { it.copy(volumeKeys = v) } }
    }
}

private fun themeSwatch(t: ReaderTheme): Color = when (t) {
    ReaderTheme.APP -> Color(0xFF8B4A12)
    ReaderTheme.PAPER -> Color(0xFFFCFAF5)
    ReaderTheme.SEPIA -> Color(0xFFE8D5B0)
    ReaderTheme.NIGHT -> Color(0xFF1E2228)
    ReaderTheme.BLACK -> Color.Black
}

@Composable
fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Settings slider: while dragging it does not wait for the value to be saved and come back. */
@Composable
private fun SettingSlider(value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    val state = rememberSliderState(value, steps, range)
    LaunchedEffect(value) { if (!state.isDragging) state.value = value }
    Slider(state, onValueChange = { state.value = it; onChange(it) })
}
