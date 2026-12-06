package dev.ficreader.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ficreader.Graph
import dev.ficreader.data.AccountSection
import dev.ficreader.data.BASE_URL
import dev.ficreader.data.CollectionRef
import dev.ficreader.data.FicSummary
import dev.ficreader.data.HistoryEntry
import dev.ficreader.data.Page
import dev.ficreader.ui.components.EmptyView
import dev.ficreader.ui.components.FicCard
import dev.ficreader.ui.components.Load
import dev.ficreader.ui.components.LoadContent
import dev.ficreader.ui.components.LoadViewModel
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.PagedList
import dev.ficreader.ui.components.PagedViewModel
import dev.ficreader.ui.components.ScreenScaffold
import dev.ficreader.ui.components.WebMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

// ------------------------------------------------------------- Favorites

@Composable
fun FavoritesScreen() {
    val nav = LocalNav.current
    val user by Graph.repo.user.collectAsStateWithLifecycle()
    // On first open, find out whether the session from the previous launch is still alive.
    val check: LoadViewModel<Unit> = viewModel(key = "user-check") { LoadViewModel { Graph.repo.ensureUserKnown() } }
    val checkState by check.state.collectAsStateWithLifecycle()

    if (!user.loggedIn) {
        ScreenScaffold("Избранное", tab = true) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (val s = checkState) {
                    Load.Loading -> dev.ficreader.ui.components.LoadingView()
                    is Load.Error -> dev.ficreader.ui.components.ErrorView(s.error, onRetry = { check.reload() })
                    is Load.Ready -> EmptyView(
                        "Войдите в аккаунт ficbook.net, чтобы видеть понравившиеся работы, подписки и сборники",
                        modifier = Modifier.padding(top = 64.dp),
                        icon = Icons.Outlined.FavoriteBorder,
                    ) {
                        Button(onClick = { nav.login() }) {
                            Icon(Icons.AutoMirrored.Filled.Login, null)
                            Text("  Войти")
                        }
                    }
                }
            }
        }
        return
    }

    val sectionsVm: LoadViewModel<List<AccountSection>> = viewModel(key = "sections-${user.id}") {
        LoadViewModel { Graph.repo.accountSections() }
    }
    val sections by sectionsVm.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }

    val current = (sections as? Load.Ready)?.value?.getOrNull(selected)
    ScreenScaffold(
        "Избранное", tab = true,
        actions = {
            current?.let { s -> IconButton(onClick = { nav.web(s.url) }) { Icon(Icons.Outlined.Public, "Открыть на сайте") } }
        },
    ) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize()) {
            LoadContent(sections, onRetry = { sectionsVm.reload() }) { list ->
                if (selected >= list.size) selected = 0
                PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 12.dp) {
                    list.forEachIndexed { i, s ->
                        Tab(selected = i == selected, onClick = { selected = i }, text = { Text(s.title) })
                    }
                }
                list.getOrNull(selected)?.let { ListingContent(it.url) }
            }
        }
    }
}

private sealed interface Entry {
    data class Fic(val fic: FicSummary) : Entry
    data class Coll(val c: CollectionRef) : Entry
}

@Composable
private fun ListingContent(url: String, modifier: Modifier = Modifier, bottom: Int = 12) {
    val nav = LocalNav.current
    val vm: PagedViewModel<Entry> = viewModel(key = "listing-$url") {
        PagedViewModel(
            key = { e -> when (e) { is Entry.Fic -> e.fic.id; is Entry.Coll -> e.c.url } },
        ) { p ->
            val l = Graph.repo.listing(url, p)
            Page(l.fics.map { Entry.Fic(it) } + l.collections.map { Entry.Coll(it) }, l.page, l.hasNext)
        }
    }
    PagedList(
        vm.pager,
        modifier = modifier,
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = bottom.dp),
        // The user's own lists and collections are shown in full: "hide promoted" does not apply here,
        // otherwise books with the "hot work" badge disappear.
        emptyText = "Здесь пока пусто.\nЕсли на сайте раздел не пуст — откройте его кнопкой «глобус» сверху",
    ) { e ->
        when (e) {
            is Entry.Fic -> FicCard(e.fic, onClick = { nav.fic(e.fic.url) })
            is Entry.Coll -> ElevatedCard(onClick = { nav.listing(e.c.name, e.c.url) }, modifier = Modifier.fillMaxWidth()) {
                ListItem(
                    supportingContent = e.c.info?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
                    leadingContent = { Icon(Icons.Outlined.Folder, null, tint = MaterialTheme.colorScheme.primary) },
                ) { Text(e.c.name) }
            }
        }
    }
}

@Composable
fun ListingScreen(title: String, url: String) {
    val nav = LocalNav.current
    ScreenScaffold(title, actions = {
        IconButton(onClick = { nav.web(url) }) { Icon(Icons.Outlined.Public, "Открыть на сайте") }
    }) { pad ->
        ListingContent(url, Modifier.padding(top = pad.calculateTopPadding()), bottom = 12 + pad.calculateBottomPadding().value.toInt())
    }
}

// --------------------------------------------------------------- History

@Composable
fun HistoryScreen() {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val history by Graph.store.history.collectAsStateWithLifecycle(null)
    ScreenScaffold("История", tab = true) { pad ->
        val list = history
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyView(
                "Здесь появятся работы, которые вы начали читать, — с местом, где остановились",
                modifier = Modifier.padding(pad).padding(top = 64.dp),
                icon = Icons.Outlined.History,
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(top = pad.calculateTopPadding() + 4.dp, bottom = 12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(list, key = { it.ficId }) { e ->
                    HistoryItem(
                        e,
                        onResume = { nav.reader("$BASE_URL/readfic/${e.ficId}", e.chapterUrl, e.paragraph, e.offset) },
                        onOpenFic = { nav.fic("$BASE_URL/readfic/${e.ficId}") },
                        onRemove = { scope.launch { Graph.store.removeHistory(e.ficId) } },
                    )
                }
            }
        }
    }
}

/** One formatter for the whole list (used only on the main thread). */
private val historyDate: DateFormat =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, java.util.Locale.forLanguageTag("ru"))

@Composable
private fun HistoryItem(e: HistoryEntry, onResume: () -> Unit, onOpenFic: () -> Unit, onRemove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val progress = if (e.chapterCount > 0) (e.chapterIndex + 1f) / e.chapterCount else 0f
    ListItem(
        modifier = Modifier.clickable(onClick = onResume),
        supportingContent = {
            Column {
                Text(e.author, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                val ch = if (e.chapterCount > 1) "Часть ${e.chapterIndex + 1} из ${e.chapterCount}: ${e.chapterTitle}" else e.chapterTitle
                Text(ch, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (e.chapterCount > 1) LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp),
                )
                Text(
                    remember(e.updatedAt) { historyDate.format(Date(e.updatedAt)) },
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline,
                )
            }
        },
        trailingContent = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Ещё") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Страница работы") }, leadingIcon = { Icon(Icons.Outlined.Info, null) },
                        onClick = { menu = false; onOpenFic() })
                    DropdownMenuItem(text = { Text("Убрать из истории") }, leadingIcon = { Icon(Icons.Outlined.Delete, null) },
                        onClick = { menu = false; onRemove() })
                }
            }
        },
    ) { Text(e.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }
}

// ------------------------------------------- Built-in browser / login

private val ficPathRe = Regex("^/readfic/[^/]+/?\$")

private const val LOGIN_CHECK_JS =
    "(function(){try{return !!(window.ficbook&&window.ficbook.userInfo&&window.ficbook.userInfo.isLoggedIn)}catch(e){return false}})()"

private const val CHALLENGE_CHECK_JS =
    "(function(){var t=(document.title||'').toLowerCase();" +
        "var busy=document.querySelector('#challenge-form,#challenge-running,#cf-challenge-running,.cf-turnstile,#turnstile-wrapper');" +
        "return !busy && t.indexOf('just a moment')<0 && t.indexOf('момент')<0 && t.indexOf('подождите')<0;})()"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebScreen(url: String, mode: WebMode) {
    val nav = LocalNav.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var pageTitle by remember { mutableStateOf("") }
    var canGoBack by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var finished by remember { mutableStateOf(false) }

    fun complete() {
        if (finished) return
        finished = true
        CookieManager.getInstance().flush()
        scope.launch {
            val _ = runCatching { Graph.repo.refreshUser() }
            Graph.session.value++
            nav.back()
        }
    }

    BackHandler(enabled = canGoBack) { webView?.goBack() }

    val title = when (mode) {
        WebMode.LOGIN -> "Вход в аккаунт"
        WebMode.CHALLENGE -> "Проверка браузера"
        WebMode.BROWSE -> pageTitle.ifBlank { "ficbook.net" }
    }
    ScreenScaffold(title, actions = {
        IconButton(onClick = { webView?.reload() }) { Icon(Icons.Outlined.Refresh, "Обновить") }
        IconButton(onClick = {
            val current = webView?.url ?: url
            ctx.startActivity(Intent(Intent.ACTION_VIEW, current.toUri()))
        }) { Icon(Icons.Outlined.Public, "Открыть в браузере") }
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (progress in 0.01f..0.99f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            if (mode == WebMode.CHALLENGE) Text(
                "Сайт проверяет, что вы не робот. Как только страница откроется, вы вернётесь обратно.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress / 100f }
                            override fun onReceivedTitle(view: WebView, t: String?) { pageTitle = t.orEmpty() }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val target = request.url
                                val host = target.host.orEmpty()
                                // Any domain is allowed for login (sign-in through social networks).
                                if (mode == WebMode.LOGIN || host.endsWith("ficbook.net") || host.contains("cloudflare")) {
                                    // In view mode a fanfic link is opened natively.
                                    if (mode == WebMode.BROWSE && ficPathRe.matches(target.path.orEmpty())) {
                                        nav.fic(target.toString()); return true
                                    }
                                    return false
                                }
                                val _ = runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, target)) }
                                return true
                            }

                            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                                if (AdBlock.isAd(request.url)) AdBlock.empty(request.url) else null

                            override fun onPageCommitVisible(view: WebView, u: String?) {
                                view.evaluateJavascript(AdBlock.CLEAN_JS, null)
                            }

                            override fun onPageStarted(view: WebView, u: String?, favicon: Bitmap?) {
                                canGoBack = view.canGoBack()
                            }

                            override fun onPageFinished(view: WebView, u: String?) {
                                canGoBack = view.canGoBack()
                                view.evaluateJavascript(AdBlock.CLEAN_JS, null)
                                when (mode) {
                                    WebMode.LOGIN -> view.evaluateJavascript(LOGIN_CHECK_JS) { r -> if (r == "true") complete() }
                                    WebMode.CHALLENGE -> scope.launch {
                                        delay(800)
                                        view.evaluateJavascript(CHALLENGE_CHECK_JS) { r -> if (r == "true") complete() }
                                    }
                                    WebMode.BROWSE -> Unit
                                }
                            }
                        }
                        loadUrl(url)
                        webView = this
                    }
                },
                onRelease = { it.destroy() },
            )
        }
    }
}
