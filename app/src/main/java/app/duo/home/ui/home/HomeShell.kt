package app.duo.home.ui.home

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.duo.home.ui.settings.SecuritySection
import app.duo.home.core.theme.DuoTheme
import app.duo.home.core.util.BuildInfo
import app.duo.home.ui.finance.FinanceScreen
import app.duo.home.ui.tasks.TasksScreen

/**
 * Вкладки нижней навигации (0.8.1): Главная · Задачи · Дом · Финансы · Ещё.
 * Кухни как отдельной вкладки больше нет — закупки, продукты, рецепты и меню живут внутри «Дома».
 */
enum class HomeTab(val title: String, val filled: ImageVector, val outlined: ImageVector, val background: BackgroundKind, val readyPhase: Int) {
    TODAY("Главная", Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, BackgroundKind.HOME, 1),
    TASKS("Задачи", Icons.Rounded.TaskAlt, Icons.Outlined.TaskAlt, BackgroundKind.TASKS, 2),
    HOUSE("Дом", Icons.Rounded.Home, Icons.Outlined.Home, BackgroundKind.HOME, 9),
    FINANCE("Финансы", Icons.Rounded.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet, BackgroundKind.FINANCE, 5),
    MORE("Ещё", Icons.Rounded.MoreHoriz, Icons.Outlined.MoreHoriz, BackgroundKind.PLAIN, 1),
}

/** Главный экран после входа: нижняя навигация + содержимое вкладки. */
@Composable
fun HomeShell(
    onOpenProfile: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenCare: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenGlyph: () -> Unit = {},
    pendingTab: String? = null,
    onPendingTabConsumed: () -> Unit = {},
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.TODAY) }
    // Раздел «Дома», который нужно открыть по диплинку (виджет «Покупки» → Закупки).
    var houseSection by rememberSaveable { mutableStateOf<String?>(null) }
    // Тап по уведомлению («тык» → Главная, «подпихнуть» → Задачи, платёж → Финансы) или
    // по кнопке виджета 2.0 (duo://widget_nav/{route} — уникальные URI, см. WidgetNav).
    LaunchedEffect(pendingTab) {
        val target = when (pendingTab) {
            "today" -> HomeTab.TODAY
            "tasks" -> HomeTab.TASKS
            "kitchen", "house/shopping" -> { houseSection = "shopping"; HomeTab.HOUSE }
            "house/recipes" -> { houseSection = "recipes"; HomeTab.HOUSE }
            "house/parcels" -> { houseSection = "parcels"; HomeTab.HOUSE }
            "house" -> HomeTab.HOUSE
            "finance" -> HomeTab.FINANCE
            "more" -> HomeTab.MORE
            else -> null
        }
        if (target != null) {
            tab = target
            onPendingTabConsumed()
        }
    }
    val style = DuoTheme.style
    // Системный «Назад» (0.8.2.1): с любой вкладки — на «Главную», и только с «Главной» — выход из приложения.
    // Вложенные экраны (разделы «Дома», режим готовки, режим магазина, удаление) ставят свои BackHandler позже
    // по дереву и потому перехватывают жест раньше — иерархия разматывается шаг за шагом.
    BackHandler(enabled = tab != HomeTab.TODAY) { tab = HomeTab.TODAY }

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
                                selectedIconColor = MaterialTheme.colorScheme.onBackground,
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
                    HomeTab.TODAY -> DashboardScreen(
                        contentPadding = padding,
                        onOpenSettings = { tab = HomeTab.MORE },
                        onOpenTab = { tab = it },
                        onOpenHouse = { section -> houseSection = section; tab = HomeTab.HOUSE },
                    )
                    HomeTab.TASKS -> TasksScreen(contentPadding = padding)
                    HomeTab.HOUSE -> app.duo.home.ui.house.HouseScreen(
                        contentPadding = padding,
                        pendingSection = houseSection,
                        onPendingSectionConsumed = { houseSection = null },
                    )
                    HomeTab.FINANCE -> FinanceScreen(contentPadding = padding)
                    HomeTab.MORE -> MoreScreen(
                        contentPadding = padding,
                        onOpenProfile = onOpenProfile,
                        onOpenAppearance = onOpenAppearance,
                        onOpenPermissions = onOpenPermissions,
                        onOpenCare = onOpenCare,
                        onOpenDev = onOpenDev,
                        onOpenBackup = onOpenBackup,
                        onOpenGlyph = onOpenGlyph,
                    )
                }
            }
        }
    }
}

/** Заглушка раздела, который появится в следующей фазе (с Фазы 5 все вкладки готовы; оставлено для будущих разделов). */
@Composable
fun ComingSoonScreen(tab: HomeTab, contentPadding: PaddingValues) {
    val animal = DuoTheme.style.animalTheme
    val emoji = animal?.emoji ?: when (tab) {
        HomeTab.TASKS -> "✅"
        HomeTab.FINANCE -> "💸"
        else -> "✨"
    }
    val (title, hint) = when (tab) {
        HomeTab.FINANCE -> "Финансы" to "Общие расходы, чеки по QR, регулярные платежи и счётчики — Фаза 5."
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
    onOpenProfile: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenCare: () -> Unit,
    onOpenDev: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenGlyph: () -> Unit = {},
) {
    val accent = DuoTheme.style.accent
    val localContext = androidx.compose.ui.platform.LocalContext.current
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
                    title = "Уведомления и забота",
                    subtitle = "Тихие часы, заряд партнёру, «еду домой», плитки, виджет, кнопка",
                    leading = { Icon(Icons.Filled.Notifications, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenCare,
                )
                SettingRow(
                    title = "Глифы",
                    subtitle = "Световые паттерны на уведомления и прогресс (Nothing Phone)",
                    leading = { Icon(Icons.Filled.FlashOn, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenGlyph,
                )
                SettingRow(
                    title = "Разрешения и фон",
                    subtitle = "Уведомления, батарея, настройки с ограниченным доступом",
                    leading = { Icon(Icons.Filled.Security, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenPermissions,
                )
                SettingRow(
                    title = "Настройка виджета",
                    subtitle = "4 скина: Cozy, Magic Glass, Warm Paper, Nothing Dot-Matrix + прозрачность",
                    leading = { Icon(Icons.Filled.Build, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = {
                        localContext.startActivity(android.content.Intent(localContext, app.duo.home.widget.DuoWidgetConfigActivity::class.java))
                    },
                )
                SettingRow(
                    title = "Бэкап и обновления",
                    subtitle = "Экспорт/импорт JSON-бэкапа семьи, проверка новых версий",
                    leading = { Icon(Icons.Filled.Backup, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenBackup,
                )
                SettingRow(
                    title = "Разработчику",
                    subtitle = "Тестовая половинка, сброс состояния, сборка, последний сбой",
                    leading = { Icon(Icons.Filled.Build, contentDescription = null, tint = accent) },
                    trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
                    onClick = onOpenDev,
                )
            }

            SecuritySection()

            SectionTitle("Скоро в Duo")
            DuoCard(modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp)) {
                listOf(
                    "🎟️  Промокоды — авто-парсер из уведомлений" to "Фаза 7",
                    "📦  Посылки и ПВЗ" to "Фаза 8",
                    "🔗  Сортировщик ссылок и голосовой ввод" to "Фаза 10",
                ).forEach { (title, phase) ->
                    SettingRow(title = title, subtitle = phase)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Duo · приватное приложение для двоих\n${BuildInfo.summary}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
