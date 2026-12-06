package dev.ficreader.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Face
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.ficreader.Graph
import dev.ficreader.data.CATEGORIES
import dev.ficreader.data.Fandom
import dev.ficreader.data.FandomGroup
import dev.ficreader.data.FicSummary
import dev.ficreader.data.Page
import dev.ficreader.data.Parser
import dev.ficreader.ui.components.FicCard
import dev.ficreader.ui.components.LoadContent
import dev.ficreader.ui.components.LoadViewModel
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.LocalSettings
import dev.ficreader.ui.components.PagedList
import dev.ficreader.ui.components.PagedViewModel
import dev.ficreader.ui.components.ScreenScaffold
import kotlinx.coroutines.launch

private fun categoryIcon(slug: String): ImageVector = when (slug) {
    "anime_and_manga" -> Icons.Outlined.Face
    "books" -> Icons.Outlined.AutoStories
    "cartoons" -> Icons.Outlined.Brush
    "comics" -> Icons.Outlined.TheaterComedy
    "games" -> Icons.Outlined.SportsEsports
    "movies_and_tv_series" -> Icons.Outlined.Movie
    "musicals" -> Icons.Outlined.LibraryMusic
    "rpf" -> Icons.Outlined.Person
    "no_fandom" -> Icons.Outlined.Star
    else -> Icons.Outlined.MoreHoriz
}

// --------------------------------------------------------------- Catalog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatalogScreen() {
    val nav = LocalNav.current
    val vm: LoadViewModel<List<FandomGroup>> = viewModel(key = "popular-fandoms") {
        LoadViewModel { Graph.repo.popularFandoms() }
    }
    val state by vm.state.collectAsStateWithLifecycle()

    ScreenScaffold("Фикридер", tab = true) { pad ->
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = pad.calculateTopPadding() + 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                ElevatedCard(
                    onClick = { nav.ficList("Ориджиналы", "https://ficbook.net/fanfiction/no_fandom/originals") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    ListItem(
                        supportingContent = { Text("Оригинальные истории без фэндома — свежие работы") },
                        leadingContent = { Icon(Icons.Outlined.Star, null, tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) },
                    ) { Text("Ориджиналы", fontWeight = FontWeight.SemiBold) }
                }
            }
            item { SectionTitle("Категории фэндомов") }
            item {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = 2,
                ) {
                    CATEGORIES.filter { it.slug != "no_fandom" }.forEach { c ->
                        ElevatedCard(onClick = { nav.fandoms(c.slug) }, modifier = Modifier.weight(1f)) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(categoryIcon(c.slug), null, tint = MaterialTheme.colorScheme.primary)
                                Text(c.name, style = MaterialTheme.typography.labelLarge, maxLines = 2)
                            }
                        }
                    }
                }
            }
            item { SectionTitle("Популярные фэндомы") }
            when (val s = state) {
                is dev.ficreader.ui.components.Load.Ready -> items(s.value, key = { it.category }) { group ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(group.category, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            group.fandoms.take(14).forEach { f ->
                                SuggestionChip(onClick = { nav.ficList(f.name, f.url) }, label = { Text(f.name, maxLines = 1) })
                            }
                        }
                    }
                }
                else -> item {
                    Column(Modifier.fillMaxWidth().height(220.dp)) {
                        LoadContent(s, onRetry = { vm.reload() }) {}
                    }
                }
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(top = 8.dp),
    )
}

// ------------------------------------------------- Category fandoms

@Composable
fun FandomsScreen(slug: String) {
    val category = CATEGORIES.firstOrNull { it.slug == slug } ?: CATEGORIES.first()
    FandomList(category.name, key = "fandoms-$slug") { p -> Graph.repo.fandoms(category, p) }
}

/** Fandoms of one universe, for example Naruto. */
@Composable
fun UniverseScreen(title: String, url: String) {
    FandomList(title, key = "universe-$url") { Graph.repo.universe(url) }
}

@Composable
private fun FandomList(title: String, key: String, load: suspend (Int) -> Page<Fandom>) {
    val nav = LocalNav.current
    val vm: PagedViewModel<Fandom> = viewModel(key = key) { PagedViewModel({ it.url }, load) }
    ScreenScaffold(title) { pad ->
        PagedList(
            vm.pager,
            modifier = Modifier.padding(top = pad.calculateTopPadding()),
            contentPadding = PaddingValues(bottom = pad.calculateBottomPadding() + 12.dp),
            itemKey = { it.url },
        ) { f ->
            ListItem(
                supportingContent = f.subtitle?.let { { Text(it, maxLines = 2) } },
                trailingContent = f.count?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } },
                modifier = Modifier.fillMaxWidth().clickable { nav.ficList(f.name, f.url) },
            ) { Text(f.name) }
        }
    }
}

// ------------------------------------------------- Fanfic list

private val fandomUrlRe = Regex("^https://ficbook\\.net/fanfiction/[^/]+/[^/?#]+$")

@Composable
fun FicListScreen(title: String, url: String) {
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val base = url.removeSuffix("/popular")
    val sortable = fandomUrlRe.matches(base)
    var popular by rememberSaveable { mutableStateOf(url.endsWith("/popular")) }
    val effective = if (sortable && popular) "$base/popular" else base
    val vm: PagedViewModel<FicSummary> = viewModel(key = "fics-$effective") {
        PagedViewModel({ it.id }) { p -> Graph.repo.ficList(effective, p) }
    }
    ScreenScaffold(title) { pad ->
        PagedList(
            vm.pager,
            modifier = Modifier.padding(top = pad.calculateTopPadding()),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = pad.calculateBottomPadding() + 12.dp),
            filter = { !(settings.hidePromoted && it.promoted) },
            itemKey = { it.id },
            header = if (!sortable) null else ({
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !popular, onClick = { popular = false }, label = { Text("Новые") })
                        FilterChip(selected = popular, onClick = { popular = true }, label = { Text("Популярные") })
                    }
                }
            }),
        ) { fic -> FicCard(fic, onClick = { nav.fic(fic.url) }) }
    }
}

// ------------------------------------------------------------- Search

@Composable
fun SearchScreen() {
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val recent by Graph.store.recentSearches.collectAsStateWithLifecycle(emptyList())

    fun submit(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        focus.clearFocus()
        keyboard?.hide()
        // A work link was pasted: open it right away.
        if (Parser.ficIdFrom(t) != null && t.contains("ficbook.net")) { nav.fic(t); return }
        input = t
        query = t
        scope.launch { Graph.store.addSearch(t) }
    }

    ScreenScaffold("Поиск", tab = true) { pad ->
        Column(Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize()) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = { Text("Название работы или ссылка") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = {
                    if (input.isNotEmpty()) IconButton(onClick = { input = ""; query = "" }) { Icon(Icons.Outlined.Close, "Очистить") }
                },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(input) }),
            )
            if (query.isEmpty()) {
                if (recent.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Недавние запросы", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                        TextButton(onClick = { scope.launch { Graph.store.clearSearches() } }) { Text("Очистить") }
                    }
                    LazyColumn {
                        items(recent) { q ->
                            ListItem(
                                leadingContent = { Icon(Icons.Outlined.History, null) },
                                modifier = Modifier.fillMaxWidth().clickable { submit(q) },
                            ) { Text(q) }
                        }
                    }
                } else {
                    Spacer(Modifier.height(48.dp))
                    dev.ficreader.ui.components.EmptyView(
                        "Ищите работы по названию.\nМожно вставить ссылку на фанфик с ficbook.net",
                        icon = Icons.Outlined.Search,
                    )
                }
            } else {
                val vm: PagedViewModel<FicSummary> = viewModel(key = "search-$query") {
                    PagedViewModel({ it.id }) { p -> Graph.repo.search(query, p) }
                }
                PagedList(
                    vm.pager,
                    contentPadding = PaddingValues(12.dp),
                    filter = { !(settings.hidePromoted && it.promoted) },
                    itemKey = { it.id },
                ) { fic -> FicCard(fic, onClick = { nav.fic(fic.url) }) }
            }
        }
    }
}

