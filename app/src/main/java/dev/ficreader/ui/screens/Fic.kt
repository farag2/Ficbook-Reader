package dev.ficreader.ui.screens

import android.content.Intent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkAdded
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ficreader.Graph
import dev.ficreader.data.ChallengeException
import dev.ficreader.data.ExportState
import dev.ficreader.data.FicDetails
import dev.ficreader.data.HistoryEntry
import dev.ficreader.data.LoginRequiredException
import dev.ficreader.data.UserCollection
import dev.ficreader.ui.components.ErrorView
import dev.ficreader.ui.components.FicBadges
import dev.ficreader.ui.components.Load
import dev.ficreader.ui.components.LoadingView
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.LocalSettings
import dev.ficreader.ui.components.WebMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class FicViewModel(private val url: String) : ViewModel() {
    private val repo = Graph.repo
    private val _fic = MutableStateFlow<Load<FicDetails>>(Load.Loading)
    val fic = _fic.asStateFlow()
    private val _read = MutableStateFlow<Boolean?>(null)
    val read = _read.asStateFlow()
    private val _collections = MutableStateFlow<Load<List<UserCollection>>?>(null)
    val collections = _collections.asStateFlow()
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** An action that requires a login or a check: the screen shows the right transition. */
    val needAuth = MutableSharedFlow<Throwable>(extraBufferCapacity = 1)

    init {
        load()
        viewModelScope.launch { Graph.session.drop(1).collect { load(silent = true) } }
    }

    fun load(silent: Boolean = false) {
        if (!silent) _fic.value = Load.Loading
        viewModelScope.launch {
            try {
                val d = repo.fic(url)
                _fic.value = Load.Ready(d)
                if (d.loggedIn) _read.value = repo.readState(d.actionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!silent || _fic.value !is Load.Ready) _fic.value = Load.Error(e)
            }
        }
    }

    private fun current(): FicDetails? = (_fic.value as? Load.Ready)?.value

    private fun action(optimistic: (FicDetails) -> FicDetails, revert: (FicDetails) -> FicDetails, ok: String, call: suspend (FicDetails) -> Unit) {
        val d = current() ?: return
        _fic.value = Load.Ready(optimistic(d))
        viewModelScope.launch {
            try {
                call(d)
                messages.tryEmit(ok)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                current()?.let { _fic.value = Load.Ready(revert(it)) }
                if (e is LoginRequiredException || e is ChallengeException) needAuth.tryEmit(e)
                else messages.tryEmit(e.message ?: "Не получилось")
            }
        }
    }

    fun toggleLike() {
        val d = current() ?: return
        val to = !d.liked
        val f: (FicDetails) -> FicDetails = { it.copy(liked = to, likeCount = it.likeCount + if (to) 1 else -1) }
        val r: (FicDetails) -> FicDetails = { it.copy(liked = !to, likeCount = it.likeCount - if (to) 1 else -1) }
        action(f, r, if (to) "Добавлено в понравившиеся" else "Убрано из понравившихся") { repo.setLiked(it.actionId, to) }
    }

    fun toggleFollow() {
        val d = current() ?: return
        val to = !d.followed
        val f: (FicDetails) -> FicDetails = { it.copy(followed = to, followCount = it.followCount + if (to) 1 else -1) }
        val r: (FicDetails) -> FicDetails = { it.copy(followed = !to, followCount = it.followCount - if (to) 1 else -1) }
        action(f, r, if (to) "Вы ждёте продолжения" else "Подписка отменена") { repo.setFollowed(it.actionId, to) }
    }

    fun toggleRead() {
        val d = current() ?: return
        val to = _read.value != true
        _read.value = to
        viewModelScope.launch {
            try {
                repo.setRead(d.actionId, to)
                messages.tryEmit(if (to) "Отмечено как прочитанное" else "Отметка снята")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _read.value = !to
                if (e is LoginRequiredException || e is ChallengeException) needAuth.tryEmit(e) else messages.tryEmit(e.message ?: "Не получилось")
            }
        }
    }

    fun loadCollections() {
        val d = current() ?: return
        _collections.value = Load.Loading
        viewModelScope.launch {
            _collections.value = try { Load.Ready(repo.collectionsFor(d.actionId)) } catch (e: CancellationException) { throw e } catch (e: Throwable) { Load.Error(e) }
        }
    }

    fun closeCollections() { _collections.value = null }

    fun toggleCollection(c: UserCollection) {
        val d = current() ?: return
        fun patch(inIt: Boolean) = _collections.update { s ->
            (s as? Load.Ready)?.let { r -> Load.Ready(r.value.map { if (it.id == c.id) it.copy(containsFic = inIt, count = it.count + if (inIt) 1 else -1) else it }) } ?: s
        }
        patch(!c.containsFic)
        viewModelScope.launch {
            try {
                if (c.containsFic) repo.removeFromCollection(c.id, d.actionId) else repo.addToCollection(c.id, d.actionId)
                messages.tryEmit(if (c.containsFic) "Убрано из «${c.name}»" else "Добавлено в «${c.name}»")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                patch(c.containsFic)
                messages.tryEmit(e.message ?: "Не получилось")
            }
        }
    }

    fun createCollection(name: String, isPublic: Boolean) {
        val d = current() ?: return
        viewModelScope.launch {
            try {
                repo.createCollection(name, isPublic, d.actionId)
                messages.tryEmit("Сборник «$name» создан")
                loadCollections()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                messages.tryEmit(e.message ?: "Не получилось")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FicScreen(url: String) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val vm: FicViewModel = viewModel(key = "fic-$url") { FicViewModel(url) }
    val state by vm.fic.collectAsStateWithLifecycle()
    val read by vm.read.collectAsStateWithLifecycle()
    val collections by vm.collections.collectAsStateWithLifecycle()
    val history by Graph.store.history.collectAsStateWithLifecycle(emptyList())
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(vm) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(vm) {
        vm.needAuth.collect { e ->
            if (e is ChallengeException) nav.web(e.url, WebMode.CHALLENGE) else nav.login()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад") }
                },
                actions = {
                    IconButton(onClick = {
                        val title = (state as? Load.Ready)?.value?.title.orEmpty()
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "$title\n${url.substringBefore('?')}")
                        ctx.startActivity(Intent.createChooser(send, "Поделиться"))
                    }) { Icon(Icons.Outlined.Share, "Поделиться") }
                    IconButton(onClick = { nav.web(url) }) { Icon(Icons.Outlined.Public, "Открыть на сайте") }
                },
            )
        },
    ) { pad ->
        when (val s = state) {
            Load.Loading -> LoadingView(Modifier.padding(pad))
            is Load.Error -> Column(Modifier.padding(pad)) { ErrorView(s.error, onRetry = { vm.load() }) }
            is Load.Ready -> FicContent(
                fic = s.value,
                read = read,
                history = history.firstOrNull { it.ficId == s.value.id },
                pad = pad,
                vm = vm,
            )
        }
    }

    collections?.let { c ->
        ModalBottomSheet(onDismissRequest = { vm.closeCollections() }) {
            CollectionsSheet(c, onToggle = vm::toggleCollection, onCreate = vm::createCollection, onRetry = vm::loadCollections)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FicContent(fic: FicDetails, read: Boolean?, history: HistoryEntry?, pad: PaddingValues, vm: FicViewModel) {
    val nav = LocalNav.current
    val settings = LocalSettings.current
    var showSpoilers by rememberSaveable { mutableStateOf(!settings.hideSpoilerTags) }
    val pdfStates by Graph.pdf.state.collectAsStateWithLifecycle()
    val pdfState = pdfStates[fic.id]
    val startUrl = fic.chapters.firstOrNull()?.url ?: fic.url

    LazyColumn(
        contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 24.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(fic.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    fic.authors.forEach { a ->
                        TextButton(onClick = { nav.web(a.url) }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(a.name + (a.role?.takeIf { it != "автор" }?.let { " ($it)" } ?: ""))
                        }
                    }
                }
                FicBadges(fic.direction, fic.rating, fic.status, fic.hot)
                val meta = listOfNotNull(
                    fic.size,
                    "♥ ${fic.likeCount}",
                    if (fic.followCount > 0) "ждут: ${fic.followCount}" else null,
                ).joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                // Main button: continue from where the reader stopped, or start.
                if (history != null) {
                    Button(
                        onClick = { nav.reader(fic.url, history.chapterUrl, history.paragraph, history.offset) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (fic.chapters.size > 1) "Продолжить: часть ${history.chapterIndex + 1}" else "Продолжить чтение",
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Button(onClick = { nav.reader(fic.url, startUrl) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Читать")
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    ActionToggle(fic.liked, if (fic.liked) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder, "Нравится") { vm.toggleLike() }
                    ActionToggle(fic.followed, if (fic.followed) Icons.Outlined.Notifications else Icons.Outlined.NotificationsNone, "Подписка") { vm.toggleFollow() }
                    ActionToggle(false, Icons.Outlined.BookmarkAdd, "В сборник") {
                        if (fic.loggedIn) vm.loadCollections() else nav.login()
                    }
                    ActionToggle(read == true, if (read == true) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked, "Прочитано") {
                        if (fic.loggedIn) vm.toggleRead() else nav.login()
                    }
                    ActionToggle(pdfState is ExportState.Running, Icons.Outlined.PictureAsPdf, "Скачать PDF") {
                        if (pdfState !is ExportState.Running) Graph.pdf.start(fic.url, fic.id)
                    }
                }
                PdfProgress(fic.id, pdfState)
                if (!fic.loggedIn) Text(
                    "Войдите, чтобы ставить «нравится», подписываться и добавлять в сборники",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                )

                if (fic.fandoms.isNotEmpty()) {
                    Label("Фэндом")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        fic.fandoms.forEach { f -> AssistChip(onClick = { nav.ficList(f.name, f.url) }, label = { Text(f.name) }) }
                    }
                }
                if (fic.pairings.isNotEmpty()) {
                    Label("Пэйринг и персонажи")
                    Text(fic.pairings.joinToString(", ") { it.name }, style = MaterialTheme.typography.bodyMedium)
                }
                fic.description?.let {
                    Label("Описание")
                    Text(it, style = MaterialTheme.typography.bodyMedium)
                }
                if (fic.tags.isNotEmpty()) {
                    val spoilers = fic.tags.count { it.spoiler }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label("Метки", Modifier.weight(1f))
                        if (spoilers > 0) TextButton(onClick = { showSpoilers = !showSpoilers }) {
                            Text(if (showSpoilers) "Скрыть спойлеры" else "Спойлеры ($spoilers)")
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        fic.tags.filter { showSpoilers || !it.spoiler }.forEach { t ->
                            AssistChip(
                                onClick = { nav.ficList(t.name, t.url) },
                                label = { Text(t.name) },
                                colors = if (t.spoiler) androidx.compose.material3.AssistChipDefaults.assistChipColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                ) else androidx.compose.material3.AssistChipDefaults.assistChipColors(),
                            )
                        }
                    }
                }
                fic.info.forEach { InfoCard(it.label, it.text) }
            }
        }

        if (fic.chapters.isNotEmpty()) {
            item {
                Text(
                    "Содержание · ${fic.chapters.size}",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
                )
            }
            itemsIndexed(fic.chapters, key = { _, c -> c.id }) { i, ch ->
                val here = history?.chapterUrl?.substringBefore('#') == ch.url
                ListItem(
                    modifier = Modifier.clickable {
                        if (here) nav.reader(fic.url, ch.url, history.paragraph, history.offset) else nav.reader(fic.url, ch.url)
                    },
                    leadingContent = {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline)
                    },
                    supportingContent = {
                        Text(
                            listOfNotNull(ch.date, if (here) "вы остановились здесь" else null).joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    },
                    colors = if (here) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
                ) { Text(ch.title, fontWeight = if (here) FontWeight.Bold else null) }
                HorizontalDivider(Modifier.padding(start = 56.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 6.dp),
    )
}

@Composable
private fun ActionToggle(checked: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
        FilledTonalIconToggleButton(checked = checked, onCheckedChange = { onClick() }) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
private fun InfoCard(label: String, text: String) {
    var open by rememberSaveable(label) { mutableStateOf(text.length < 300) }
    Card(
        onClick = { open = !open },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null, Modifier.size(20.dp))
            }
            Text(
                text, style = MaterialTheme.typography.bodySmall,
                maxLines = if (open) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CollectionsSheet(
    state: Load<List<UserCollection>>,
    onToggle: (UserCollection) -> Unit,
    onCreate: (String, Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var isPublic by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
        Text(
            "Сборники", style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        when (state) {
            Load.Loading -> Row(Modifier.fillMaxWidth().padding(32.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            is Load.Error -> Column(Modifier.padding(16.dp)) { ErrorView(state.error, onRetry, compact = true) }
            is Load.Ready -> {
                if (state.value.isEmpty()) Text(
                    "У вас пока нет сборников", modifier = Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                state.value.forEach { c ->
                    ListItem(
                        modifier = Modifier.clickable { onToggle(c) },
                        leadingContent = { Checkbox(checked = c.containsFic, onCheckedChange = { onToggle(c) }) },
                        supportingContent = { Text("${c.count} ${worksWord(c.count)} · " + if (c.isPublic) "открытый" else "личный") },
                        trailingContent = { if (c.containsFic) Icon(Icons.Outlined.BookmarkAdded, null, tint = MaterialTheme.colorScheme.primary) },
                    ) { Text(c.name) }
                }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text("Новый сборник") }, modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = isPublic, onCheckedChange = { isPublic = it })
                Text("  Открытый", modifier = Modifier.weight(1f))
                Button(onClick = { onCreate(name.trim(), isPublic); name = "" }, enabled = name.isNotBlank()) {
                    Icon(Icons.Outlined.Add, null); Text(" Создать и добавить")
                }
            }
        }
    }
}

/** PDF saving progress and result. */
@Composable
private fun PdfProgress(ficId: String, state: ExportState?) {
    val ctx = LocalContext.current
    val nav = LocalNav.current
    when (state) {
        null -> Unit
        is ExportState.Running -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            state.waiting -> "PDF: сайт просит не спешить, жду полминуты… Скачано ${state.done} из ${state.total}"
                            state.done < state.total -> "PDF: скачиваю главы ${state.done} из ${state.total}…"
                            else -> "PDF: собираю книгу…"
                        },
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { Graph.pdf.cancel(ficId) }) { Text("Отмена") }
                }
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { if (state.total == 0) 0f else state.done.toFloat() / state.total },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        is ExportState.Paused -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val error = state.error
            val check = error as? ChallengeException
            Column(Modifier.padding(12.dp)) {
                Text(
                    if (check != null) "Сайт просит проверку браузера" else "Загрузка PDF прервалась",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    buildString {
                        // System network messages come in English: replace them with a clear phrase.
                        val reason = error.message?.takeIf { m -> m.any { it in 'а'..'я' } } ?: "Нет связи с сайтом"
                        if (check == null) append(reason).append(". ")
                        append("Скачано глав: ${state.done} из ${state.total}, они сохранены. ")
                        append(if (check != null) "После проверки загрузка продолжится сама с этого места." else "Загрузка продолжится с этого места.")
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { Graph.pdf.cancel(ficId) }) { Text("Отмена") }
                    if (check != null) {
                        TextButton(onClick = { Graph.pdf.resume(ficId) }) { Text("Повторить") }
                        TextButton(onClick = { nav.web(check.url, WebMode.CHALLENGE) }) { Text("Пройти проверку") }
                    } else {
                        TextButton(onClick = { Graph.pdf.resume(ficId) }) { Text("Продолжить") }
                    }
                }
            }
        }
        is ExportState.Done -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("PDF сохранён в «Загрузки/Фикридер»", style = MaterialTheme.typography.titleSmall)
                Text(state.fileName, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { Graph.pdf.dismiss(ficId) }) { Text("Скрыть") }
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("application/pdf")
                            .putExtra(Intent.EXTRA_STREAM, state.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        ctx.startActivity(Intent.createChooser(send, "Отправить PDF"))
                    }) { Text("Отправить") }
                    TextButton(onClick = {
                        val view = Intent(Intent.ACTION_VIEW).setDataAndType(state.uri, "application/pdf")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        runCatching { ctx.startActivity(view) }.onFailure {
                            android.widget.Toast.makeText(ctx, "Нет приложения для просмотра PDF", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }) { Text("Открыть") }
                }
            }
        }
        is ExportState.Failed -> Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Не удалось сохранить PDF: ${state.error.message ?: state.error::class.simpleName}",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { Graph.pdf.dismiss(ficId) }) { Text("OK") }
            }
        }
    }
}

/** Russian plural form of the word "work" for a count (1, 2-4, 5+, 21…). */
private fun worksWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> "работ"
        m10 == 1 -> "работа"
        m10 in 2..4 -> "работы"
        else -> "работ"
    }
}
