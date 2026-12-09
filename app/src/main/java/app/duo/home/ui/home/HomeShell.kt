package app.duo.home.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import app.duo.home.core.designsystem.BackgroundKind
import app.duo.home.core.designsystem.DuoCard
import app.duo.home.core.designsystem.DuoHeadline
import app.duo.home.core.designsystem.DuoScreenContainer
import app.duo.home.core.designsystem.EmptyState
import app.duo.home.core.designsystem.SectionTitle
import app.duo.home.core.designsystem.SettingRow
import app.duo.home.core.theme.DuoStyle
import app.duo.home.core.theme.DuoTheme

/** Вкладки нижней навигации. Разделы будущих фаз пока показывают заглушку «скоро». */
enum class HomeTab(val title: String, val filled: ImageVector, val outlined: ImageVector, val background: BackgroundKind, val readyPhase: Int) {
    TODAY("Сегодня", Icons.Filled.Home, Icons.Outlined.Home, BackgroundKind.HOME, 1),
    TASKS("Задачи", Icons.Filled.CheckCircle, Icons.Outlined.CheckCircle, BackgroundKind.TASKS, 2),
    KITCHEN("Дом", Icons.Filled.Kitchen, Icons.Outlined.Kitchen, BackgroundKind.KITCHEN, 3),
    FINANCE("Финансы", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, BackgroundKind.FINANCE, 5),
    MORE("Ещё", Icons.Filled.Menu, Icons.Outlined.Menu, BackgroundKind.PLAIN, 1),
}

/** Главный экран после входа: нижняя навигация + содержимое вкладки. */
@Composable
fun HomeShell(
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDev: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.TODAY) }
    val style = DuoTheme.style

    Scaffold(
        containerColor = Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onBackground,
        bottomBar = {
            NavigationBar(
                containerColor = if (style.nothingMode) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceContainer,
                tonalElevation = 0.dp,
            ) {
                HomeTab.entries.forEach { t ->
                    val selected = t == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { tab = t },
                        icon = { Icon(if (selected) t.filled else t.outlined, contentDescription = t.title) },
                        label = { Text(t.title, maxLines = 1) },
                        alwaysShowLabel = true,
                        colors = if (style.nothingMode) {
                            NavigationBarItemDefaults.colors(
                                selectedIconColor = DuoStyle.NothingRed,
                                selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                indicatorColor = Color.Transparent,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            NavigationBarItemDefaults.colors()
                        },
                    )
                }
            }
        },
    ) { padding ->
        AnimatedContent(
            targetState = tab,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val forward = targetState.ordinal >= initialState.ordinal
                (slideInHorizontally(tween(260)) { if (forward) it / 6 else -it / 6 } + fadeIn(tween(260)))
                    .togetherWith(fadeOut(tween(160)))
            },
            label = "tab",
        ) { current ->
            Box(Modifier.fillMaxSize()) {
                when (current) {
                    HomeTab.TODAY -> DashboardScreen(contentPadding = padding, onOpenSettings = onOpenSettings, onOpenTab = { tab = it })
                    HomeTab.MORE -> MoreScreen(
                        contentPadding = padding,
                        onOpenSettings = onOpenSettings,
                        onOpenProfile = onOpenProfile,
                        onOpenAppearance = onOpenAppearance,
                        onOpenPermissions = onOpenPermissions,
                        onOpenDev = onOpenDev,
                    )
                    else -> ComingSoonScreen(tab = current, contentPadding = padding)
                }
            }
        }
    }
}

/** Заглушка раздела, который появится в следующей фазе. */
@Composable
fun ComingSoonScreen(tab: HomeTab, contentPadding: PaddingValues) {
    val animal = DuoTheme.style.animalTheme
    val emoji = animal?.emoji ?: when (tab) {
        HomeTab.TASKS -> "✅"
        HomeTab.KITCHEN -> "🍳"
        HomeTab.FINANCE -> "💸"
        else -> "✨"
    }
    val (title, hint) = when (tab) {
        HomeTab.TASKS -> "Задачи" to "Приоритеты, теги, подзадачи, повторы и ротация «чья очередь» — Фаза 2. Быстрые задачи уже можно заводить с главного экрана."
        HomeTab.KITCHEN -> "Покупки, холодильник, рецепты" to "Realtime-список покупок, режим «в магазине», холодильник и меню на неделю — Фазы 3–4."
        HomeTab.FINANCE -> "Финансы" to "Общие расходы, чеки по QR, ЖКХ и баланс «кто кому должен» — Фаза 5."
        else -> tab.title to "Скоро."
    }
    DuoScreenContainer(kind = tab.background) {
        Column(Modifier.fillMaxSize().padding(contentPadding).statusBarsPadding()) {
            Spacer(Modifier.height(64.dp))
            EmptyState(emoji = emoji, title = title, hint = hint)
        }
    }
}

/** Вкладка «Ещё»: настройки и будущие разделы. */
@Composable
fun MoreScreen(
    contentPadding: PaddingValues,
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDev: () -> Unit,
) {
    val accent = DuoTheme.style.accent
    DuoScreenContainer(kind = BackgroundKind.PLAIN) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState()),
        ) {
            Spacer(Modifier.height(12.dp))
            DuoHeadline("Ещё", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(horizontal = 16.dp))

            SectionTitle("Настройки")
            DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                SettingRow(
                    title = "Профиль и пара",
                    subtitle = "Аватарка, имя, прозвище партнёра, наш дом, смартфоны",
                    leading = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenProfile,
                )
                SettingRow(
                    title = "Внешний вид",
                    subtitle = "Тема, палитры, зверо-темы, стиль Nothing OS, иконка",
                    leading = { Icon(Icons.Filled.Palette, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenAppearance,
                )
                SettingRow(
                    title = "Разрешения и фон",
                    subtitle = "Уведомления, батарея, настройки с ограниченным доступом",
                    leading = { Icon(Icons.Filled.Security, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenPermissions,
                )
                SettingRow(
                    title = "Все настройки",
                    leading = { Icon(Icons.Filled.Settings, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenSettings,
                )
                SettingRow(
                    title = "Разработчику",
                    subtitle = "Тестовая половинка, сброс состояния, сборка, последний сбой",
                    leading = { Icon(Icons.Filled.Build, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenDev,
                )
            }

            SectionTitle("Скоро в Duo")
            DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                listOf(
                    "🎟️  Промокоды — авто-парсер из уведомлений" to "Фаза 7",
                    "📦  Посылки и ПВЗ" to "Фаза 8",
                    "📚  Домашняя вики, аптечка, ТО дома, радар дат" to "Фаза 9",
                    "🔗  Сортировщик ссылок и голосовой ввод" to "Фаза 10",
                    "💡  Статусы заботы и Glyph на Nothing Phone" to "Фаза 6",
                ).forEach { (title, phase) ->
                    SettingRow(title = title, subtitle = phase)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
