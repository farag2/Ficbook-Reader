package dev.ficreader.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.ficreader.Graph
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Error(val error: Throwable) : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

/** ViewModel for a screen that loads a single entity. */
open class LoadViewModel<T>(private val loader: suspend () -> T) : ViewModel() {
    private val _state = MutableStateFlow<Load<T>>(Load.Loading)
    val state: StateFlow<Load<T>> = _state.asStateFlow()
    private var job: Job? = null

    init {
        reload()
        viewModelScope.launch { Graph.session.drop(1).collect { reload(silent = _state.value is Load.Ready) } }
    }

    fun reload(silent: Boolean = false) {
        job?.cancel()
        if (!silent) _state.value = Load.Loading
        job = viewModelScope.launch {
            _state.value = try {
                Load.Ready(loader())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (silent && _state.value is Load.Ready) return@launch else Load.Error(e)
            }
        }
    }

    protected fun set(value: T) { _state.value = Load.Ready(value) }
}

@Composable
fun <T> LoadContent(state: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> LoadingView()
        is Load.Error -> ErrorView(state.error, onRetry)
        is Load.Ready -> content(state.value)
    }
}

/**
 * Screen scaffold. For bottom bar tabs [tab] = true: the bottom inset
 * is provided by the navigation bar itself.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(
    title: String,
    tab: Boolean = false,
    showBack: Boolean = !tab,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val nav = LocalNav.current
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        contentWindowInsets = if (tab) WindowInsets(0, 0, 0, 0) else androidx.compose.material3.ScaffoldDefaults.contentWindowInsets,
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (showBack) IconButton(onClick = { nav.back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Назад")
                    }
                },
                actions = actions,
                scrollBehavior = scroll,
            )
        },
        content = content,
    )
}
