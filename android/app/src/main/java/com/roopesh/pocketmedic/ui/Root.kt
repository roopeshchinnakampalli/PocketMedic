package com.roopesh.pocketmedic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.roopesh.pocketmedic.R
import com.roopesh.pocketmedic.data.ChatStore
import com.roopesh.pocketmedic.model.ModelService
import kotlinx.coroutines.delay

/** Screens of the app. */
object Routes {
    const val HOME = "home"
    const val CAMERA = "camera"
    const val CHAT = "chat/{id}"
    const val VOICE = "voice?id={id}"
    const val DIAGNOSTICS = "diagnostics"
    fun chat(id: String) = "chat/$id"
    fun voice(id: String?) = if (id == null) "voice" else "voice?id=$id"
}

/** Shows the model setup until MedGemma is on the phone and loaded, then the app. */
@Composable
fun PocketMedicRoot(model: ModelService, store: ChatStore) {
    PocketMedicTheme {
        val state by model.state.collectAsStateWithLifecycle()
        var showSplash by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) { model.loadIfNeeded() }
        LaunchedEffect(Unit) {
            delay(1400)
            showSplash = false
        }

        Box(Modifier.fillMaxSize().background(Palette.ground)) {
            if (state == ModelService.State.Loaded) {
                AppNavigation(model, store)
            } else {
                SetupScreen(model)
            }
            AnimatedVisibility(visible = showSplash, enter = androidx.compose.animation.EnterTransition.None, exit = fadeOut(tween(400))) {
                Splash()
            }
        }
    }
}

@Composable
private fun AppNavigation(model: ModelService, store: ChatStore) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            HomeScreen(
                store = store,
                model = model,
                openCamera = { nav.navigate(Routes.CAMERA) },
                openChat = { nav.navigate(Routes.chat(it)) },
                openVoice = { nav.navigate(Routes.voice(null)) },
                openDiagnostics = { nav.navigate(Routes.DIAGNOSTICS) },
            )
        }
        composable(Routes.CAMERA) {
            CameraScreen(
                store = store,
                model = model,
                back = { nav.popBackStack() },
                openChat = { id ->
                    nav.navigate(Routes.chat(id)) { popUpTo(Routes.CAMERA) { inclusive = true } }
                },
            )
        }
        composable(Routes.CHAT, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            val session = store.session(entry.arguments?.getString("id").orEmpty())
            if (session == null) {
                LaunchedEffect(Unit) { nav.popBackStack() }
            } else {
                ChatScreen(
                    session = session,
                    store = store,
                    model = model,
                    back = { nav.popBackStack() },
                    openCamera = { nav.navigate(Routes.CAMERA) },
                    openVoice = { nav.navigate(Routes.voice(session.id)) },
                )
            }
        }
        composable(
            Routes.VOICE,
            arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { entry ->
            VoiceScreen(
                session = entry.arguments?.getString("id")?.let { store.session(it) },
                store = store,
                model = model,
                back = { nav.popBackStack() },
                openChat = { id ->
                    val previous = nav.previousBackStackEntry
                    if (previous?.destination?.route == Routes.CHAT && previous.arguments?.getString("id") == id) {
                        nav.popBackStack() // Came from this chat: just go back to it.
                    } else {
                        nav.navigate(Routes.chat(id)) { popUpTo(Routes.VOICE) { inclusive = true } }
                    }
                },
            )
        }
        composable(Routes.DIAGNOSTICS) {
            DiagnosticsScreen(model = model, back = { nav.popBackStack() })
        }
    }
}

/** Picks up from the system launch screen (same teal and logo), adds the name, then fades into the app. */
@Composable
private fun Splash() {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val alpha by animateFloatAsState(if (appeared) 1f else 0f, tween(600), label = "splash")
    Box(Modifier.fillMaxSize().background(Palette.teal), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.splash_logo), contentDescription = null, modifier = Modifier.size(288.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.offset(y = (140 + 10 * (1 - alpha)).dp).alpha(alpha),
        ) {
            Text("PocketMedic", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text(
                "Private health answers, offline",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
