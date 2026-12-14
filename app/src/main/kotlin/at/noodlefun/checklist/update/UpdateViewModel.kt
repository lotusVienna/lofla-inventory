package at.noodlefun.checklist.update

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import at.noodlefun.checklist.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class UpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val app: Application get() = getApplication()

    private val _state = MutableStateFlow(
        UpdateUiState(
            phase = if (BuildConfig.UPDATE_REPO.isBlank()) Phase.NotConfigured else Phase.Idle,
        ),
    )
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    /** Wird bei jedem Oeffnen/Zurueckkehren in die App aufgerufen. */
    fun onResume() {
        val s = _state.value
        if (s.needsInstallPermission && ApkInstaller.canInstall(app)) {
            _state.update { it.copy(needsInstallPermission = false) }
        }
        if (canCheck(s)) {
            val interval = if (s.phase == Phase.Error) RETRY_INTERVAL_MS else CHECK_INTERVAL_MS
            if (System.currentTimeMillis() - s.lastCheckedMillis >= interval) check()
        }
    }

    /** Knopf "Nach Updates suchen". */
    fun manualCheck() {
        val s = _state.value
        when {
            s.info != null && s.phase in setOf(Phase.Available, Phase.ReadyToInstall, Phase.Error) ->
                _state.update { it.copy(dismissed = false) }
            canCheck(s) -> check()
        }
    }

    fun dismiss() {
        if (!_state.value.mandatory) _state.update { it.copy(dismissed = true) }
    }

    fun startDownload() {
        val s = _state.value
        val info = s.info ?: return
        if (s.phase != Phase.Available && s.phase != Phase.Error) return

        if (!ApkInstaller.canInstall(app)) {
            _state.update { it.copy(needsInstallPermission = true) }
            ApkInstaller.openInstallPermissionSettings(app)
            return
        }

        _state.update {
            it.copy(phase = Phase.Downloading, progress = 0f, errorMessage = null, needsInstallPermission = false)
        }
        viewModelScope.launch {
            try {
                val file = ApkDownloader.download(app, info) { p -> _state.update { it.copy(progress = p) } }
                _state.update { it.copy(phase = Phase.ReadyToInstall, apkFile = file, progress = 1f) }
                ApkInstaller.install(app, file)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(phase = Phase.Error, errorMessage = describe(e), progress = null) }
            }
        }
    }

    /** Falls der Nutzer den System-Installer abgebrochen hat. */
    fun installAgain() {
        val file = _state.value.apkFile
        if (file != null && file.exists()) {
            try {
                ApkInstaller.install(app, file)
            } catch (e: Exception) {
                _state.update { it.copy(phase = Phase.Error, errorMessage = describe(e)) }
            }
        } else {
            _state.update { it.copy(phase = Phase.Available, apkFile = null) }
        }
    }

    private fun canCheck(s: UpdateUiState): Boolean = when (s.phase) {
        Phase.Idle, Phase.UpToDate -> true
        Phase.Error -> s.info == null // Fehler beim Download (info vorhanden) nicht ueberschreiben
        else -> false
    }

    private fun check() {
        _state.update { it.copy(phase = Phase.Checking, errorMessage = null) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            try {
                val info = UpdateChecker.fetch(BuildConfig.UPDATE_REPO)
                if (info.versionCode > BuildConfig.VERSION_CODE) {
                    _state.update {
                        it.copy(
                            phase = Phase.Available,
                            info = info,
                            mandatory = info.forced,
                            dismissed = false,
                            lastCheckedMillis = now,
                        )
                    }
                } else {
                    _state.update {
                        it.copy(phase = Phase.UpToDate, info = null, mandatory = false, lastCheckedMillis = now)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(phase = Phase.Error, info = null, errorMessage = describe(e), lastCheckedMillis = now)
                }
            }
        }
    }

    private fun describe(e: Exception): String = when (e) {
        is UnknownHostException, is SocketTimeoutException, is ConnectException ->
            "Keine Verbindung zum Update-Server. · 无法连接更新服务器。"
        is IOException ->
            if (e.message?.contains("HTTP 404") == true) {
                "Update-Quelle nicht gefunden (Repo: ${BuildConfig.UPDATE_REPO}). Das Repository muss öffentlich sein. · " +
                    "找不到更新源（仓库：${BuildConfig.UPDATE_REPO}），仓库必须是公开的。"
            } else {
                "Fehler: ${e.message} · 出错：${e.message}"
            }
        else ->
            "Fehler: ${e.message ?: e.javaClass.simpleName} · 出错：${e.message ?: e.javaClass.simpleName}"
    }

    private companion object {
        const val CHECK_INTERVAL_MS = 6 * 60 * 60 * 1000L
        const val RETRY_INTERVAL_MS = 15 * 60 * 1000L
    }
}
