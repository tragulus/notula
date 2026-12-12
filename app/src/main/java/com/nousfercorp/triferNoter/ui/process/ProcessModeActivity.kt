package com.nousfercorp.triferNoter.ui.process

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.importer.ImportController
import com.nousfercorp.triferNoter.importer.JobKind
import com.nousfercorp.triferNoter.util.ProcessLog
import kotlinx.coroutines.delay

/**
 * Notula 0.2.12: Mode proses. Layar hitam yang tetap menyala dengan cahaya minimum selama Rapikan/Kenali pembicara
 * berjalan. Bagi sistem, Notula tampil di depan dan layar menyala, sehingga penghemat daya (mis. PowerGenie di
 * Honor/Huawei) tidak menidurkan CPU atau menghentikan proses seperti saat layar dimatikan. Tertutup sendiri bila
 * semua proses selesai. Notula 0.2.14: keluar dengan menahan layar 2 detik; sentuhan biasa hanya menampilkan petunjuk
 * (di 0.2.13 sentuhan tak sengaja langsung menutupnya).
 */
class ProcessModeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
        window.decorView.setBackgroundColor(android.graphics.Color.BLACK)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        ProcessLog.log("mode", "Mode proses dibuka; ${ProcessLog.briefState(this)}")
        setContent { ProcessModeScreen(onExit = ::finish) }
    }

    override fun onDestroy() {
        ProcessLog.log("mode", "Mode proses ditutup")
        super.onDestroy()
    }

    companion object {
        fun open(context: Context) {
            context.startActivity(
                Intent(context, ProcessModeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            )
        }
    }
}

@Composable
private fun ProcessModeScreen(onExit: () -> Unit) {
    val jobs by ImportController.progress.collectAsState()
    // Tutup sendiri bila tidak ada proses lagi (jeda agar proses yang baru diantrekan sempat tercatat).
    LaunchedEffect(jobs.isEmpty()) {
        if (jobs.isEmpty()) {
            delay(5_000)
            if (ImportController.progress.value.isEmpty()) onExit()
        }
    }
    // Teks berpindah tempat tiap menit supaya tidak membekas di layar OLED.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            tick++
        }
    }
    val scope = rememberCoroutineScope()
    var showHint by remember { mutableStateOf(false) }
    LaunchedEffect(showHint) {
        if (showHint) {
            delay(3_000)
            showHint = false
        }
    }
    val spots = listOf(Alignment.Center, Alignment.TopCenter, Alignment.BottomCenter, Alignment.CenterStart, Alignment.CenterEnd)
    val dim = Color(0xFF3C3C3C)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showHint = true },
                    onPress = {
                        val hold = scope.launch {
                            delay(HOLD_TO_EXIT_MS)
                            ProcessLog.log("mode", "keluar dengan menahan layar")
                            onExit()
                        }
                        tryAwaitRelease()
                        hold.cancel()
                    },
                )
            },
    ) {
        Column(Modifier.align(spots[tick % spots.size]).padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            for (j in jobs.values) {
                val label = when (j.kind) {
                    JobKind.REFINE -> stringResource(R.string.refine_progress, (j.fraction * 100).toInt())
                    JobKind.SPEAKERS -> stringResource(R.string.speakers_progress, (j.fraction * 100).toInt())
                    else -> stringResource(R.string.import_progress, (j.fraction * 100).toInt())
                }
                Text(label, color = dim, fontSize = 15.sp, textAlign = TextAlign.Center)
            }
            if (showHint) {
                Text(
                    stringResource(R.string.process_mode_hold_hint),
                    color = Color(0xFF8A8A8A),
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Text(
                stringResource(R.string.process_mode_hint),
                color = dim,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private const val HOLD_TO_EXIT_MS = 2_000L
