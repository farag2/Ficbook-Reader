package dev.ficreader.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.ficreader.Graph
import dev.ficreader.data.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow

data class PagedState<T>(
    val items: List<T> = emptyList(),
    val page: Int = 0,
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val error: Throwable? = null,
    val end: Boolean = false,
)

/** Page-by-page loading: pages ?p=1,2,3… */
class Paged<T>(
    private val scope: CoroutineScope,
    private val key: (T) -> Any,
    private val load: suspend (page: Int) -> Page<T>,
) {
    private val _state = MutableStateFlow(PagedState<T>())
    val state: StateFlow<PagedState<T>> = _state.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (_state.value.page == 0 && !_state.value.loading) fetch(1, append = false)
    }

    fun loadMore() {
        val s = _state.value
        if (s.loading || s.end || s.error != null || s.page == 0) return
        fetch(s.page + 1, append = true)
    }

    fun refresh() {
        job?.cancel()
        _state.update { it.copy(error = null, end = false, loading = false, refreshing = it.items.isNotEmpty()) }
        fetch(1, append = false)
    }

    fun retry() {
        val s = _state.value
        _state.update { it.copy(error = null) }
        if (s.items.isEmpty()) fetch(1, append = false) else fetch(s.page + 1, append = true)
    }

    private fun fetch(page: Int, append: Boolean) {
        _state.update { it.copy(loading = true) }
        job = scope.launch {
            try {
                val p = load(page)
                _state.update { s ->
                    val merged = if (append) (s.items + p.items).distinctBy(key) else p.items
                    s.copy(
                        items = merged, page = page, loading = false, refreshing = false,
                        end = !p.hasNext || p.items.isEmpty(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(loading = false, refreshing = false, error = e) }
            }
        }
    }
}

class PagedViewModel<T>(key: (T) -> Any, load: suspend (Int) -> Page<T>) : ViewModel() {
    val pager = Paged(viewModelScope, key, load).also { it.start() }

    init {
        // After a login or a passed check: retry if there was an error.
        viewModelScope.launch {
            Graph.session.drop(1).collect { if (pager.state.value.error != null) pager.retry() }
        }
    }
}

/** A lazy list with paging, pull-to-refresh and loading/error states. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> PagedList(
    pager: Paged<T>,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(12.dp),
    filter: (T) -> Boolean = { true },
    emptyText: String = "Ничего не найдено",
    header: (LazyListScope.() -> Unit)? = null,
    itemKey: ((T) -> Any)? = null,
    itemContent: @Composable (T) -> Unit,
) {
    val state by pager.state.collectAsStateWithLifecycle()
    // Filter when the data changes, not on every recomposition (which also happens while scrolling).
    val visible = remember(state.items, filter) { state.items.filter(filter) }

    LaunchedEffect(listState, pager) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 4
        }.distinctUntilChanged().filter { it }.collect { pager.loadMore() }
    }
    // If the screen is empty after filtering (hidden promo) but there are more pages, load them.
    LaunchedEffect(visible.size, state.page, state.loading) {
        if (!state.loading && !state.end && state.error == null && state.page > 0 && visible.size < 5) pager.loadMore()
    }

    PullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { pager.refresh() },
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            state.items.isEmpty() && state.error != null ->
                ErrorView(state.error!!, onRetry = { pager.retry() })
            state.items.isEmpty() && (state.loading || state.page == 0) -> LoadingView()
            else -> LazyColumn(
                state = listState,
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                header?.invoke(this)
                if (visible.isEmpty() && state.end) {
                    item { EmptyView(emptyText, Modifier.padding(top = 48.dp)) }
                }
                items(visible, key = itemKey) { itemContent(it) }
                item {
                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        when {
                            state.error != null -> ErrorView(state.error!!, compact = true, onRetry = { pager.retry() })
                            state.loading -> CircularProgressIndicator()
                            state.end && visible.isNotEmpty() -> Text(
                                "Это всё",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }
        }
    }
}
