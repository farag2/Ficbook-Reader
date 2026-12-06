package dev.ficreader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ficreader.BuildConfig
import dev.ficreader.Graph
import dev.ficreader.data.AppTheme
import dev.ficreader.data.BASE_URL
import dev.ficreader.data.Settings
import dev.ficreader.ui.components.LocalNav
import dev.ficreader.ui.components.LocalSettings
import dev.ficreader.ui.components.ScreenScaffold
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val user by Graph.repo.user.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val update: ((Settings) -> Settings) -> Unit = { f -> scope.launch { Graph.store.update(f) } }

    ScreenScaffold("Настройки", tab = true) { pad ->
        Column(
            Modifier.padding(top = pad.calculateTopPadding()).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Group("Аккаунт ficbook.net") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.AccountCircle, null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        if (user.loggedIn) "Вы вошли" + (user.name?.let { " как $it" } ?: user.id?.let { " (id $it)" } ?: "")
                        else "Вы не вошли",
                        modifier = Modifier.padding(start = 12.dp).weight(1f),
                    )
                }
                if (user.loggedIn) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            nav.web(user.id?.let { "$BASE_URL/authors/$it" } ?: "$BASE_URL/home")
                        }) { Text("Профиль на сайте") }
                        OutlinedButton(onClick = {
                            Graph.repo.logout()
                            Graph.session.value++
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Logout, null); Text("  Выйти")
                        }
                    }
                } else {
                    Button(onClick = { nav.login() }) { Icon(Icons.AutoMirrored.Filled.Login, null); Text("  Войти") }
                    Text(
                        "Вход открывается в окне сайта: логин и пароль вводятся прямо на ficbook.net, приложение их не видит и не хранит.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Group("Оформление приложения") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTheme.entries.forEach { t ->
                        FilterChip(
                            selected = settings.appTheme == t,
                            onClick = { update { it.copy(appTheme = t) } },
                            label = { Text(t.title) },
                        )
                    }
                }
                SwitchRow("Цвета из обоев (Material You)", settings.dynamicColor) { v -> update { it.copy(dynamicColor = v) } }
            }

            Group("Читалка") { ReaderSettingsPanel(settings, update) }

            Group("Списки") {
                SwitchRow(
                    "Скрывать продвигаемые работы", settings.hidePromoted,
                    subtitle = "«Горячие работы» и промо-вставки в списках",
                ) { v -> update { it.copy(hidePromoted = v) } }
                SwitchRow("Скрывать метки-спойлеры", settings.hideSpoilerTags) { v -> update { it.copy(hideSpoilerTags = v) } }
            }

            Group("О приложении") {
                Text("Фикридер ${BuildConfig.VERSION_NAME}", fontWeight = FontWeight.SemiBold)
                Text(
                    "Неофициальный клиент для чтения ficbook.net без рекламы. Личная сборка. " +
                        "Все тексты загружаются с сайта и принадлежат их авторам.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}
