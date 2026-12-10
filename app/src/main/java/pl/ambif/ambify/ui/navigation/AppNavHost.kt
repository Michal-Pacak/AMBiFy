package pl.ambif.ambify.ui.navigation

import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.dp
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import pl.ambif.ambify.ui.components.BubbleHost
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import pl.ambif.ambify.BuildConfig
import pl.ambif.ambify.core.navigation.AppDestination
import pl.ambif.ambify.core.navigation.NoBarRoutes
import pl.ambif.ambify.core.navigation.SignedOutRoutes
import pl.ambif.ambify.core.session.LocalAppSession
import pl.ambif.ambify.core.session.SessionState
import pl.ambif.ambify.features.update.UpdateActions
import pl.ambif.ambify.features.update.UpdateBadge
import pl.ambif.ambify.features.update.UpdatePopup
import pl.ambif.ambify.features.update.hasNews
import pl.ambif.ambify.modules.update.AppUpdater
import pl.ambif.ambify.features.auth.LoginScreen
import pl.ambif.ambify.features.auth.RegisterScreen
import pl.ambif.ambify.features.auth.ResetPasswordScreen
import pl.ambif.ambify.features.auth.StartScreen
import pl.ambif.ambify.features.account.CommunityModulesScreen
import pl.ambif.ambify.features.settings.AccountSettingsScreen
import pl.ambif.ambify.features.settings.AppSettingsScreen
import pl.ambif.ambify.features.settings.CommunitiesScreen
import pl.ambif.ambify.features.settings.CommunityPeopleScreen
import pl.ambif.ambify.features.settings.CommunitySection
import pl.ambif.ambify.features.settings.PermissionsScreen
import pl.ambif.ambify.features.settings.RequestsScreen
import pl.ambif.ambify.features.timetable.TimetableScreen
import pl.ambif.ambify.features.settings.SettingsScreen
import pl.ambif.ambify.features.platform.PlatformScreen
import pl.ambif.ambify.features.calendar.CalendarScreen
import pl.ambif.ambify.features.common.ModulePlaceholderScreen
import pl.ambif.ambify.features.home.HomeScreen
import pl.ambif.ambify.modules.splash.SplashScreen
import pl.ambif.ambify.shared.ModuleId
import pl.ambif.ambify.ui.theme.WaterLayer

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val session = LocalAppSession.current
    val sessionState by session.state.collectAsState()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // "Czeka na Ciebie": fresh on every screen change, so the "!" on the bar follows decisions made anywhere.
    val signedInCircle = (sessionState as? SessionState.SignedIn)?.me?.communityId
    LaunchedEffect(currentDestination?.route, signedInCircle) {
        if (signedInCircle != null) pl.ambif.ambify.features.attention.AttentionStore.refresh(session.api)
    }
    val showNavigationBar =
        currentDestination != null && currentDestination.route !in NoBarRoutes &&
            !((sessionState as? SessionState.SignedIn)?.me?.communityId == null && currentDestination.route in pl.ambif.ambify.core.navigation.NoCircleRoutes)
    var loginNotice by rememberSaveable { mutableStateOf<String?>(null) }
    // Bumped when the current module is tapped again on the bar: screens with inner steps go back to their start.
    var moduleReselections by remember { mutableIntStateOf(0) }

    /** Dashboard, or the start screen for someone who has no community yet. */
    fun openAfterSignIn() {
        val me = (session.state.value as? SessionState.SignedIn)?.me
        val hasCommunity = me?.communityId != null
        val next = when {
            // 0.8.2 (B-023, board 13): a new account picks its word first, before "Załóż / Mam kod".
            me?.groupWordAsk == pl.ambif.ambify.shared.GroupWordAsk.NEW -> AppDestination.GroupWordFirst.route
            hasCommunity -> AppDestination.Home.route
            else -> AppDestination.Start.route
        }
        navController.navigate(next) {
            popUpTo(navController.graph.id) { inclusive = true }
        }
    }

    // Signed out anywhere in the app (logout, revoked device, expired session): back to login.
    // Left without a community (removed from the last one): to the start screen. On the start screen while
    // the profile from the server shows a community (the phone had an older copy, e.g. right after an app
    // update): on to the Dashboard.
    LaunchedEffect(sessionState, currentDestination?.route) {
        val route = currentDestination?.route ?: return@LaunchedEffect
        val next = when (val state = sessionState) {
            SessionState.SignedOut -> AppDestination.Login.takeIf { route !in SignedOutRoutes }
            is SessionState.SignedIn -> when {
                state.me.groupWordAsk == pl.ambif.ambify.shared.GroupWordAsk.NEW ->
                    AppDestination.GroupWordFirst.takeIf { route != it.route && route !in SignedOutRoutes }
                route == AppDestination.GroupWordFirst.route ->
                    if (state.me.communityId == null) AppDestination.Start else AppDestination.Home
                state.me.communityId == null -> AppDestination.Start.takeIf { route !in NoBarRoutes && route !in pl.ambif.ambify.core.navigation.NoCircleRoutes }
                else -> AppDestination.Home.takeIf { route == AppDestination.Start.route }
            }
        }
        next?.let {
            navController.navigate(it.route) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // Back on the Dashboard (or a sign-in screen) leaves the app without asking: the real app goes to
    // the background like any Android app, the test app closes completely.
    val activity = LocalContext.current as? Activity
    val rootRoutes = setOf(AppDestination.Home.route, AppDestination.Login.route, AppDestination.Start.route)
    BackHandler(enabled = currentDestination?.route in rootRoutes) {
        if (BuildConfig.TEST_LOGIN) activity?.finishAndRemoveTask() else activity?.moveTaskToBack(true)
    }

    // The newer AMBiFy: a popup (by itself once per run) and the "Aktualizacja" button at the top of every screen.
    val context = LocalContext.current
    val updater = remember { AppUpdater.of(context) }
    val update by updater.state.collectAsState()
    val updatePopup by updater.popupOpen.collectAsState()
    val pastSplash = currentDestination != null && currentDestination.route != AppDestination.Splash.route
    // 0.7.10: on the student's phone, the request to allow "Do not disturb" for the school silence.
    if (pastSplash && sessionState is SessionState.SignedIn) pl.ambif.ambify.features.timetable.SilenceAccessHost()
    // 0.8.2 (B-023, board 13, dialogue 1b): accounts from before 0.8.2, once per run until answered for good.
    val legacyAsk = (sessionState as? SessionState.SignedIn)?.me?.groupWordAsk == pl.ambif.ambify.shared.GroupWordAsk.LEGACY
    if (pastSplash && legacyAsk && !pl.ambif.ambify.features.settings.GroupWordAskedThisRun.value && !(updatePopup && update.hasNews()) &&
        currentDestination?.route !in NoBarRoutes && currentDestination?.route != AppDestination.SettingsGroupWord.route
    ) {
        pl.ambif.ambify.features.settings.GroupWordLegacyDialog(
            onClose = { pl.ambif.ambify.features.settings.GroupWordAskedThisRun.value = true },
            onChange = {
                pl.ambif.ambify.features.settings.GroupWordAskedThisRun.value = true
                navController.navigate(AppDestination.SettingsGroupWord.route)
            },
        )
    }
    if (pastSplash && updatePopup && update.hasNews()) {
        UpdatePopup(update, remember(updater) {
            UpdateActions(updater::installNow, updater::installAtNight, updater::closePopup, updater::cancelNight)
        })
    }

    val appBubbles = remember { pl.ambif.ambify.ui.components.Bubbles() }
    // 0.7.9: my reports (the gold dot in Ustawienia, the line in "Co nowego"); waiting ones go out.
    LaunchedEffect(sessionState is SessionState.SignedIn) {
        if (sessionState is SessionState.SignedIn) {
            // B-014: the timetable's copy fresh every morning (after the server's 4:00 diary update).
            runCatching { pl.ambif.ambify.modules.timetable.TimetableRefreshWorker.schedule(context) }
            pl.ambif.ambify.features.reports.ReportsStore.refresh(context, session.api)
        }
        else pl.ambif.ambify.features.reports.ReportsStore.clear()
    }

    Scaffold(
        modifier = modifier,
        // B-024: the start screen is black edge to edge (also under Android's bars); the theme's colour only after it.
        containerColor = if (pastSplash) androidx.compose.material3.MaterialTheme.colorScheme.background else androidx.compose.ui.graphics.Color.Black,
        topBar = { if (pastSplash) UpdateBadge(update, onClick = updater::openPopup) },
        bottomBar = {
            if (showNavigationBar) {
                ModuleBar(
                    currentDestination = currentDestination,
                    onDestinationSelected = { route ->
                        // Tapping the module you are in goes back to its main screen (like the logo goes to the
                        // Dashboard), from any of its sub-screens. An open popup takes that tap only to close.
                        // Any screen opened from the module counts (also new ones whose route does not start with
                        // the module's): the module's main screen is in the back stack under them.
                        val inModule = moduleOf(navController.currentDestination?.route) == route ||
                            navController.currentBackStack.value.any { it.destination.route == route }
                        // The bar is above every screen: whatever is open, its tap lands on that module's main screen
                        // (inner steps of Listy, Plan… reset too).
                        moduleReselections++
                        session.previewTheme(null)
                        if (!inModule || !navController.popBackStack(route, inclusive = false)) {
                            navController.navigateToBottomDestination(route)
                        }
                    },
                )
            }
        },
    ) { contentPadding ->
        // Screens are transparent: the Scaffold paints the background and the cards' rings go on this "water".
        // An own theme's wallpaper behind the screens and their "water".
        // B-024: no wallpaper on the start screen (black there); after it, the wallpaper fills the whole screen,
        // also under Android's bars, dimmed the same everywhere (Michał 02.12).
        if (pastSplash) pl.ambif.ambify.ui.theme.WallpaperLayer()
        // B-024 (variant B): in landscape the side with Android's buttons is glass too, joined with the bar.
        if (pastSplash && showNavigationBar) NavSideGlass()
        // B-028: the screens reach the bar's gold line; in the middle they go on under the bump's glass (cut along the curve).
        val layoutDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
        val screenPadding = if (!showNavigationBar) contentPadding else androidx.compose.foundation.layout.PaddingValues(
            start = contentPadding.calculateStartPadding(layoutDirection),
            top = contentPadding.calculateTopPadding(),
            end = contentPadding.calculateEndPadding(layoutDirection),
            bottom = (contentPadding.calculateBottomPadding() - CradleDepth).coerceAtLeast(0.dp),
        )
        WaterLayer(modifier = Modifier.padding(screenPadding)) {
        // 0.7.9: "Zgłoś błąd" from any help (signed in only) and the app-wide bubble for its result.
        val signedIn = sessionState is SessionState.SignedIn
        CompositionLocalProvider(
            pl.ambif.ambify.ui.help.LocalReportBug provides (if (signedIn) { _: String -> navController.navigate(AppDestination.ReportBug.route) } else null),
            pl.ambif.ambify.features.reports.LocalAppBubbles provides appBubbles,
        ) {
        Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = AppDestination.Splash.route,
            // Every screen makes room for the keyboard (the module bar's height is already given above), so a
            // field low on the screen scrolls up above it instead of hiding under it.
            modifier = Modifier.consumeWindowInsets(screenPadding).imePadding(),
        ) {
            composable(AppDestination.Splash.route) {
                SplashScreen(
                    onNavigateToHome = {
                        if (session.isSignedIn) {
                            session.refreshInBackground()
                            openAfterSignIn()
                        } else {
                            navController.navigate(AppDestination.Login.route) {
                                popUpTo(AppDestination.Splash.route) { inclusive = true }
                            }
                        }
                    },
                )
            }

            composable(AppDestination.Login.route) {
                LoginScreen(
                    onSignedIn = ::openAfterSignIn,
                    onCreateAccount = { navController.navigate(AppDestination.Register.route) },
                    onForgotPassword = { navController.navigate(AppDestination.ResetPassword.route) },
                    notice = loginNotice,
                )
            }

            composable(AppDestination.Register.route) {
                RegisterScreen(onSignedIn = ::openAfterSignIn, onBack = { navController.popBackStack() })
            }

            composable(AppDestination.Start.route) {
                StartScreen(name = (sessionState as? SessionState.SignedIn)?.me?.name ?: "", onReady = ::openAfterSignIn)
            }

            composable(AppDestination.ResetPassword.route) {
                ResetPasswordScreen(
                    onDone = {
                        loginNotice = "Hasło zmienione. Zaloguj się nowym hasłem."
                        navController.popBackStack()
                    },
                    onBack = { navController.popBackStack() },
                )
            }

            composable(AppDestination.Home.route) {
                val me = (sessionState as? SessionState.SignedIn)?.me
                HomeScreen(
                    organizationName = me?.familyName ?: "",
                    userName = me?.name ?: "",
                    onOpenModule = { module -> navController.navigateToBottomDestination(module.route) },
                    onOpenCommunities = { navController.navigate(AppDestination.SettingsCommunities.route) },
                    onOpenForecast = { id -> navController.navigate(AppDestination.Forecast.of(id)) },
                    onOpenAttention = { module ->
                        pl.ambif.ambify.features.attention.AttentionStore.expand.value = module
                        navController.navigate(AppDestination.Attention.route)
                    },
                )
            }

            composable(AppDestination.Attention.route) {
                pl.ambif.ambify.features.attention.AttentionScreen(
                    onBack = { navController.popBackStack() },
                    onShow = { link ->
                        when (link.module) {
                            ModuleId.CALENDAR -> pl.ambif.ambify.features.attention.CalendarNavigation.open.value = link
                            ModuleId.LISTS -> pl.ambif.ambify.features.lists.ListsNavigation.open.value = link.listId
                            else -> Unit
                        }
                        navController.navigateToBottomDestination(link.module.route)
                    },
                )
            }

            composable(AppDestination.Calendar.route) {
                CalendarScreen(
                    resetKey = moduleReselections,
                    onOpenAttention = { navController.navigate(AppDestination.Attention.route) },
                    // B-043: an extra activity → its form in the Plan lekcji.
                    onOpenActivity = { id ->
                        pl.ambif.ambify.features.timetable.TimetableNavigation.open.value = id
                        navController.navigateToBottomDestination(AppDestination.Timetable.route)
                    },
                )
            }

            composable(AppDestination.Missions.route) {
                ModulePlaceholderScreen(
                    title = ModuleId.MISSIONS.label,
                    description = "Zadania, punkty i nagrody dla członków organizacji.",
                )
            }

            composable(AppDestination.Lists.route) {
                pl.ambif.ambify.features.lists.ListsScreen(resetKey = moduleReselections, onOpenAttention = { navController.navigate(AppDestination.Attention.route) })
            }

            composable(AppDestination.Communication.route) {
                ModulePlaceholderScreen(
                    title = ModuleId.COMMUNICATION.label,
                    description = "Wiadomości i dyskusje między członkami organizacji.",
                )
            }

            composable(AppDestination.Timetable.route) {
                TimetableScreen(resetKey = moduleReselections)
            }

            composable(AppDestination.School.route) {
                ModulePlaceholderScreen(
                    title = ModuleId.SCHOOL.label,
                    description = "Oceny, ogłoszenia i sprawy szkolne.",
                )
            }

            composable(AppDestination.Assistant.route) {
                ModulePlaceholderScreen(
                    title = ModuleId.ASSISTANT.label,
                    description = "Rozmowa z AI (Claude, GPT, Gemini) z załącznikami, przez bramkę AI na serwerze.",
                )
            }

            composable(AppDestination.Settings.route) {
                SettingsScreen(
                    onOpenAccount = { navController.navigate(AppDestination.SettingsAccount.route) },
                    onOpenCommunities = { navController.navigate(AppDestination.SettingsCommunities.route) },
                    onOpenApp = { navController.navigate(AppDestination.SettingsApp.route) },
                )
            }

            composable(AppDestination.SettingsAccount.route) {
                AccountSettingsScreen(onBack = { navController.popBackStack() })
            }

            composable(AppDestination.SettingsLook.route) {
                pl.ambif.ambify.features.settings.AccountThemeScreen(
                    onBack = { navController.popBackStack() },
                    onEdit = { id -> navController.navigate(AppDestination.ThemeEditor.of(null, id)) },
                )
            }

            composable(
                AppDestination.CommunityLook.route,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                pl.ambif.ambify.features.settings.CommunityThemeScreen(
                    communityId = id,
                    onBack = { navController.popBackStack() },
                    onEdit = { themeId -> navController.navigate(AppDestination.ThemeEditor.of(id, themeId)) },
                )
            }

            composable(
                AppDestination.ThemeEditor.route,
                arguments = listOf(navArgument("community") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                pl.ambif.ambify.features.settings.ThemeEditorScreen(
                    communityId = entry.arguments?.getString("community")?.takeIf { it != "-" },
                    themeId = entry.arguments?.getString("id")?.takeIf { it != "new" },
                    onExit = { navController.popBackStack() },
                )
            }

            composable(AppDestination.GroupWordFirst.route) {
                pl.ambif.ambify.features.settings.GroupWordScreen(first = true, onDone = { openAfterSignIn() }, onCancel = {})
            }

            composable(AppDestination.SettingsGroupWord.route) {
                pl.ambif.ambify.features.settings.GroupWordScreen(
                    first = false,
                    onDone = { word ->
                        word?.let { appBubbles.show(pl.ambif.ambify.ui.components.MessageKind.SUCCESS, "Zapisano: ${it.nom.replaceFirstChar { c -> c.uppercaseChar() }}") }
                        navController.popBackStack()
                    },
                    onCancel = { navController.popBackStack() },
                )
            }

            composable(AppDestination.SettingsApp.route) {
                AppSettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenGroupWord = { navController.navigate(AppDestination.SettingsGroupWord.route) },
                    onOpenLook = { navController.navigate(AppDestination.SettingsLook.route) },
                    onReportBug = {
                        pl.ambif.ambify.features.reports.ReportDraft.set(null, null)
                        navController.navigate(AppDestination.ReportBug.route)
                    },
                    onMyReports = { navController.navigate(AppDestination.MyReports.route) },
                )
            }

            composable(AppDestination.SettingsCommunities.route) {
                CommunitiesScreen(
                    onBack = { navController.popBackStack() },
                    onOpen = { id, section ->
                        navController.navigate(
                            when (section) {
                                CommunitySection.MODULES -> AppDestination.CommunityModules.of(id)
                                CommunitySection.PERMISSIONS -> AppDestination.CommunityPermissions.of(id)
                                CommunitySection.REQUESTS -> AppDestination.CommunityRequests.of(id)
                                CommunitySection.LOOK -> AppDestination.CommunityLook.of(id)
                                else -> AppDestination.CommunityPeople.of(id, section.name)
                            },
                        )
                    },
                )
            }

            composable(
                AppDestination.CommunityModules.route,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                CommunityModulesScreen(communityId = entry.arguments?.getString("id").orEmpty(), onBack = { navController.popBackStack() })
            }

            composable(
                AppDestination.CommunityPeople.route,
                arguments = listOf(navArgument("id") { type = NavType.StringType }, navArgument("section") { type = NavType.StringType }),
            ) { entry ->
                val section = runCatching { CommunitySection.valueOf(entry.arguments?.getString("section").orEmpty()) }
                    .getOrDefault(CommunitySection.MEMBERS)
                CommunityPeopleScreen(
                    communityId = entry.arguments?.getString("id").orEmpty(),
                    section = section,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(
                AppDestination.CommunityPermissions.route,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                PermissionsScreen(communityId = entry.arguments?.getString("id").orEmpty(), onBack = { navController.popBackStack() })
            }

            composable(
                AppDestination.CommunityRequests.route,
                arguments = listOf(navArgument("id") { type = NavType.StringType }),
            ) { entry ->
                RequestsScreen(communityId = entry.arguments?.getString("id").orEmpty(), onBack = { navController.popBackStack() })
            }

            composable(
                AppDestination.Forecast.route,
                arguments = listOf(navArgument("widget") { type = NavType.StringType }),
            ) { entry ->
                pl.ambif.ambify.features.home.ForecastScreen(
                    widgetId = entry.arguments?.getString("widget").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }

            composable(AppDestination.Platform.route) {
                PlatformScreen(resetKey = moduleReselections, onOpenReports = { navController.navigate(AppDestination.PlatformReports.route) })
            }

            // 0.7.9: bug reports.
            composable(AppDestination.ReportBug.route) {
                pl.ambif.ambify.features.reports.ReportBugScreen(onBack = { navController.popBackStack() })
            }
            composable(AppDestination.MyReports.route) {
                pl.ambif.ambify.features.reports.MyReportsScreen(
                    onBack = { navController.popBackStack() },
                    onOpen = { id -> navController.navigate(AppDestination.MyReport.of(id)) },
                )
            }
            composable(AppDestination.MyReport.route, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                pl.ambif.ambify.features.reports.MyReportScreen(entry.arguments?.getString("id").orEmpty(), onBack = { navController.popBackStack() })
            }
            composable(AppDestination.PlatformReports.route) {
                pl.ambif.ambify.features.platform.PlatformReportsScreen(
                    onBack = { navController.popBackStack() },
                    onOpen = { id -> navController.navigate(AppDestination.PlatformReport.of(id)) },
                )
            }
            composable(AppDestination.PlatformReport.route, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
                pl.ambif.ambify.features.platform.PlatformReportScreen(entry.arguments?.getString("id").orEmpty(), onBack = { navController.popBackStack() })
            }
        }
        BubbleHost(appBubbles)
        }
        }
        }
    }
}

/** The module bar entry a screen belongs to: the sections of Ustawienia and the screens of one community are in Ustawienia. */
private fun moduleOf(route: String?): String? = when {
    route == null -> null
    route.startsWith("settings") || route.startsWith("community/") -> AppDestination.Settings.route
    route.startsWith("platform/") -> AppDestination.Platform.route
    else -> route
}

/**
 * The module bar is above every screen: its tap always opens the main screen of that module, never the sub-screen
 * the module was left on (no saved/restored state).
 */
private fun NavHostController.navigateToBottomDestination(route: String) {
    navigate(route) {
        popUpTo(AppDestination.Home.route)
        launchSingleTop = true
    }
}
