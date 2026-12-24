package com.nousfercorp.triferNoter.update

import android.content.Context
import com.nousfercorp.triferNoter.NoterApp
import com.nousfercorp.triferNoter.R
import com.nousfercorp.triferNoter.util.ProcessLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Kerani 0.3.8: Cek Pembaruan dan unduhannya berjalan di lingkup proses, bukan di layar Pengaturan. Sebelumnya
 * unduhan batal begitu bagian Pembaruan tergulir keluar layar, HP diputar, atau Pengaturan ditutup.
 */
object UpdateSession {
    sealed interface State {
        object Idle : State
        object Checking : State
        class Message(val textRes: Int, val arg: String? = null) : State

        /** Siap diunduh, atau sudah terunduh dan tinggal dipasang. [message] menggantikan teks "versi baru tersedia". */
        class Available(val release: AppUpdate.Release, val message: Message? = null) : State
        class Downloading(val release: AppUpdate.Release, val fraction: Float?) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    private val busy: Boolean get() = _state.value.let { it is State.Checking || it is State.Downloading }

    fun check(context: Context, currentVersion: String) {
        if (busy) return
        _state.value = State.Checking
        scope(context).launch {
            _state.value = when (val result = AppUpdate.check(currentVersion)) {
                is AppUpdate.CheckResult.UpToDate -> State.Message(R.string.settings_update_latest, result.latestVersion)
                is AppUpdate.CheckResult.Available -> State.Available(result.release)
                AppUpdate.CheckResult.NoRelease -> State.Message(R.string.settings_update_no_release)
                is AppUpdate.CheckResult.NoApk -> State.Message(R.string.settings_update_no_apk, result.tag)
                is AppUpdate.CheckResult.Failed -> State.Message(R.string.settings_update_failed, result.message)
            }
        }
    }

    fun downloadAndInstall(context: Context, release: AppUpdate.Release) {
        if (busy) return
        val app = context.applicationContext
        _state.value = State.Downloading(release, null)
        scope(app).launch {
            _state.value = try {
                val apk = AppUpdate.download(app, release) { fraction ->
                    _state.value = State.Downloading(release, fraction)
                }
                // Bila Kerani sedang tidak tampil, Android menahan layar pemasang; tombol Pasang tetap tersedia.
                if (AppUpdate.install(app, apk)) State.Available(release, State.Message(R.string.settings_update_ready))
                else State.Available(release, State.Message(R.string.settings_update_permission))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProcessLog.log("pembaruan", "unduhan ${release.version} gagal: $e")
                // Yang sudah terunduh disimpan; ketukan berikutnya melanjutkan.
                State.Available(release, State.Message(R.string.settings_update_download_failed, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    private fun scope(context: Context) = (context.applicationContext as NoterApp).container.appScope
}
