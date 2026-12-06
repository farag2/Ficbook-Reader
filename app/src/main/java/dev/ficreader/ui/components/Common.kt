package dev.ficreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ficreader.data.ChallengeException
import dev.ficreader.data.FicSummary
import dev.ficreader.data.LoginRequiredException
import dev.ficreader.data.Settings
import dev.ficreader.ui.theme.ratingColor
import java.io.IOException
import java.net.UnknownHostException

/** Navigation available to any screen. */
interface Nav {
    fun back()
    fun fic(url: String)
    fun reader(ficUrl: String, chapterUrl: String, paragraph: Int = 0, offset: Int = 0)
    fun ficList(title: String, url: String)
    fun listing(title: String, url: String)
    fun fandoms(categorySlug: String)
    fun web(url: String, mode: WebMode = WebMode.BROWSE)
    fun login() = web("https://ficbook.net/login", WebMode.LOGIN)
}

enum class WebMode { LOGIN, CHALLENGE, BROWSE }

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }
// Not static: when a setting changes only its readers are recomposed, not the whole tree.
val LocalSettings = compositionLocalOf { Settings() }

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyView(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action?.invoke()
    }
}

/** A clear error message plus the right button (retry / login / Cloudflare check). */
@Composable
fun ErrorView(error: Throwable, onRetry: () -> Unit, compact: Boolean = false) {
    val nav = LocalNav.current
    val (icon, message) = when (error) {
        is ChallengeException -> Icons.Outlined.Shield to "Сайт просит пройти проверку «я не робот»"
        is LoginRequiredException -> Icons.Outlined.Lock to "Этот раздел доступен только после входа"
        is UnknownHostException -> Icons.Outlined.CloudOff to "Нет подключения к интернету"
        is IOException -> Icons.Outlined.CloudOff to (error.message ?: "Ошибка сети")
        else -> Icons.Outlined.CloudOff to "Не удалось разобрать страницу: ${error.message ?: error::class.simpleName}"
    }
    val content: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (error) {
                is ChallengeException -> Button(onClick = { nav.web(error.url, WebMode.CHALLENGE) }) { Text("Пройти проверку") }
                is LoginRequiredException -> Button(onClick = { nav.login() }) {
                    Icon(Icons.AutoMirrored.Filled.Login, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Войти")
                }
                else -> Unit
            }
            OutlinedButton(onClick = onRetry) { Text("Повторить") }
        }
    }
    if (compact) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            content()
        }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyView(message, icon = icon, action = content)
        }
    }
}

/** A small colored badge (rating, direction, status). */
@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, filled: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = if (filled) Color.White else color,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (filled) color else color.copy(alpha = 0.14f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

fun directionColor(d: String?): Color = when (d?.lowercase()) {
    "джен" -> Color(0xFF5C6BC0)
    "гет" -> Color(0xFFD81B60)
    "слэш" -> Color(0xFF1E88E5)
    "фемслэш" -> Color(0xFF8E24AA)
    "смешанная" -> Color(0xFF6D4C41)
    else -> Color(0xFF78909C)
}

fun statusColor(s: String?): Color = when {
    s == null -> Color.Gray
    s.startsWith("Заверш") -> Color(0xFF2E7D32)
    s.startsWith("Замор") -> Color(0xFF0277BD)
    else -> Color(0xFFEF6C00)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FicBadges(direction: String?, rating: String?, status: String?, hot: Boolean) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rating?.let { Pill(it, ratingColor(it), filled = true) }
        direction?.let { Pill(it, directionColor(it)) }
        status?.let { Pill(it, statusColor(it)) }
        if (hot) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.LocalFireDepartment, "Горячая работа", Modifier.size(16.dp), tint = Color(0xFFE65100))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FicCard(fic: FicSummary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val settings = LocalSettings.current
    ElevatedCard(onClick = onClick, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(fic.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            // The card strings are built once, not on every recomposition of the list.
            val byline = remember(fic) {
                buildList {
                    if (fic.authors.isNotEmpty()) add(fic.authors.joinToString { it.name })
                    if (fic.fandoms.isNotEmpty()) add(fic.fandoms.joinToString { it.name })
                }.joinToString(" · ")
            }
            if (byline.isNotBlank()) Text(
                byline, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            FicBadges(fic.direction, fic.rating, fic.status, fic.hot)
            if (fic.pairings.isNotEmpty()) Text(
                remember(fic) { fic.pairings.joinToString(", ") }, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (fic.description.isNotBlank()) Text(
                fic.description, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis,
            )
            val tags = remember(fic, settings.hideSpoilerTags) {
                fic.tags.filter { !(settings.hideSpoilerTags && it.spoiler) }.joinToString(" • ") { it.name }
            }
            if (tags.isNotEmpty()) Text(
                tags, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                fic.likes?.let {
                    Icon(Icons.Outlined.ThumbUp, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                    Text("$it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
                val meta = remember(fic) { listOfNotNull(fic.size, fic.updated).joinToString(" · ") }
                Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
