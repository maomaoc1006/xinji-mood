package com.xinji.mood.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.xinji.mood.R
import com.xinji.mood.ui.screens.AboutScreen
import com.xinji.mood.ui.screens.AssessResultScreen
import com.xinji.mood.ui.screens.AssessRunScreen
import com.xinji.mood.ui.screens.CrisisScreen
import com.xinji.mood.ui.screens.DataScreen
import com.xinji.mood.ui.screens.FearScreen
import com.xinji.mood.ui.screens.FirstRunScreen
import com.xinji.mood.ui.screens.HelpScreen
import com.xinji.mood.ui.screens.HomeScreen
import com.xinji.mood.ui.screens.MeScreen
import com.xinji.mood.ui.screens.MedAddScreen
import com.xinji.mood.ui.screens.MedsScreen
import com.xinji.mood.ui.screens.MoodEntryScreen
import com.xinji.mood.ui.screens.PanicActiveScreen
import com.xinji.mood.ui.screens.PanicFillScreen
import com.xinji.mood.ui.screens.PracticeScreen
import com.xinji.mood.ui.screens.RecordsScreen
import com.xinji.mood.ui.screens.RemindersScreen
import com.xinji.mood.ui.screens.ReportDetailScreen
import com.xinji.mood.ui.screens.ReportsScreen
import com.xinji.mood.ui.screens.SelfHelpScreen
import com.xinji.mood.ui.screens.SummaryScreen
import com.xinji.mood.ui.screens.ThoughtScreen
import kotlinx.coroutines.delay

private data class Tab(val route: String, val label: String, val icon: Int)

private val TABS = listOf(
    Tab("home", "今天", R.drawable.ic_home),
    Tab("records", "记录", R.drawable.ic_journal),
    Tab("selfhelp", "自助", R.drawable.ic_air),
    Tab("reports", "报告", R.drawable.ic_chart),
    Tab("me", "我的", R.drawable.ic_profile),
)

private fun titleFor(route: String): String = when {
    route.startsWith("home") -> "今天"
    route.startsWith("records") -> "记录"
    route.startsWith("selfhelp") -> "自助"
    route.startsWith("reports") -> "报告"
    route.startsWith("me") -> "我的"
    route.startsWith("mood_new") -> "记心情"
    route.startsWith("panic_active") -> ""
    route.startsWith("panic_fill") -> "发作记录"
    route.startsWith("fear_new") -> "记一件担心的事"
    route.startsWith("practice") -> "自助练习"
    route.startsWith("thought") -> "思维记录"
    route.startsWith("report/") -> "报告"
    route.startsWith("assess_run") -> "自评量表"
    route.startsWith("assess_result") -> "自评结果"
    route.startsWith("summary") -> "就诊摘要"
    route.startsWith("meds") -> "用药"
    route.startsWith("med_add") -> "添加药物"
    route.startsWith("reminders") -> "提醒"
    route.startsWith("data") -> "数据"
    route.startsWith("about") -> "关于"
    route.startsWith("help") -> "需要帮助"
    route.startsWith("crisis") -> "需要帮助"
    else -> "心迹"
}

private fun isTabRoute(route: String): Boolean = route in setOf("home", "records", "selfhelp", "reports", "me")

@Composable
fun XinjiApp(vm: AppViewModel = viewModel()) {
    val state by vm.state.collectAsState()
    XinjiTheme(MoodTheme.from(state.settings[THEME_KEY])) {
        AppContent(vm, state)
    }
}

@Composable
private fun AppContent(vm: AppViewModel, state: AppState) {
    val message by vm.message.collectAsState()

    if (!state.booted || state.settings.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Mist), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Slate)
        }
        return
    }
    if (state.settings["first_run_done"] != "1") {
        FirstRunScreen(vm)
        return
    }

    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route ?: "home"
    val showTopBar = !route.startsWith("panic_active")

    LaunchedEffect(message) {
        if (message != null) {
            delay(2600)
            vm.clearMessage()
        }
    }

    Box(Modifier.fillMaxSize().background(Mist)) {
        Column(Modifier.fillMaxSize()) {
            if (showTopBar) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Mist)
                        .statusBarsPadding()
                        .heightIn(min = 54.dp)
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!isTabRoute(route)) {
                        IconButton(onClick = { nav.popBackStack() }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = Ink)
                        }
                    } else {
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(
                        titleFor(route),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        color = Ink,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (route == "home" || route == "records") {
                        TextButton(onClick = { nav.navigate("help") }) {
                            Text("需要帮助", color = WarnOrange, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Box(
                Modifier.weight(1f).fillMaxWidth().imePadding()
                    .then(if (isTabRoute(route)) Modifier else Modifier.navigationBarsPadding()),
            ) {
                NavHost(navController = nav, startDestination = "home") {
                    // 自评结果页替换掉答题页，返回时不会回到已提交的答题界面
                    val go: (String) -> Unit = { target ->
                        if (target.startsWith("assess_result/")) {
                            nav.navigate(target) { popUpTo("assess_run/{scale}") { inclusive = true } }
                        } else nav.navigate(target)
                    }
                    val back: () -> Unit = { nav.popBackStack() }

                    composable("home") { HomeScreen(vm, go) }
                    composable("records") { RecordsScreen(vm, go) }
                    composable("selfhelp") { SelfHelpScreen(vm, go) }
                    composable("reports") { ReportsScreen(vm, go) }
                    composable("me") { MeScreen(vm, go) }

                    composable(
                        "mood_new?editId={editId}",
                        arguments = listOf(navArgument("editId") { type = NavType.LongType; defaultValue = 0L }),
                    ) { e -> MoodEntryScreen(vm, e.arguments?.getLong("editId") ?: 0L, go, back) }

                    composable("panic_active") { PanicActiveScreen(vm, go, back) }
                    composable(
                        "panic_fill?panicId={panicId}&minimal={minimal}",
                        arguments = listOf(
                            navArgument("panicId") { type = NavType.LongType; defaultValue = 0L },
                            navArgument("minimal") { type = NavType.IntType; defaultValue = 0 },
                        ),
                    ) { e ->
                        // 从「正在发作」进入时，保存后连同正在发作页一起退出，回到进入前的页面
                        val onSaved: () -> Unit = {
                            val popped = nav.popBackStack("panic_active", inclusive = true)
                            if (!popped) nav.popBackStack()
                        }
                        PanicFillScreen(
                            vm,
                            e.arguments?.getLong("panicId") ?: 0L,
                            (e.arguments?.getInt("minimal") ?: 0) == 1,
                            go, onSaved,
                        )
                    }
                    composable("fear_new") { FearScreen(vm, go, back) }

                    composable("practice/{contentId}") { e ->
                        PracticeScreen(vm, e.arguments?.getString("contentId") ?: "belly", go, back)
                    }
                    composable(
                        "thought/{thoughtId}",
                        arguments = listOf(navArgument("thoughtId") { type = NavType.LongType; defaultValue = 0L }),
                    ) { e -> ThoughtScreen(vm, e.arguments?.getLong("thoughtId") ?: 0L, go, back) }

                    composable(
                        "report/{reportId}",
                        arguments = listOf(navArgument("reportId") { type = NavType.LongType; defaultValue = 0L }),
                    ) { e -> ReportDetailScreen(vm, e.arguments?.getLong("reportId") ?: 0L, go, back) }

                    composable("assess_run/{scale}") { e ->
                        AssessRunScreen(vm, e.arguments?.getString("scale") ?: "PHQ9", go, back)
                    }
                    composable(
                        "assess_result/{assessmentId}",
                        arguments = listOf(navArgument("assessmentId") { type = NavType.LongType; defaultValue = 0L }),
                    ) { e -> AssessResultScreen(vm, e.arguments?.getLong("assessmentId") ?: 0L, go, back) }

                    composable("summary") { SummaryScreen(vm, go, back) }
                    composable("meds") { MedsScreen(vm, go, back) }
                    composable("med_add") { MedAddScreen(vm, go, back) }
                    composable("reminders") { RemindersScreen(vm, go, back) }
                    composable("data") { DataScreen(vm, go, back) }
                    composable("about") { AboutScreen(vm, go, back) }
                    composable("help") { HelpScreen(vm, go, back) }
                    composable("crisis") { CrisisScreen(vm, go, back) }
                }
            }
            if (isTabRoute(route)) {
                TabBar(current = route) { target ->
                    if (target != route) {
                        nav.navigate(target) {
                            // 回到「今天」时连同其自身一起弹出后重建；切到其他 Tab 时保留「今天」在栈底
                            popUpTo("home") { inclusive = target == "home" }
                            launchSingleTop = true
                        }
                    }
                }
            }
        }

        if (message != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (isTabRoute(route)) 72.dp else 20.dp, start = 24.dp, end = 24.dp),
                shape = RoundedCornerShape(10.dp),
                color = Ink.copy(alpha = 0.92f),
            ) {
                Text(message ?: "", color = Color.White, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
private fun TabBar(current: String, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color.White)
            .navigationBarsPadding()
            .heightIn(min = 68.dp).height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TABS.forEach { tab ->
            val selected = tab.route == current
            Column(
                Modifier.weight(1f).fillMaxSize().selectable(selected, role = Role.Tab) { onSelect(tab.route) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painterResource(tab.icon), contentDescription = null, tint = if (selected) Slate else Muted,
                    modifier = Modifier.background(if (selected) PaleBlue else Color.Transparent, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 3.dp),
                )
                Text(tab.label, style = MaterialTheme.typography.labelSmall, color = if (selected) Slate else Muted, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}
