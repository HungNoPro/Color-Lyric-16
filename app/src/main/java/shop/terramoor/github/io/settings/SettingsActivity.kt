package shop.terramoor.github.io.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.ProvideCouiBackdrop
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.chip.ChipTabRow
import com.itos.coui.chip.CouiChipTabItem
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.dialog.CouiDialogPlacement
import com.itos.coui.dialog.Dialog as CouiDialog
import com.itos.coui.input.CouiHapticFeedback
import com.itos.coui.input.performCouiHapticFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.ProvideCouiMenuBackdrop
import com.itos.coui.switch.Switch as CouiSwitch
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.CouiTopAppBarButtonDefaults
import com.itos.coui.topappbar.TopAppBarButton
import com.itos.coui.topappbar.TopAppBarSurface
import io.github.suqi8.coui.kmp.basic.BasicComponent
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonColors
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.TextButton
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TextFieldMode
import io.github.suqi8.coui.kmp.basic.DividerDefaults
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardDefaults
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.CheckboxLocation
import io.github.suqi8.coui.kmp.preference.CheckboxPreference
import com.itos.coui.layout.Scaffold as FloatingScaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme
import io.github.suqi8.coui.kmp.squircle.squircleBackground
import io.github.suqi8.coui.kmp.squircle.squircleClip
import io.github.suqi8.coui.kmp.utils.CouiHapticEffect
import io.github.suqi8.coui.kmp.utils.rememberCouiHaptic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import shop.terramoor.github.io.R
import shop.terramoor.github.io.settings.TerraMoorApp.Connection
import shop.terramoor.github.io.settings.coui.TagView
import shop.terramoor.github.io.settings.coui.TagViewDefaults
import kotlin.math.abs

class SettingsActivity : ComponentActivity() {
    private val app get() = application as TerraMoorApp
    private var backupBusy = mutableStateOf(false)
    private var diagnosticsBusy by mutableStateOf(false)
    private var restartBusy by mutableStateOf(false)
    private var updateResult by mutableStateOf<GitHubUpdates.Result>(GitHubUpdates.Result.Idle)
    private var updatePopupRelease by mutableStateOf<GitHubUpdates.Result.Latest?>(null)
    private var updateDownloadState by mutableStateOf<GitHubUpdates.DownloadState>(GitHubUpdates.DownloadState.Idle)
    private var updateDownloadJob: Job? = null
    private var pendingInstallApk: File? = null
    private val onboarding by lazy { getSharedPreferences("onboarding", MODE_PRIVATE) }
    private var providerStatuses by mutableStateOf<Map<LyricsProvider, Boolean>>(emptyMap())
    private var lockScreenLyricsConfirmed by mutableStateOf(false)
    private var translationHelpHidden by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lockScreenLyricsConfirmed = onboarding.getBoolean(LOCK_SCREEN_LYRICS_CONFIRMED, false)
        translationHelpHidden = onboarding.getBoolean(CapsuleBackup.TRANSLATION_HELP_HIDDEN, false)
        enableEdgeToEdge()
        val version = packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
        if (savedInstanceState == null) {
            if (!maybeTriggerDebugFakeUpdate(intent)) {
                checkForUpdates(version, showPopupIfNewer = true)
            }
        }
        setContent {
            val state by app.state.collectAsState()
            val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) exportSettings(uri)
            }
            val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) importSettings(uri)
            }
            val exportDiagnostics = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
                if (uri != null) saveDiagnostics(uri)
            }
            val unknownSourcesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                val apk = pendingInstallApk
                if (apk != null && apk.exists() && packageManager.canRequestPackageInstalls()) {
                    pendingInstallApk = null
                    launchApkInstaller(apk)
                }
            }
            val triggerInstall: (File) -> Unit = { apkFile ->
                installDownloadedApk(apkFile) {
                    runCatching {
                        unknownSourcesLauncher.launch(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")),
                        )
                    }.onFailure { notify(R.string.update_install_failed) }
                }
            }
            COUITheme(colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                SettingsPage(
                    state = state,
                    app = app,
                    version = version.versionName.orEmpty(),
                    providerStatuses = providerStatuses,
                    askForProviderCheck = !onboarding.contains(PROVIDER_CHECK),
                    setProviderCheck = ::setProviderCheck,
                    openProvider = ::openProvider,
                    lockScreenLyricsConfirmed = lockScreenLyricsConfirmed,
                    confirmLockScreenLyrics = ::confirmLockScreenLyrics,
                    translationHelpHidden = translationHelpHidden,
                    onHideTranslationHelp = { saveTranslationHelpHidden(true) },
                    restartBusy = restartBusy,
                    onRestartSystemUi = ::restartSystemUi,
                    openRepository = { openWeb(GitHubUpdates.UPSTREAM_REPOSITORY_URL) },
                    updateResult = updateResult,
                    updatePopupRelease = updatePopupRelease,
                    updateDownloadState = updateDownloadState,
                    onDismissUpdatePopup = {
                        cancelOtaDownload()
                        updatePopupRelease = null
                    },
                    onStartOtaDownload = { release ->
                        startOtaDownload(release, triggerInstall)
                    },
                    onCancelOtaDownload = ::cancelOtaDownload,
                    onInstallOtaApk = triggerInstall,
                    onOpenUpdateRelease = { url ->
                        cancelOtaDownload()
                        updatePopupRelease = null
                        openWeb(url)
                    },
                    checkForUpdates = { checkForUpdates(version, showPopupIfNewer = true) },
                    openUpdateDialog = { release ->
                        updateDownloadState = GitHubUpdates.DownloadState.Idle
                        updatePopupRelease = release
                    },
                    openReleases = { openWeb(GitHubUpdates.RELEASES_URL) },
                    copySupportGroup = ::copySupportGroup,
                    canExportDiagnostics = !diagnosticsBusy,
                    onExportDiagnostics = { exportDiagnostics.launch(DiagnosticReport.fileName()) },
                    canUseBackup = state.connection == Connection.READY && !backupBusy.value,
                    onExport = { export.launch("TerraMoor-settings.json") },
                    onImport = { import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        maybeTriggerDebugFakeUpdate(intent)
    }

    private fun maybeTriggerDebugFakeUpdate(intent: Intent?): Boolean {
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable || intent?.getBooleanExtra("debug_fake_update", false) != true) return false
        val fakeRelease = GitHubUpdates.Result.Latest(
            tag = "v1.1.8-test",
            comparison = GitHubUpdates.Comparison.NEWER,
            releaseNotes = "• Fixed AOD overlay conflict with Google Maps navigation box.\n• Added in-app COUI 17 OTA update downloader & installer.\n• Upgraded App Whitelist dialog to COUI 17 liquid glass.",
            releaseUrl = GitHubUpdates.RELEASES_URL,
            apkDownloadUrl = "https://github.com/HungNoPro/Color-Lyric-16/releases/download/v1.1.7/Color-Lyric-16-v1.1.7.apk",
            apkName = "Color-Lyric-16-v1.1.8-test.apk",
            apkSizeBytes = 34_390_048L,
        )
        updateResult = fakeRelease
        updateDownloadState = GitHubUpdates.DownloadState.Idle
        updatePopupRelease = fakeRelease
        return true
    }

    override fun onResume() {
        super.onResume()
        if (app.state.value.connection != Connection.CHECKING) app.refresh()
        refreshProviderStatuses()
    }

    private fun setProviderCheck(allowed: Boolean) {
        onboarding.edit().putBoolean(PROVIDER_CHECK, allowed).apply()
        refreshProviderStatuses()
    }

    private fun confirmLockScreenLyrics() {
        onboarding.edit().putBoolean(LOCK_SCREEN_LYRICS_CONFIRMED, true).apply()
        lockScreenLyricsConfirmed = true
    }

    private fun saveTranslationHelpHidden(hidden: Boolean) {
        onboarding.edit().putBoolean(CapsuleBackup.TRANSLATION_HELP_HIDDEN, hidden).apply()
        translationHelpHidden = hidden
    }

    private fun refreshProviderStatuses() {
        if (onboarding.getBoolean(PROVIDER_CHECK, false)) {
            providerStatuses = LyricsProvider.entries.associateWith { it.isInstalled(packageManager) }
        }
    }

    private fun openProvider(provider: LyricsProvider) {
        val launch = if (providerStatuses[provider] == true) packageManager.getLaunchIntentForPackage(provider.packageId) else null
        if (launch != null) {
            try {
                startActivity(launch)
                return
            } catch (_: ActivityNotFoundException) {
                refreshProviderStatuses()
            }
        }
        openWeb(provider.downloadPage)
    }

    private fun checkForUpdates(version: PackageInfo, showPopupIfNewer: Boolean = false) {
        if (updateResult == GitHubUpdates.Result.Checking) return
        updateResult = GitHubUpdates.Result.Checking
        lifecycleScope.launch {
            val result = GitHubUpdates.check(version.longVersionCode, version.versionName.orEmpty())
            updateResult = result
            if (showPopupIfNewer && result is GitHubUpdates.Result.Latest && result.comparison == GitHubUpdates.Comparison.NEWER) {
                updateDownloadState = GitHubUpdates.DownloadState.Idle
                updatePopupRelease = result
            }
        }
    }

    private fun startOtaDownload(
        release: GitHubUpdates.Result.Latest,
        onReadyToInstall: (File) -> Unit,
    ) {
        val url = release.apkDownloadUrl
        if (url.isNullOrBlank()) {
            updatePopupRelease = null
            openWeb(release.releaseUrl)
            return
        }
        updateDownloadJob?.cancel()
        updateDownloadState = GitHubUpdates.DownloadState.Downloading(0L, release.apkSizeBytes)
        updateDownloadJob = lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        File(cacheDir, "updates").listFiles()?.forEach { f ->
                            if (f.isFile && f.name.endsWith(".apk", ignoreCase = true)) {
                                f.delete()
                            }
                        }
                    }
                }
                val apkFile = GitHubUpdates.downloadApk(
                    context = this@SettingsActivity,
                    downloadUrl = url,
                    fileName = release.apkName,
                    expectedSizeBytes = release.apkSizeBytes,
                    onProgress = { downloaded, total ->
                        updateDownloadState = GitHubUpdates.DownloadState.Downloading(downloaded, total)
                    },
                )
                updateDownloadState = GitHubUpdates.DownloadState.Ready(apkFile)
            } catch (_: CancellationException) {
                updateDownloadState = GitHubUpdates.DownloadState.Idle
            } catch (error: Throwable) {
                updateDownloadState = GitHubUpdates.DownloadState.Failed(error.message)
            }
        }
    }

    private fun cancelOtaDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        updateDownloadState = GitHubUpdates.DownloadState.Idle
    }

    private fun hasRootAccess(): Boolean = try {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        p.waitFor() == 0
    } catch (_: Throwable) {
        false
    }

    private fun installApkViaRootAndRestartSystemUi(apkFile: File) {
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = try {
                val cmd = "pm install -r \"${apkFile.absolutePath}\" && killall com.android.systemui"
                val p = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
                p.waitFor() == 0
            } catch (_: Throwable) {
                false
            }
            if (!ok) {
                withContext(Dispatchers.Main) {
                    launchApkInstaller(apkFile)
                }
            }
        }
    }

    private fun installDownloadedApk(apkFile: File, onNeedPermission: () -> Unit) {
        if (!apkFile.exists()) {
            updateDownloadState = GitHubUpdates.DownloadState.Failed(null)
            return
        }
        if (hasRootAccess()) {
            installApkViaRootAndRestartSystemUi(apkFile)
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            notify(R.string.update_install_permission_needed)
            onNeedPermission()
            return
        }
        launchApkInstaller(apkFile)
    }

    private fun launchApkInstaller(apkFile: File) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: Throwable) {
            notify(R.string.update_install_failed)
        }
    }

    private fun copySupportGroup() {
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(getString(R.string.support_group), SUPPORT_GROUP))
    }

    private fun openWeb(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            notify(R.string.open_link_failed)
        }
    }

    private fun saveDiagnostics(uri: Uri) {
        if (diagnosticsBusy) return
        diagnosticsBusy = true
        val providers = providerStatuses
        val service = app.diagnosticService()
        lifecycleScope.launch {
            try {
                val currentSettings = app.snapshotForBackup()
                val state = app.state.value
                val snapshot = state.copy(settings = currentSettings ?: state.settings)
                val ui = DiagnosticReport.SettingsUi(
                    lockScreenLyricsConfirmed, app.restartReminder.visible.value, translationHelpHidden,
                )
                withContext(Dispatchers.IO) {
                    val report = DiagnosticReport.collect(app, snapshot, providers, service, ui)
                    checkNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use {
                        it.write(report)
                    }
                }
                notify(R.string.diagnostics_export_ok)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                app.diagnostics.failure("Export diagnostic report", error)
                notify(R.string.diagnostics_export_failed)
            } finally {
                diagnosticsBusy = false
            }
        }
    }

    private fun exportSettings(uri: Uri) {
        if (app.state.value.connection != Connection.READY) {
            notify(R.string.backup_unavailable)
            return
        }
        transferBackup(R.string.backup_export_ok) {
            val settings = checkNotNull(app.snapshotForBackup())
            val hidden = translationHelpHidden
            withContext(Dispatchers.IO) {
                checkNotNull(contentResolver.openOutputStream(uri, "wt")).use {
                    it.write(CapsuleBackup.encode(settings, hidden).toByteArray(Charsets.UTF_8))
                }
            }
        }
    }

    private fun importSettings(uri: Uri) {
        transferBackup(R.string.backup_import_ok) {
            val decoded = withContext(Dispatchers.IO) {
                checkNotNull(contentResolver.openInputStream(uri)).use(CapsuleBackup::decodeSnapshot)
            }
            check(app.restore(decoded.settings))
            decoded.translationHelpHidden?.let(::saveTranslationHelpHidden)
        }
    }

    private fun transferBackup(@StringRes success: Int, transfer: suspend () -> Unit) {
        if (backupBusy.value) return
        backupBusy.value = true
        lifecycleScope.launch {
            try {
                transfer()
                notify(success)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                notify(R.string.backup_failed)
            } finally {
                backupBusy.value = false
            }
        }
    }

    private fun restartSystemUi() {
        if (restartBusy) return
        restartBusy = true
        lifecycleScope.launch {
            try {
                app.diagnostics.note("SystemUI restart requested")
                val appliedRevision = app.revisionBeforeRestart()
                val result = SystemUiRestart.request()
                app.diagnostics.note("SystemUI restart result: $result")
                if (result == SystemUiRestart.Result.RESTARTED) app.restartReminder.systemUiRestarted(appliedRevision)
                val toastDuration = if (result == SystemUiRestart.Result.ROOT_REQUIRED) Toast.LENGTH_LONG else Toast.LENGTH_SHORT
                Toast.makeText(
                    this@SettingsActivity,
                    when (result) {
                        SystemUiRestart.Result.RESTARTED -> R.string.restart_system_ui_completed
                        SystemUiRestart.Result.ROOT_REQUIRED -> R.string.restart_system_ui_root_required
                        SystemUiRestart.Result.FAILED -> R.string.restart_system_ui_failed
                    },
                    toastDuration,
                ).show()
            } finally {
                restartBusy = false
            }
        }
    }

    private fun notify(@StringRes message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val PROVIDER_CHECK = "check_provider_installation"
        const val LOCK_SCREEN_LYRICS_CONFIRMED = "lock_screen_lyrics_confirmed"
    }
}

private const val SUPPORT_GROUP = "1102727864"
private const val ASTRAFLOW_PACKAGE = "com.astraflow.tool"

@Composable
private fun SettingsPage(
    state: TerraMoorApp.State,
    app: TerraMoorApp,
    version: String,
    providerStatuses: Map<LyricsProvider, Boolean>,
    askForProviderCheck: Boolean,
    setProviderCheck: (Boolean) -> Unit,
    openProvider: (LyricsProvider) -> Unit,
    lockScreenLyricsConfirmed: Boolean,
    confirmLockScreenLyrics: () -> Unit,
    translationHelpHidden: Boolean,
    onHideTranslationHelp: () -> Unit,
    openRepository: () -> Unit,
    updateResult: GitHubUpdates.Result,
    updatePopupRelease: GitHubUpdates.Result.Latest?,
    updateDownloadState: GitHubUpdates.DownloadState,
    onDismissUpdatePopup: () -> Unit,
    onStartOtaDownload: (GitHubUpdates.Result.Latest) -> Unit,
    onCancelOtaDownload: () -> Unit,
    onInstallOtaApk: (File) -> Unit,
    onOpenUpdateRelease: (String) -> Unit,
    checkForUpdates: () -> Unit,
    openUpdateDialog: (GitHubUpdates.Result.Latest) -> Unit,
    openReleases: () -> Unit,
    copySupportGroup: () -> Unit,
    canUseBackup: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    canExportDiagnostics: Boolean,
    onExportDiagnostics: () -> Unit,
    restartBusy: Boolean,
    onRestartSystemUi: () -> Unit,
) {
    val tabs = SettingsTab.entries
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    val pageState = rememberSaveableStateHolder()
    val currentTab = tabs.getOrElse(pager.currentPage) { SettingsTab.HOME }
    val restartReminderVisible by app.restartReminder.visible.collectAsState()
    var showRestartConfirmation by remember { mutableStateOf(false) }
    var showProviderPrompt by rememberSaveable { mutableStateOf(askForProviderCheck) }
    var showLockScreenPrompt by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(lockScreenLyricsConfirmed) {
        if (!lockScreenLyricsConfirmed && pager.currentPage == SettingsTab.TUNING.ordinal) {
            pager.scrollToPage(SettingsTab.HOME.ordinal)
        }
    }
    if (showProviderPrompt) {
        FirstLaunchRestartDialog(
            restartBusy = restartBusy,
            onDismiss = {
                showProviderPrompt = false
                setProviderCheck(false)
            },
            onRestart = {
                showProviderPrompt = false
                setProviderCheck(true)
                onRestartSystemUi()
            },
        )
    }
    if (showRestartConfirmation) {
        val dark = isSystemInDarkTheme()
        val dismiss = { showRestartConfirmation = false }
        CouiDialog(
            onDismissRequest = dismiss,
            dark = dark,
            placement = CouiDialogPlacement.Center,
            title = stringResource(R.string.restart_system_ui),
            message = stringResource(R.string.restart_system_ui_confirmation),
            dismissAction = CouiDialogAction(stringResource(android.R.string.cancel), onClick = dismiss),
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.restart_system_ui_confirm),
                enabled = !restartBusy,
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorSchemeFor(dark).accent),
                onClick = {
                    dismiss()
                    onRestartSystemUi()
                },
            ),
        )
    }
    fun selectTab(tab: SettingsTab): Boolean {
        scope.launch { pager.animateScrollToPage(tab.ordinal) }
        return true
    }
    if (showLockScreenPrompt) {
        LockScreenLyricsDialog(
            onDismiss = { showLockScreenPrompt = false },
            onConfirm = {
                confirmLockScreenLyrics()
                showLockScreenPrompt = false
                scope.launch { pager.animateScrollToPage(SettingsTab.TUNING.ordinal) }
            },
        )
    }
    BackHandler(currentTab != SettingsTab.HOME) { selectTab(SettingsTab.HOME) }
    val background = CouiPageDefaults.themeColors().background
    val dialogBackdrop = rememberCouiBackdrop()
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var fullLyricsTarget by remember { mutableStateOf<shop.terramoor.github.io.lyrics.LyricBridgeProvider.Companion.NowPlaying?>(null) }
    Box(Modifier.fillMaxSize()) {
        FloatingScaffold(
            modifier = Modifier.couiBackdrop(dialogBackdrop),
            containerColor = background,
            topBar = {
                TopAppBarSurface(gradientColor = background, dark = isSystemInDarkTheme()) {
                    SettingsTopBar(
                        titleVisibility = {
                            val offset = pager.currentPage - SettingsTab.TUNING.ordinal + pager.currentPageOffsetFraction
                            (1f - abs(offset)).coerceIn(0f, 1f)
                        },
                        showTitle = currentTab == SettingsTab.TUNING,
                        showRestartReminder = false,
                        restartAction = {
                            RestartSystemUiButton(enabled = !restartBusy) { showRestartConfirmation = true }
                        },
                    )
                }
            },
            bottomBar = { FloatingTabBar(currentTab, ::selectTab) },
        ) { padding ->
            val topPadding = remember(padding) {
                object : PaddingValues by padding {
                    override fun calculateBottomPadding() = 0.dp
                }
            }
            // Read the scaffold's padding during measurement, after it measures the shared header.
            val content = Modifier.fillMaxSize().padding(topPadding).consumeWindowInsets(padding)
            val bottomClearance = padding.calculateBottomPadding()
            ProvideCouiMenuBackdrop(isolateContent = false) { backdrop ->
                HorizontalPager(
                    state = pager,
                    modifier = backdrop.then(content),
                    beyondViewportPageCount = 1,
                    userScrollEnabled = true,
                    key = { tabs[it].name },
                ) { page ->
                    val tab = tabs[page]
                    pageState.SaveableStateProvider(tab.name) {
                        when (tab) {
                            SettingsTab.HOME -> HomePage(
                                Modifier.fillMaxSize(), bottomClearance, state, app,
                            )
                            SettingsTab.TUNING -> {
                                val visible by remember(pager, page) {
                                    derivedStateOf { abs(pager.currentPage - page + pager.currentPageOffsetFraction) < 1f }
                                }
                                TuningPage(Modifier.fillMaxSize(), bottomClearance, background, state, app, visible,
                                    translationHelpHidden, onHideTranslationHelp)
                            }
                            SettingsTab.LYRICS -> LyricsPage(
                                Modifier.fillMaxSize(), bottomClearance, state, app,
                                onOpenWhitelist = { showWhitelistDialog = true },
                                onOpenFullLyrics = { np -> fullLyricsTarget = np },
                            )
                            SettingsTab.ABOUT -> AboutPage(
                                Modifier.fillMaxSize(), bottomClearance, version, canUseBackup, onExport, onImport,
                                openRepository, updateResult, checkForUpdates, openUpdateDialog, openReleases, copySupportGroup,
                                canExportDiagnostics, onExportDiagnostics,
                            )
                        }
                    }
                }
            }
        }
        AppWhitelistDialog(
            show = showWhitelistDialog,
            initialSelected = state.settings.appWhitelistPackages,
            backdrop = dialogBackdrop,
            onDismiss = { showWhitelistDialog = false },
            onSave = { selected ->
                showWhitelistDialog = false
                app.setAppWhitelist(selected)
            },
        )
        var cachedFullLyricsTarget by remember {
            mutableStateOf<shop.terramoor.github.io.lyrics.LyricBridgeProvider.Companion.NowPlaying?>(null)
        }
        if (fullLyricsTarget != null) {
            cachedFullLyricsTarget = fullLyricsTarget
        }
        cachedFullLyricsTarget?.let { target ->
            FullLyricsDialog(
                show = fullLyricsTarget != null,
                nowPlaying = target,
                backdrop = dialogBackdrop,
                onDismiss = { fullLyricsTarget = null },
            )
        }
        if (updatePopupRelease != null && !showProviderPrompt && !showRestartConfirmation && !showLockScreenPrompt) {
            UpdateAvailableDialog(
                release = updatePopupRelease,
                currentVersion = version,
                downloadState = updateDownloadState,
                backdrop = dialogBackdrop,
                onDismiss = onDismissUpdatePopup,
                onStartDownload = { onStartOtaDownload(updatePopupRelease) },
                onCancelDownload = onCancelOtaDownload,
                onInstallApk = onInstallOtaApk,
                onOpenGitHub = { onOpenUpdateRelease(updatePopupRelease.releaseUrl) },
            )
        }
    }
}

@Composable
private fun rememberLockDialogScrollConnection(): NestedScrollConnection = remember {
    object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            Offset(x = available.x, y = available.y)

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity = available
    }
}

private data class WhitelistAppEntry(
    val packageName: String,
    val label: String,
    val isMusicApp: Boolean,
)

private enum class WhitelistFilter { ALL, MUSIC, SELECTED }

@Composable
private fun AppWhitelistDialog(
    show: Boolean,
    initialSelected: Set<String>,
    backdrop: CouiBackdrop,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    val pageColors = CouiPageDefaults.themeColors()
    val accent = CouiTheme.colorSchemeFor(dark).accent
    val haptic = rememberCouiHaptic()
    val searchState = rememberTextFieldState()
    var selected by remember { mutableStateOf(initialSelected) }
    var filter by remember { mutableStateOf(WhitelistFilter.ALL) }
    var loadingApps by remember { mutableStateOf(false) }
    var installedApps by remember { mutableStateOf<List<WhitelistAppEntry>>(emptyList()) }
    val iconCache = remember { mutableMapOf<String, ImageBitmap>() }
    val iconSizePx = remember(context) { (38 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48) }

    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        selected = initialSelected
        filter = WhitelistFilter.ALL
        searchState.clearText()
        if (installedApps.isEmpty()) {
            loadingApps = true
            val loaded = withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                val resolved = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                val musicHints = setOf(
                    "music", "spotify", "apple", "soundcloud", "tidal", "deezer", "youtube", "zing",
                    "nhaccuatui", "nct", "square", "poweramp", "neutron", "foobar", "netease", "qqmusic",
                    "kugou", "kuwo", "gramophone", "salt", "oto", "retro", "musicolet", "symfonium", "plexamp",
                    "simpmusic", "metrolist", "innertune", "vimusic", "ripmusic", "harmonize",
                )
                resolved.asSequence()
                    .mapNotNull { info ->
                        val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                        if (pkg == context.packageName) return@mapNotNull null
                        val label = info.loadLabel(pm).toString().trim().ifEmpty { pkg }
                        val low = "$pkg $label".lowercase()
                        val isMusic = musicHints.any { it in low }
                        WhitelistAppEntry(pkg, label, isMusic)
                    }
                    .distinctBy { it.packageName }
                    .sortedWith(
                        compareByDescending<WhitelistAppEntry> { it.packageName in initialSelected }
                            .thenByDescending { it.isMusicApp }
                            .thenBy { it.label.lowercase() },
                    )
                    .toList()
            }
            installedApps = loaded
            loadingApps = false
        }
    }

    val query = searchState.text.toString()
    val filtered = remember(installedApps, query, filter, selected) {
        val q = query.trim().lowercase()
        installedApps.filter { app ->
            val passFilter = when (filter) {
                WhitelistFilter.ALL -> true
                WhitelistFilter.MUSIC -> app.isMusicApp
                WhitelistFilter.SELECTED -> app.packageName in selected
            }
            if (!passFilter) return@filter false
            if (q.isEmpty()) true
            else app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
        }
    }

    if (!show) return

    val saveLabel = if (selected.isNotEmpty()) {
        "${stringResource(R.string.app_whitelist_save)} (${selected.size})"
    } else {
        stringResource(R.string.app_whitelist_save)
    }
    val filterItems = listOf(
        CouiChipTabItem(WhitelistFilter.ALL, stringResource(R.string.app_whitelist_filter_all)),
        CouiChipTabItem(WhitelistFilter.MUSIC, stringResource(R.string.app_whitelist_filter_music)),
        CouiChipTabItem(WhitelistFilter.SELECTED, stringResource(R.string.app_whitelist_filter_selected, selected.size)),
    )
    val lockScroll = rememberLockDialogScrollConnection()
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.36f).dp.coerceIn(180.dp, 320.dp)

    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        CouiDialog(
            onDismissRequest = onDismiss,
            dark = dark,
            placement = CouiDialogPlacement.Bottom,
            title = stringResource(R.string.app_whitelist_select),
            material = CouiDialogDefaults.material(dark),
            backdrop = backdrop,
            dismissAction = CouiDialogAction(
                text = stringResource(android.R.string.cancel),
                onClick = {
                    haptic(CouiHapticEffect.Strength)
                    onDismiss()
                },
            ),
            confirmAction = CouiDialogAction(
                text = saveLabel,
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(accent),
                onClick = {
                    haptic(CouiHapticEffect.Strength)
                    onSave(selected)
                },
            ),
        ) {
            val placeholderBg = COUITheme.colorScheme.surfaceContainer
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(lockScroll)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Squircle search field (suqi8 coui-squircle + TextField)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .squircleBackground(color = placeholderBg, cornerRadius = 18.dp)
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                ) {
                    TextField(
                        state = searchState,
                        modifier = Modifier.fillMaxWidth(),
                        backgroundMode = TextFieldMode.None,
                        label = stringResource(R.string.app_whitelist_search),
                        useLabelAsPlaceholder = true,
                        showClearButton = true,
                        lineLimits = TextFieldLineLimits.SingleLine,
                    )
                }

                // Liquid-glass ChipTabRow (itoseo) + quick clear pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChipTabRow(
                        modifier = Modifier.weight(1f),
                        items = filterItems,
                        selectedKey = filter,
                        onSelectedKeyChange = { key ->
                            haptic(CouiHapticEffect.Strength)
                            (key as? WhitelistFilter)?.let { filter = it }
                        },
                        backdrop = backdrop,
                        dark = dark,
                    )
                    if (selected.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .squircleBackground(color = accent.copy(alpha = 0.14f), cornerRadius = 16.dp)
                                .clickable {
                                    haptic(CouiHapticEffect.Strength)
                                    selected = emptySet()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.app_whitelist_clear),
                                color = accent,
                                style = COUITheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Grouped COUI 17 24.dp Card (suqi8) + tactile Switch (itoseo) + Squircle icons
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds(),
                    cornerRadius = 24.dp,
                    insideMargin = PaddingValues(0.dp),
                    colors = CardDefaults.defaultColors(color = pageColors.card),
                ) {
                    when {
                        loadingApps -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 44.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        filtered.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.app_whitelist_empty),
                                    color = COUITheme.colorScheme.onSurfaceSecondary,
                                    style = COUITheme.textStyles.body2,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp, max = listMaxHeight)
                                    .nestedScroll(lockScroll),
                            ) {
                                itemsIndexed(filtered, key = { _, item -> item.packageName }) { index, entry ->
                                    if (index > 0) {
                                        HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                                    }
                                    val checked = entry.packageName in selected
                                    val toggleApp: (Boolean) -> Unit = { target ->
                                        if (target != checked) {
                                            if (!view.performCouiHapticFeedback(CouiHapticFeedback.Switch)) {
                                                haptic(CouiHapticEffect.Strength)
                                            }
                                            selected = if (target) selected + entry.packageName else selected - entry.packageName
                                        }
                                    }
                                    val appIcon by produceState<ImageBitmap?>(
                                        initialValue = iconCache[entry.packageName],
                                        entry.packageName,
                                    ) {
                                        if (value == null) {
                                            val bmp = withContext(Dispatchers.IO) {
                                                runCatching {
                                                    val drawable = context.packageManager.getApplicationIcon(entry.packageName)
                                                    val bitmap = android.graphics.Bitmap.createBitmap(
                                                        iconSizePx, iconSizePx, android.graphics.Bitmap.Config.ARGB_8888,
                                                    )
                                                    val canvas = android.graphics.Canvas(bitmap)
                                                    drawable.setBounds(0, 0, iconSizePx, iconSizePx)
                                                    drawable.draw(canvas)
                                                    bitmap.asImageBitmap()
                                                }.getOrNull()
                                            }
                                            if (bmp != null) {
                                                iconCache[entry.packageName] = bmp
                                                value = bmp
                                            }
                                        }
                                    }
                                    BasicComponent(
                                        title = entry.label,
                                        summary = entry.packageName,
                                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                        onClick = { toggleApp(!checked) },
                                        startAction = {
                                            if (appIcon != null) {
                                                Image(
                                                    bitmap = appIcon!!,
                                                    contentDescription = entry.label,
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .squircleClip(cornerRadius = 11.dp),
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier
                                                        .size(38.dp)
                                                        .squircleBackground(color = placeholderBg, cornerRadius = 11.dp),
                                                )
                                            }
                                        },
                                        endActions = {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (entry.isMusicApp) {
                                                    TagView(
                                                        text = stringResource(R.string.app_whitelist_filter_music),
                                                        insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                                        colors = TagViewDefaults.tagViewColors(
                                                            containerColor = accent.copy(alpha = 0.12f),
                                                            contentColor = accent,
                                                        ),
                                                    )
                                                }
                                                CouiSwitch(
                                                    checked = checked,
                                                    onCheckedChange = null,
                                                    onDragCheckedChange = toggleApp,
                                                    hapticFeedbackEnabled = false,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    release: GitHubUpdates.Result.Latest,
    currentVersion: String,
    downloadState: GitHubUpdates.DownloadState,
    backdrop: CouiBackdrop,
    onDismiss: () -> Unit,
    onStartDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (File) -> Unit,
    onOpenGitHub: () -> Unit,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val accent = CouiTheme.colorSchemeFor(dark).accent
    val haptic = rememberCouiHaptic()
    val material = CouiDialogDefaults.material(dark)

    when (downloadState) {
        GitHubUpdates.DownloadState.Idle -> {
            val header = stringResource(R.string.update_dialog_message, release.tag, currentVersion)
            val formattedNotes = remember(release.releaseNotes) { formatReleaseNotesMarkdown(release.releaseNotes) }
            CouiDialog(
                onDismissRequest = onDismiss,
                dark = dark,
                placement = CouiDialogPlacement.Center,
                title = stringResource(R.string.update_dialog_title),
                message = if (formattedNotes.isEmpty()) header else null,
                material = material,
                backdrop = backdrop,
                dismissAction = CouiDialogAction(
                    text = stringResource(R.string.update_dialog_later),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onDismiss()
                    },
                ),
                confirmAction = CouiDialogAction(
                    text = stringResource(R.string.update_dialog_download),
                    style = CouiDialogActionStyle.Primary,
                    colors = CouiDialogDefaults.primaryActionColors(accent),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onStartDownload()
                    },
                ),
            ) {
                if (formattedNotes.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = header,
                            color = COUITheme.colorScheme.onSurfaceSecondary,
                            style = COUITheme.textStyles.body2,
                        )
                        Text(
                            text = formattedNotes,
                            color = COUITheme.colorScheme.onSurface,
                            style = COUITheme.textStyles.body2,
                        )
                    }
                }
            }
        }
        is GitHubUpdates.DownloadState.Downloading -> {
            val downloadedText = Formatter.formatShortFileSize(context, downloadState.downloadedBytes)
            val progressText = if (downloadState.totalBytes > 0L) {
                val totalText = Formatter.formatShortFileSize(context, downloadState.totalBytes)
                val percent = ((downloadState.progress ?: 0f) * 100f).toInt().coerceIn(0, 100)
                stringResource(R.string.update_downloading_progress, downloadedText, totalText, percent)
            } else {
                stringResource(R.string.update_downloading_unknown, downloadedText)
            }
            CouiDialog(
                onDismissRequest = onCancelDownload,
                dark = dark,
                placement = CouiDialogPlacement.Center,
                title = stringResource(R.string.update_downloading_title),
                material = material,
                backdrop = backdrop,
                dismissAction = null,
                confirmAction = CouiDialogAction(
                    text = stringResource(android.R.string.cancel),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onCancelDownload()
                    },
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = release.tag,
                        color = COUITheme.colorScheme.onSurface,
                        style = COUITheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        progress = downloadState.progress,
                    )
                    Text(
                        text = progressText,
                        color = COUITheme.colorScheme.onSurfaceSecondary,
                        style = COUITheme.textStyles.body2,
                    )
                }
            }
        }
        is GitHubUpdates.DownloadState.Ready -> {
            val hasRoot by produceState(initialValue = false) {
                value = withContext(Dispatchers.IO) {
                    try {
                        Runtime.getRuntime().exec(arrayOf("su", "-c", "id")).waitFor() == 0
                    } catch (_: Throwable) {
                        false
                    }
                }
            }
            CouiDialog(
                onDismissRequest = onDismiss,
                dark = dark,
                placement = CouiDialogPlacement.Center,
                title = stringResource(R.string.update_ready_title),
                message = stringResource(R.string.update_ready_message, release.tag),
                material = material,
                backdrop = backdrop,
                dismissAction = CouiDialogAction(
                    text = stringResource(R.string.update_dialog_later),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onDismiss()
                    },
                ),
                confirmAction = CouiDialogAction(
                    text = if (hasRoot) "Cài đặt & Khởi động lại SystemUI" else stringResource(R.string.update_install_now),
                    style = CouiDialogActionStyle.Primary,
                    colors = CouiDialogDefaults.primaryActionColors(accent),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onInstallApk(downloadState.apkFile)
                    },
                ),
            )
        }
        is GitHubUpdates.DownloadState.Failed -> {
            val detail = downloadState.message?.takeIf { it.isNotBlank() }
            val baseMsg = stringResource(R.string.update_download_failed_message)
            val fullMsg = if (detail != null) "$baseMsg\n($detail)" else baseMsg
            CouiDialog(
                onDismissRequest = onDismiss,
                dark = dark,
                placement = CouiDialogPlacement.Center,
                title = stringResource(R.string.update_download_failed_title),
                message = fullMsg,
                material = material,
                backdrop = backdrop,
                dismissAction = CouiDialogAction(
                    text = stringResource(R.string.update_open_github),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onOpenGitHub()
                    },
                ),
                confirmAction = CouiDialogAction(
                    text = stringResource(R.string.update_retry),
                    style = CouiDialogActionStyle.Primary,
                    colors = CouiDialogDefaults.primaryActionColors(accent),
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onStartDownload()
                    },
                ),
            )
        }
    }
}

private fun formatReleaseNotesMarkdown(raw: String): androidx.compose.ui.text.AnnotatedString {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return androidx.compose.ui.text.AnnotatedString("")
    val linkRegex = Regex("""\[([^\]]+)]\([^)]+\)""")
    val inlineTokenRegex = Regex("""\*\*(.+?)\*\*|__(.+?)__|`([^`]+)`|\*([^*]+)\*""")
    return androidx.compose.ui.text.buildAnnotatedString {
        var emittedLines = 0
        for (rawLine in trimmed.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                if (emittedLines > 0) append('\n')
                continue
            }
            if (line.matches(Regex("""^[-*_]{3,}$"""))) continue
            if (emittedLines > 0) append('\n')
            emittedLines++

            val headingMatch = Regex("""^#{1,6}\s+(.*)$""").matchEntire(line)
            if (headingMatch != null) {
                val headingText = linkRegex.replace(headingMatch.groupValues[1].trim(), "$1")
                    .replace("**", "").replace("__", "").replace("`", "")
                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold))
                append(headingText)
                pop()
                continue
            }

            val bulletMatch = Regex("""^[-*+]\s+(.*)$""").matchEntire(line)
            val content = linkRegex.replace(bulletMatch?.groupValues?.get(1)?.trim() ?: line, "$1")
            if (bulletMatch != null) append("• ")

            var cursor = 0
            for (m in inlineTokenRegex.findAll(content)) {
                if (m.range.first > cursor) append(content.substring(cursor, m.range.first))
                val bold = m.groupValues[1].ifEmpty { m.groupValues[2] }
                val code = m.groupValues[3]
                val italic = m.groupValues[4]
                when {
                    bold.isNotEmpty() -> {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold))
                        append(bold)
                        pop()
                    }
                    code.isNotEmpty() -> {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
                        append(code)
                        pop()
                    }
                    italic.isNotEmpty() -> {
                        pushStyle(androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic))
                        append(italic)
                        pop()
                    }
                }
                cursor = m.range.last + 1
            }
            if (cursor < content.length) append(content.substring(cursor))
        }
    }
}

@Composable
private fun FirstLaunchRestartDialog(
    restartBusy: Boolean,
    onDismiss: () -> Unit,
    onRestart: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    CouiDialog(
        onDismissRequest = onDismiss,
        dark = dark,
        placement = CouiDialogPlacement.Center,
        title = stringResource(R.string.first_launch_restart_title),
        message = stringResource(R.string.first_launch_restart_message),
        dismissAction = CouiDialogAction(stringResource(R.string.provider_check_later), onClick = onDismiss),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.restart_system_ui_confirm),
            enabled = !restartBusy,
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorSchemeFor(dark).accent),
            onClick = onRestart,
        ),
    )
}

@Composable
private fun LockScreenLyricsDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val dark = isSystemInDarkTheme()
    CouiDialog(
        onDismissRequest = onDismiss,
        dark = dark,
        placement = CouiDialogPlacement.Center,
        title = stringResource(R.string.lock_screen_lyrics_check),
        message = stringResource(R.string.lock_screen_lyrics_question),
        dismissAction = CouiDialogAction(stringResource(R.string.lock_screen_lyrics_later), onClick = onDismiss),
        confirmAction = CouiDialogAction(
            text = stringResource(R.string.lock_screen_lyrics_seen),
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorSchemeFor(dark).accent),
            onClick = onConfirm,
        ),
    ) {
        Image(
            painter = painterResource(R.drawable.lock_screen_lyrics_example),
            contentDescription = stringResource(R.string.lock_screen_lyrics_example_description),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
        )
    }
}

@Composable
private fun installedColor() = if (isSystemInDarkTheme()) Color(0xFF56D687) else Color(0xFF15783D)

@Composable
internal fun unavailableColor() = if (isSystemInDarkTheme()) Color(0xFFFF797D) else Color(0xFFB72232)

@Composable
private fun HomePage(
    modifier: Modifier,
    bottomClearance: Dp,
    state: TerraMoorApp.State,
    app: TerraMoorApp,
) {
    val context = LocalContext.current
    val ready = state.connection == Connection.READY
    val (title, hint) = when (state.connection) {
        Connection.CHECKING -> R.string.status_checking to null
        Connection.DISCONNECTED -> R.string.status_disconnected to R.string.status_disconnected_hint
        Connection.NO_SCOPE -> R.string.status_no_scope to R.string.status_no_scope_hint
        Connection.READY -> R.string.status_ready to null
        Connection.FAILED -> R.string.status_failed to R.string.status_failed_hint
    }
    var hookStatus by remember {
        mutableStateOf(shop.terramoor.github.io.lyrics.LyricBridgeProvider.readHookStatus(context))
    }
    DisposableEffect(context) {
        val prefs = context.getSharedPreferences(
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.HOOK_STATUS_PREFS,
            android.content.Context.MODE_PRIVATE,
        )
        hookStatus = shop.terramoor.github.io.lyrics.LyricBridgeProvider.readHookStatus(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            hookStatus = shop.terramoor.github.io.lyrics.LyricBridgeProvider.readHookStatus(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    SettingsList(modifier, bottomClearance) {
        SettingsPageTitle(R.string.app_name)
        SettingsGroup(stringResource(R.string.section_connection)) {
            BasicComponent(
                title = stringResource(title),
                summary = hint?.let { stringResource(it) },
                endActions = if (state.connection != Connection.CHECKING) {
                    {
                        Icon(painterResource(if (ready) R.drawable.ic_status_check else R.drawable.ic_status_cross),
                            contentDescription = null, tint = if (ready) installedColor() else unavailableColor())
                    }
                } else null,
            )
            val hookRows = listOf(
                R.string.hook_status_fluid to (ready && hookStatus.fluidCloud),
                R.string.hook_status_lockscreen to (ready && hookStatus.lockscreen),
                R.string.hook_status_aod to (ready && hookStatus.aod),
            )
            if (!hookRows.all { it.second }) {
                hookRows.forEach { (labelRes, active) ->
                    HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                    BasicComponent(
                        title = stringResource(labelRes),
                        endActions = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(if (active) R.string.hook_active else R.string.hook_inactive),
                                    color = if (active) installedColor() else COUITheme.colorScheme.onSurfaceVariantSummary,
                                    style = COUITheme.textStyles.body2,
                                )
                                Icon(
                                    painterResource(if (active) R.drawable.ic_status_check else R.drawable.ic_status_cross),
                                    contentDescription = null,
                                    tint = if (active) installedColor() else unavailableColor(),
                                )
                            }
                        },
                    )
                }
            }
        }
        SettingsGroup(stringResource(R.string.section_capsule)) {
            TactileSwitchPreference(
                checked = state.settings.enabled,
                onCheckedChange = { app.set(CapsuleSettings.ENABLED, it) },
                title = stringResource(R.string.enable_lyrics),
                enabled = ready,
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            val scope = rememberCoroutineScope()
            val haptic = rememberCouiHaptic()
            ArrowPreference(
                title = stringResource(R.string.prevent_capsule_collapse),
                summary = stringResource(R.string.prevent_capsule_collapse_summary),
                onClick = {
                    haptic(CouiHapticEffect.Strength)
                    val directOpened = runCatching {
                        context.startActivity(
                            Intent("oplus.fluid.seeding.settings.main").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                        true
                    }.getOrDefault(false)
                    if (!directOpened) {
                        scope.launch {
                            val rootOpened = withContext(Dispatchers.IO) {
                                runCatching {
                                    val proc = ProcessBuilder("su", "-c", "am start -a oplus.fluid.seeding.settings.main")
                                        .redirectErrorStream(true)
                                        .start()
                                    proc.waitFor() == 0
                                }.getOrDefault(false)
                            }
                            if (!rootOpened) {
                                runCatching {
                                    context.startActivity(
                                        Intent(android.provider.Settings.ACTION_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                                Toast.makeText(context, R.string.open_live_alerts_fallback, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                },
            )
        }
        SettingsGroup(stringResource(R.string.section_lockscreen_aod)) {
            TactileSwitchPreference(
                checked = state.settings.lockscreenBridge,
                onCheckedChange = { app.set(CapsuleSettings.LOCKSCREEN_BRIDGE, it) },
                title = stringResource(R.string.lockscreen_bridge),
                summary = stringResource(R.string.lockscreen_bridge_summary),
                enabled = ready && state.settings.enabled,
            )
            if (ColorOsCompat.isColorOs16) {
                HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                TactileSwitchPreference(
                    checked = state.settings.lockscreenLyricArea,
                    onCheckedChange = { app.set(CapsuleSettings.LOCKSCREEN_LYRIC_AREA, it) },
                    title = stringResource(R.string.lockscreen_lyric_area),
                    summary = stringResource(R.string.lockscreen_lyric_area_summary),
                    enabled = ready && state.settings.enabled,
                )
            }
            val bridgeOrAreaActive = state.settings.lockscreenBridge ||
                (ColorOsCompat.isColorOs16 && state.settings.lockscreenLyricArea)
            AnimatedVisibility(
                visible = bridgeOrAreaActive,
                enter = expandVertically(),
                exit = shrinkVertically(),
            ) {
                Column {
                    HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                    TactileSwitchPreference(
                        checked = state.settings.aodUnlockWhitelist,
                        onCheckedChange = { app.set(CapsuleSettings.AOD_UNLOCK_WHITELIST, it) },
                        title = stringResource(R.string.aod_unlock_whitelist),
                        summary = stringResource(R.string.aod_unlock_whitelist_summary),
                        enabled = ready && state.settings.enabled && state.settings.lockscreenBridge,
                    )
                    if (!ColorOsCompat.isColorOs16) {
                        HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                        TactileSwitchPreference(
                            checked = state.settings.keepLockscreenOnInLyrics,
                            onCheckedChange = { app.set(CapsuleSettings.KEEP_LOCKSCREEN_ON_IN_LYRICS, it) },
                            title = stringResource(R.string.keep_lockscreen_on_in_lyrics),
                            summary = stringResource(R.string.keep_lockscreen_on_in_lyrics_summary),
                            enabled = ready && state.settings.enabled && state.settings.lockscreenBridge,
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                    TactileSwitchPreference(
                        checked = state.settings.customOverlayTuning,
                        onCheckedChange = { app.set(CapsuleSettings.CUSTOM_OVERLAY_TUNING, it) },
                        title = stringResource(R.string.custom_overlay_tuning),
                        summary = stringResource(R.string.custom_overlay_tuning_summary),
                        enabled = ready && state.settings.enabled && bridgeOrAreaActive,
                    )
                }
            }
        }
        val secondRowLabels = listOf(
            stringResource(R.string.second_row_translation),
            stringResource(R.string.second_row_romanization),
            stringResource(R.string.second_row_lyric),
        )
        val motionOptions = listOf(
            LineMotion.NONE to stringResource(R.string.motion_none),
            LineMotion.UP to stringResource(R.string.motion_up),
            LineMotion.FADE to stringResource(R.string.motion_fade),
        )
        val alignmentLabels = listOf(
            stringResource(R.string.lyric_align_center),
            stringResource(R.string.lyric_align_left),
        )
        val dividerInset = Modifier.padding(horizontal = DividerDefaults.CardInset)
        AnimatedVisibility(
            visible = state.settings.customOverlayTuning &&
                (state.settings.lockscreenBridge || (ColorOsCompat.isColorOs16 && state.settings.lockscreenLyricArea)),
            enter = expandVertically(),
            exit = shrinkVertically(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val aodControlsEnabled = ready && state.settings.enabled && state.settings.lockscreenBridge
                SettingsGroup(stringResource(R.string.section_aod_custom)) {
                    TactileSwitchPreference(
                        checked = state.settings.aodDoubleLine,
                        onCheckedChange = { app.set(CapsuleSettings.AOD_DOUBLE_LINE, it) },
                        title = stringResource(R.string.double_line_lyrics),
                        enabled = aodControlsEnabled,
                    )
                    HorizontalDivider(dividerInset)
                    TuningDropdown(
                        title = stringResource(R.string.second_row_content),
                        items = secondRowLabels,
                        selectedIndex = state.settings.aodSecondRowContent.ordinal,
                        enabled = aodControlsEnabled && state.settings.aodDoubleLine,
                        onSelectedIndexChange = { app.setAodSecondRowContent(SecondRowContent.entries[it]) },
                    )
                    HorizontalDivider(dividerInset)
                    TuningDropdown(
                        title = stringResource(R.string.lyric_alignment),
                        items = alignmentLabels,
                        selectedIndex = state.settings.aodLyricAlignment.ordinal,
                        enabled = aodControlsEnabled,
                        onSelectedIndexChange = { app.setAodLyricAlignment(LyricAlignment.entries[it]) },
                    )
                    HorizontalDivider(dividerInset)
                    TactileSwitchPreference(
                        checked = state.settings.aodIntroDots,
                        onCheckedChange = { app.set(CapsuleSettings.AOD_INTRO_DOTS, it) },
                        title = stringResource(R.string.lyric_intro_dots),
                        enabled = aodControlsEnabled,
                    )
                    HorizontalDivider(dividerInset)
                    TuningDropdown(
                        title = stringResource(R.string.section_motion),
                        items = motionOptions.map { it.second },
                        selectedIndex = motionOptions.indexOfFirst { it.first == state.settings.aodMotion }.coerceAtLeast(0),
                        enabled = aodControlsEnabled,
                        onSelectedIndexChange = { app.setAodMotion(motionOptions[it].first) },
                    )
                }
                val lsControlsEnabled = ready && state.settings.enabled && (state.settings.lockscreenLyricArea || state.settings.lockscreenBridge)
                SettingsGroup(stringResource(R.string.section_lockscreen_custom)) {
                    TactileSwitchPreference(
                        checked = state.settings.lockscreenDoubleLine,
                        onCheckedChange = { app.set(CapsuleSettings.LOCKSCREEN_DOUBLE_LINE, it) },
                        title = stringResource(R.string.double_line_lyrics),
                        enabled = lsControlsEnabled,
                    )
                    HorizontalDivider(dividerInset)
                    val lockscreenSecondRowOptions = if (ColorOsCompat.isColorOs16) {
                        SecondRowContent.entries.toList()
                    } else {
                        SecondRowContent.entries.filter { it != SecondRowContent.LYRIC }
                    }
                    val lockscreenSecondRowLabels = lockscreenSecondRowOptions.map { option ->
                        when (option) {
                            SecondRowContent.LYRIC -> stringResource(R.string.second_row_lyric)
                            SecondRowContent.TRANSLATION -> stringResource(R.string.second_row_translation)
                            SecondRowContent.ROMANIZATION -> stringResource(R.string.second_row_romanization)
                        }
                    }
                    TuningDropdown(
                        title = stringResource(R.string.second_row_content),
                        items = lockscreenSecondRowLabels,
                        selectedIndex = lockscreenSecondRowOptions.indexOf(state.settings.lockscreenSecondRowContent).coerceAtLeast(0),
                        enabled = lsControlsEnabled && state.settings.lockscreenDoubleLine,
                        onSelectedIndexChange = { app.setLockscreenSecondRowContent(lockscreenSecondRowOptions[it]) },
                    )
                    HorizontalDivider(dividerInset)
                    TactileSwitchPreference(
                        checked = state.settings.lockscreenSecondRowNewline,
                        onCheckedChange = { app.set(CapsuleSettings.LOCKSCREEN_SECOND_ROW_NEWLINE, it) },
                        title = "Buộc dòng thứ 2 xuống dòng",
                        enabled = lsControlsEnabled && state.settings.lockscreenDoubleLine,
                    )
                    HorizontalDivider(dividerInset)
                    var sliderScale by remember(state.settings.lockscreenSecondRowScale) {
                        mutableStateOf(state.settings.lockscreenSecondRowScale.toFloat())
                    }
                    LaunchedEffect(sliderScale) {
                        val target = sliderScale.toInt()
                        if (target != state.settings.lockscreenSecondRowScale) {
                            kotlinx.coroutines.delay(150)
                            app.setLockscreenSecondRowScale(target)
                        }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = "Cỡ chữ dòng thứ 2", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text(text = "${sliderScale.toInt()}%", fontSize = 13.sp, color = Color.Gray)
                        }
                        com.itos.coui.slider.Slider(
                            value = sliderScale,
                            onValueChange = { v: Float -> sliderScale = v },
                            onValueChangeFinished = { app.setLockscreenSecondRowScale(sliderScale.toInt()) },
                            valueRange = 60f..120f,
                            enabled = lsControlsEnabled && state.settings.lockscreenDoubleLine,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (ColorOsCompat.isColorOs16) {
                        HorizontalDivider(dividerInset)
                        TuningDropdown(
                            title = stringResource(R.string.lyric_alignment),
                            items = alignmentLabels,
                            selectedIndex = state.settings.lockscreenLyricAlignment.ordinal,
                            enabled = lsControlsEnabled,
                            onSelectedIndexChange = { app.setLockscreenLyricAlignment(LyricAlignment.entries[it]) },
                        )
                        HorizontalDivider(dividerInset)
                        TactileSwitchPreference(
                            checked = state.settings.lockscreenIntroDots,
                            onCheckedChange = { app.set(CapsuleSettings.LOCKSCREEN_INTRO_DOTS, it) },
                            title = stringResource(R.string.lyric_intro_dots),
                            enabled = lsControlsEnabled,
                        )
                        HorizontalDivider(dividerInset)
                        TuningDropdown(
                            title = stringResource(R.string.section_motion),
                            items = motionOptions.map { it.second },
                            selectedIndex = motionOptions.indexOfFirst { it.first == state.settings.lockscreenMotion }.coerceAtLeast(0),
                            enabled = lsControlsEnabled,
                            onSelectedIndexChange = { app.setLockscreenMotion(motionOptions[it].first) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricsPage(
    modifier: Modifier,
    bottomClearance: Dp,
    state: TerraMoorApp.State,
    app: TerraMoorApp,
    onOpenWhitelist: () -> Unit,
    onOpenFullLyrics: (shop.terramoor.github.io.lyrics.LyricBridgeProvider.Companion.NowPlaying) -> Unit,
) {
    val context = LocalContext.current
    val ready = state.connection == Connection.READY
    val haptic = rememberCouiHaptic()
    val sourceOptions = listOf(
        LyricSourceMode.AUTO to stringResource(R.string.source_auto),
        LyricSourceMode.APPLE_MUSIC to stringResource(R.string.source_apple_music),
        LyricSourceMode.BETTER_LYRICS to stringResource(R.string.source_better_lyrics),
        LyricSourceMode.YOUTUBE_MUSIC to stringResource(R.string.source_youtube_music),
        LyricSourceMode.YOUTUBE_CAPTIONS to "YouTube Captions",
        LyricSourceMode.LRCLIB to stringResource(R.string.source_lrclib),
        LyricSourceMode.KUGOU to stringResource(R.string.source_kugou),
        LyricSourceMode.QQ_MUSIC to stringResource(R.string.source_qq_music),
        LyricSourceMode.LYRICS_OVH to stringResource(R.string.source_lyrics_ovh),
        LyricSourceMode.EXTERNAL_ONLY to stringResource(R.string.source_external_only),
    )
    val visibleSourceOptions = sourceOptions.filter { (mode, _) ->
        mode == LyricSourceMode.AUTO ||
            mode == LyricSourceMode.EXTERNAL_ONLY ||
            mode.name in state.settings.enabledLyricSources
    }
    val selectedSourceIndex = visibleSourceOptions.indexOfFirst { it.first == state.settings.lyricSourceMode }.coerceAtLeast(0)
    val langOptions = TranslateTargetLang.entries.map { lang ->
        lang to if (lang == TranslateTargetLang.SYSTEM) stringResource(R.string.translate_lang_system) else lang.label
    }
    val selectedLangIndex = langOptions.indexOfFirst { it.first == state.settings.translateTargetLang }.coerceAtLeast(0)
    var showEnabledSourcesDialog by remember { mutableStateOf(false) }
    var cacheStats by remember {
        mutableStateOf(shop.terramoor.github.io.lyrics.OnlineLyricFetcher.CacheStats(0, 0L))
    }
    var nowPlaying by remember {
        mutableStateOf(shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlaying(context))
    }
    val nowPlayingCover by produceState<ImageBitmap?>(initialValue = null, nowPlaying.title, nowPlaying.coverRev) {
        value = if (nowPlaying.title.isBlank() || nowPlaying.coverRev == 0L) null
        else withContext(Dispatchers.IO) {
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlayingCover(context)?.asImageBitmap()
        }
    }
    LaunchedEffect(context) {
        cacheStats = withContext(Dispatchers.IO) {
            shop.terramoor.github.io.lyrics.OnlineLyricFetcher.cacheStats(context)
        }
    }
    DisposableEffect(context) {
        val prefs = context.getSharedPreferences(
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.NOW_PLAYING_PREFS,
            android.content.Context.MODE_PRIVATE,
        )
        nowPlaying = shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlaying(context)
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            nowPlaying = shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlaying(context)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    val dark = isSystemInDarkTheme()
    val accent = CouiTheme.colorSchemeFor(dark).accent
    val sourceTagLabel = formatNowPlayingSource(nowPlaying.source)
    var trackOffsetMs by remember(nowPlaying.title, nowPlaying.artist) {
        mutableStateOf(
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.readTrackOffset(
                context,
                nowPlaying.title,
                nowPlaying.artist,
            ),
        )
    }

    fun updateTrackOffset(nextMs: Long) {
        if (nowPlaying.title.isBlank()) return
        val saved = shop.terramoor.github.io.lyrics.LyricBridgeProvider.saveTrackOffset(
            context,
            nowPlaying.title,
            nowPlaying.artist,
            nextMs,
        )
        trackOffsetMs = saved
        haptic(CouiHapticEffect.Strength)
        CapsuleSettingsUpdate.publishLiveCommand(
            context,
            CapsuleSettingsUpdate.CMD_SET_OFFSET,
            offsetMs = saved,
        )
    }

    SettingsList(modifier, bottomClearance) {
        SettingsPageTitle(R.string.lyrics_page_title)
        SettingsGroup(stringResource(R.string.section_now_playing)) {
            val hasTrack = nowPlaying.title.isNotBlank()
            val hasLyrics = hasTrack && nowPlaying.source.isNotBlank()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (hasLyrics) {
                            Modifier.clickable {
                                haptic(CouiHapticEffect.Strength)
                                onOpenFullLyrics(nowPlaying)
                            }
                        } else Modifier,
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val cover = nowPlayingCover
                if (hasTrack && cover != null) {
                    Image(
                        bitmap = cover,
                        contentDescription = nowPlaying.title,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp)),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(COUITheme.colorScheme.surfaceContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_lyrics_provider),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp),
                            tint = COUITheme.colorScheme.onSurfaceSecondary,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = if (hasTrack) nowPlaying.title else stringResource(R.string.now_playing_idle),
                        color = COUITheme.colorScheme.onSurface,
                        style = COUITheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (hasTrack && nowPlaying.artist.isNotBlank()) {
                        Text(
                            text = nowPlaying.artist,
                            color = COUITheme.colorScheme.onSurfaceSecondary,
                            style = COUITheme.textStyles.body2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasTrack) {
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TagView(
                                text = sourceTagLabel,
                                insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                colors = TagViewDefaults.tagViewColors(
                                    containerColor = if (nowPlaying.source.isNotBlank()) accent.copy(alpha = 0.14f)
                                    else COUITheme.colorScheme.surfaceContainer,
                                    contentColor = if (nowPlaying.source.isNotBlank()) accent
                                    else COUITheme.colorScheme.onSurfaceSecondary,
                                ),
                            )
                            if (nowPlaying.wordTimed) {
                                TagView(
                                    text = stringResource(R.string.now_playing_word_timed),
                                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    colors = TagViewDefaults.tagViewColors(
                                        containerColor = COUITheme.colorScheme.surfaceContainer,
                                        contentColor = COUITheme.colorScheme.onSurfaceSecondary,
                                    ),
                                )
                            }
                            if (hasLyrics) {
                                Text(
                                    text = stringResource(R.string.now_playing_view_full),
                                    color = accent,
                                    style = COUITheme.textStyles.body2.copy(fontSize = 12.sp),
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(start = 2.dp),
                                )
                            }
                        }
                    }
                }
                if (hasTrack) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(COUITheme.colorScheme.surfaceContainer)
                            .clickable(enabled = ready) {
                                haptic(CouiHapticEffect.Strength)
                                CapsuleSettingsUpdate.publishLiveCommand(
                                    context,
                                    CapsuleSettingsUpdate.CMD_REFRESH_LYRICS,
                                )
                                Toast.makeText(context, R.string.now_playing_refreshing_toast, Toast.LENGTH_SHORT).show()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_restart_rounded),
                            contentDescription = stringResource(R.string.now_playing_refresh_lyrics),
                            modifier = Modifier.size(18.dp),
                            tint = if (ready) COUITheme.colorScheme.onSurface else COUITheme.colorScheme.onSurfaceSecondary,
                        )
                    }
                }
            }
            if (hasLyrics) {
                HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.now_playing_offset_label),
                        color = COUITheme.colorScheme.onSurface,
                        style = COUITheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val step = shop.terramoor.github.io.lyrics.LyricBridgeProvider.OFFSET_STEP_MS
                        val canMinus = trackOffsetMs > shop.terramoor.github.io.lyrics.LyricBridgeProvider.MIN_OFFSET_MS
                        val canPlus = trackOffsetMs < shop.terramoor.github.io.lyrics.LyricBridgeProvider.MAX_OFFSET_MS
                        OffsetPillButton(
                            text = "-0.2s",
                            enabled = ready && canMinus,
                            highlighted = false,
                            accent = accent,
                            onClick = { updateTrackOffset(trackOffsetMs - step) },
                        )
                        OffsetPillButton(
                            text = formatOffsetSeconds(trackOffsetMs),
                            enabled = ready && trackOffsetMs != 0L,
                            highlighted = trackOffsetMs != 0L,
                            accent = accent,
                            onClick = { updateTrackOffset(0L) },
                        )
                        OffsetPillButton(
                            text = "+0.2s",
                            enabled = ready && canPlus,
                            highlighted = false,
                            accent = accent,
                            onClick = { updateTrackOffset(trackOffsetMs + step) },
                        )
                    }
                }
            }
        }
        SettingsGroup(stringResource(R.string.section_lyrics_source)) {
            TuningDropdown(
                title = stringResource(R.string.lyric_source_mode),
                items = visibleSourceOptions.map { it.second },
                selectedIndex = selectedSourceIndex,
                enabled = ready,
                onSelectedIndexChange = { idx ->
                    visibleSourceOptions.getOrNull(idx)?.first?.let(app::setLyricSourceMode)
                },
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            val enabledCount = state.settings.enabledLyricSources.size
            val toggleableSources = sourceOptions.filter {
                it.first != LyricSourceMode.AUTO && it.first != LyricSourceMode.EXTERNAL_ONLY
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = ready) { showEnabledSourcesDialog = true }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nguồn lyric được sử dụng",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "Đang bật $enabledCount/${toggleableSources.size} nguồn",
                        fontSize = 13.sp,
                        color = Color.Gray,
                    )
                }
            }
            var draftSelection by remember(showEnabledSourcesDialog, state.settings.enabledLyricSources) {
                mutableStateOf(state.settings.enabledLyricSources)
            }
            if (showEnabledSourcesDialog) {
                CouiDialog(
                    title = "Nguồn lyric được sử dụng",
                    placement = CouiDialogPlacement.Center,
                    onDismissRequest = { showEnabledSourcesDialog = false },
                    dismissAction = CouiDialogAction(
                        stringResource(android.R.string.cancel),
                        onClick = { showEnabledSourcesDialog = false },
                    ),
                    confirmAction = CouiDialogAction(
                        stringResource(android.R.string.ok),
                        onClick = {
                            app.setEnabledLyricSources(draftSelection)
                            showEnabledSourcesDialog = false
                        },
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        toggleableSources.forEach { (mode, label) ->
                            val key = mode.name
                            val checked = key in draftSelection
                            TactileSwitchPreference(
                                checked = checked,
                                onCheckedChange = { isChecked ->
                                    draftSelection = if (isChecked) draftSelection + key else draftSelection - key
                                },
                                title = label,
                                enabled = ready,
                            )
                        }
                    }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            TactileSwitchPreference(
                checked = state.settings.interpolateWordLyrics,
                onCheckedChange = { app.set(CapsuleSettings.INTERPOLATE_WORD_LYRICS, it) },
                title = stringResource(R.string.interpolate_word_lyrics),
                summary = stringResource(R.string.interpolate_word_lyrics_summary),
                enabled = ready,
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            TactileSwitchPreference(
                checked = state.settings.autoTranslateVi,
                onCheckedChange = { app.set(CapsuleSettings.AUTO_TRANSLATE_VI, it) },
                title = stringResource(R.string.auto_translate_vi),
                summary = stringResource(R.string.auto_translate_vi_summary),
                enabled = ready,
            )
            if (state.settings.autoTranslateVi) {
                HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                TuningDropdown(
                    title = stringResource(R.string.translate_target_lang),
                    items = langOptions.map { it.second },
                    selectedIndex = selectedLangIndex,
                    enabled = ready,
                    onSelectedIndexChange = { idx ->
                        langOptions.getOrNull(idx)?.first?.let(app::setTranslateTargetLang)
                    },
                )
            }
        }
        SettingsGroup(stringResource(R.string.section_lyrics_players)) {
            TactileSwitchPreference(
                checked = state.settings.appWhitelistEnabled,
                onCheckedChange = { app.set(CapsuleSettings.APP_WHITELIST_ENABLED, it) },
                title = stringResource(R.string.app_whitelist_title),
                summary = stringResource(R.string.app_whitelist_summary),
                enabled = ready,
            )
            if (state.settings.appWhitelistEnabled) {
                HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
                val count = state.settings.appWhitelistPackages.size
                val colors = COUITheme.colorScheme
                ArrowPreference(
                    title = stringResource(R.string.app_whitelist_select),
                    enabled = ready,
                    endActions = {
                        Text(
                            text = if (count > 0) stringResource(R.string.app_whitelist_selected_count, count)
                            else stringResource(R.string.app_whitelist_none_selected),
                            color = if (ready) colors.onSurfaceSecondary else colors.disabledOnSecondaryVariant,
                            style = COUITheme.textStyles.body2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        haptic(CouiHapticEffect.Strength)
                        onOpenWhitelist()
                    },
                )
            }
        }
        SettingsGroup(stringResource(R.string.section_lyrics_cache)) {
            TactileSwitchPreference(
                checked = state.settings.autoClearCache,
                onCheckedChange = { enabled ->
                    app.set(CapsuleSettings.AUTO_CLEAR_CACHE, enabled)
                    if (enabled) {
                        shop.terramoor.github.io.lyrics.OnlineLyricFetcher.pruneCache(context)
                        cacheStats = shop.terramoor.github.io.lyrics.OnlineLyricFetcher.cacheStats(context)
                    }
                },
                title = stringResource(R.string.auto_clear_lyric_cache),
                summary = stringResource(R.string.auto_clear_lyric_cache_summary),
                enabled = ready,
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            val formattedCacheSize = android.text.format.Formatter.formatShortFileSize(context, cacheStats.totalBytes)
            BasicComponent(
                title = stringResource(R.string.clear_lyric_cache),
                summary = stringResource(R.string.lyric_cache_usage, formattedCacheSize, cacheStats.fileCount),
                onClick = {
                    haptic(CouiHapticEffect.Strength)
                    shop.terramoor.github.io.lyrics.OnlineLyricFetcher.clearCache(context)
                    cacheStats = shop.terramoor.github.io.lyrics.OnlineLyricFetcher.cacheStats(context)
                    Toast.makeText(context, R.string.clear_lyric_cache_done, Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
}

@Composable
private fun OffsetPillButton(
    text: String,
    enabled: Boolean,
    highlighted: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val bg = when {
        highlighted -> accent.copy(alpha = 0.16f)
        else -> COUITheme.colorScheme.surfaceContainer
    }
    val fg = when {
        highlighted -> accent
        enabled -> COUITheme.colorScheme.onSurface
        else -> COUITheme.colorScheme.onSurfaceSecondary.copy(alpha = 0.5f)
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            style = COUITheme.textStyles.body2.copy(fontSize = 12.sp),
            fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium,
        )
    }
}

private fun formatOffsetSeconds(offsetMs: Long): String {
    if (offsetMs == 0L) return "0.0s"
    val sign = if (offsetMs > 0L) "+" else "-"
    val tenths = kotlin.math.abs(offsetMs) / 100L
    return "$sign${tenths / 10}.${tenths % 10}s"
}

private fun formatLyricTimestamp(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val totalSec = safe / 1000L
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(java.util.Locale.US, "%02d:%02d", min, sec)
}

@Composable
private fun FullLyricsDialog(
    show: Boolean,
    nowPlaying: shop.terramoor.github.io.lyrics.LyricBridgeProvider.Companion.NowPlaying,
    backdrop: CouiBackdrop,
    onDismiss: () -> Unit,
) {
    if (!show) return

    val context = LocalContext.current
    val view = LocalView.current
    val dark = isSystemInDarkTheme()
    val pageColors = CouiPageDefaults.themeColors()
    val accent = CouiTheme.colorSchemeFor(dark).accent
    val haptic = rememberCouiHaptic()
    var highlightedIndex by remember(nowPlaying.title, nowPlaying.artist, nowPlaying.lyricsRev) {
        mutableStateOf(-1)
    }
    val lines by produceState<List<shop.terramoor.github.io.lyrics.LyricBridgeProvider.Companion.NowPlayingLyricLine>>(
        initialValue = emptyList(),
        nowPlaying.title,
        nowPlaying.artist,
        nowPlaying.lyricsRev,
    ) {
        value = withContext(Dispatchers.IO) {
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlayingLyrics(context)
        }
    }
    val coverBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        nowPlaying.title,
        nowPlaying.artist,
        nowPlaying.coverRev,
    ) {
        value = withContext(Dispatchers.IO) {
            shop.terramoor.github.io.lyrics.LyricBridgeProvider.readNowPlayingCover(context)?.asImageBitmap()
        }
    }
    val sourceLabel = formatNowPlayingSource(nowPlaying.source)
    val copiedToast = stringResource(R.string.full_lyrics_copied)
    val lockScroll = rememberLockDialogScrollConnection()
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.40f).dp.coerceIn(190.dp, 340.dp)

    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        CouiDialog(
            onDismissRequest = onDismiss,
            dark = dark,
            placement = CouiDialogPlacement.Bottom,
            title = stringResource(R.string.full_lyrics_title),
            material = CouiDialogDefaults.material(dark),
            backdrop = backdrop,
            dismissAction = if (lines.isNotEmpty()) {
                CouiDialogAction(
                    text = stringResource(R.string.full_lyrics_copy),
                    onClick = {
                        if (!view.performCouiHapticFeedback(CouiHapticFeedback.Switch)) {
                            haptic(CouiHapticEffect.Strength)
                        }
                        val body = buildString {
                            append(nowPlaying.title)
                            if (nowPlaying.artist.isNotBlank()) {
                                append(" — ").append(nowPlaying.artist)
                            }
                            append("\n\n")
                            lines.forEach { line ->
                                append(line.text).append('\n')
                                if (!line.translation.isNullOrBlank()) {
                                    append(line.translation).append('\n')
                                }
                            }
                        }.trim()
                        val cm = context.getSystemService(ClipboardManager::class.java)
                        cm?.setPrimaryClip(ClipData.newPlainText("Lyrics", body))
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    },
                )
            } else null,
            confirmAction = CouiDialogAction(
                text = stringResource(R.string.full_lyrics_close),
                style = CouiDialogActionStyle.Primary,
                colors = CouiDialogDefaults.primaryActionColors(accent),
                onClick = {
                    haptic(CouiHapticEffect.Strength)
                    onDismiss()
                },
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .nestedScroll(lockScroll)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Track Header Card (suqi8 24.dp Card + coui-squircle cover)
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 24.dp,
                    insideMargin = PaddingValues(14.dp),
                    colors = CardDefaults.defaultColors(color = pageColors.card),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (coverBitmap != null) {
                            Image(
                                bitmap = coverBitmap!!,
                                contentDescription = nowPlaying.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .squircleClip(cornerRadius = 14.dp),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .squircleBackground(color = accent.copy(alpha = 0.14f), cornerRadius = 14.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "♪",
                                    color = accent,
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = nowPlaying.title,
                                color = COUITheme.colorScheme.onSurface,
                                style = COUITheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (nowPlaying.artist.isNotBlank()) {
                                Text(
                                    text = nowPlaying.artist,
                                    color = COUITheme.colorScheme.onSurfaceSecondary,
                                    style = COUITheme.textStyles.body2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TagView(
                                    text = sourceLabel,
                                    insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                    colors = TagViewDefaults.tagViewColors(
                                        containerColor = accent.copy(alpha = 0.14f),
                                        contentColor = accent,
                                    ),
                                )
                                if (nowPlaying.wordTimed) {
                                    TagView(
                                        text = stringResource(R.string.now_playing_word_timed),
                                        insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        colors = TagViewDefaults.tagViewColors(
                                            containerColor = COUITheme.colorScheme.surfaceContainer,
                                            contentColor = COUITheme.colorScheme.onSurfaceSecondary,
                                        ),
                                    )
                                }
                                if (lines.isNotEmpty()) {
                                    TagView(
                                        text = stringResource(R.string.full_lyrics_line_count, lines.size),
                                        insideMargin = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        colors = TagViewDefaults.tagViewColors(
                                            containerColor = COUITheme.colorScheme.surfaceContainer,
                                            contentColor = COUITheme.colorScheme.onSurfaceSecondary,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                if (lines.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.full_lyrics_tap_to_seek),
                        color = COUITheme.colorScheme.onSurfaceSecondary,
                        style = COUITheme.textStyles.body2.copy(fontSize = 12.sp),
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }

                // Full Lyrics List Card (suqi8 24.dp Card + coui-squircle rows + Oplus haptic)
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clipToBounds(),
                    cornerRadius = 24.dp,
                    insideMargin = PaddingValues(vertical = 6.dp),
                    colors = CardDefaults.defaultColors(color = pageColors.card),
                ) {
                    if (lines.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = stringResource(R.string.full_lyrics_empty),
                                color = COUITheme.colorScheme.onSurfaceSecondary,
                                style = COUITheme.textStyles.body2,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 190.dp, max = listMaxHeight)
                                .nestedScroll(lockScroll),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(lines, key = { idx, line -> "${line.startMs}_$idx" }) { idx, line ->
                                val isActive = idx == highlightedIndex
                                val rowBg by animateColorAsState(
                                    targetValue = if (isActive) accent.copy(alpha = 0.12f) else Color.Transparent,
                                    label = "lyricRowBg",
                                )
                                val primaryColor by animateColorAsState(
                                    targetValue = if (isActive) accent else COUITheme.colorScheme.onSurface,
                                    label = "lyricPrimaryColor",
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .squircleBackground(color = rowBg, cornerRadius = 14.dp)
                                        .squircleClip(cornerRadius = 14.dp)
                                        .clickable {
                                            highlightedIndex = idx
                                            if (!view.performCouiHapticFeedback(CouiHapticFeedback.Switch)) {
                                                haptic(CouiHapticEffect.Strength)
                                            }
                                            CapsuleSettingsUpdate.publishLiveCommand(
                                                context,
                                                CapsuleSettingsUpdate.CMD_SEEK_TO,
                                                offsetMs = line.startMs,
                                            )
                                        }
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .padding(top = 2.dp)
                                            .squircleBackground(
                                                color = if (isActive) accent.copy(alpha = 0.16f)
                                                else COUITheme.colorScheme.onSurface.copy(alpha = 0.06f),
                                                cornerRadius = 7.dp,
                                            )
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = formatLyricTimestamp(line.startMs),
                                            color = if (isActive) accent else COUITheme.colorScheme.onSurfaceSecondary,
                                            style = COUITheme.textStyles.body2.copy(fontSize = 11.sp),
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp),
                                    ) {
                                        Text(
                                            text = line.text,
                                            color = primaryColor,
                                            style = COUITheme.textStyles.body1.copy(
                                                fontSize = 15.5.sp,
                                                lineHeight = 22.sp,
                                            ),
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                                        )
                                        if (!line.translation.isNullOrBlank()) {
                                            Text(
                                                text = line.translation,
                                                color = if (isActive) accent.copy(alpha = 0.85f) else COUITheme.colorScheme.onSurfaceSecondary,
                                                style = COUITheme.textStyles.body2.copy(
                                                    fontSize = 13.sp,
                                                    lineHeight = 18.sp,
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatNowPlayingSource(rawSource: String): String = when (val s = rawSource.trim().lowercase()) {
    "" -> stringResource(R.string.now_playing_source_none)
    "player" -> stringResource(R.string.now_playing_source_player)
    "apple-music" -> "Apple Music"
    "better-lyrics", "binimum", "boidu" -> "Better Lyrics"
    "youtube-music" -> "YouTube Music"
    "ytmusic-lyricfind" -> "YT Music · LyricFind"
    "ytmusic-musixmatch" -> "YT Music · Musixmatch"
    "lrclib" -> "LRCLIB"
    "kugou", "kugou-krc" -> "KuGou"
    "qq-music" -> "QQ Music"
    "lyrics.ovh" -> "Lyrics.ovh"
    else -> when {
        s.startsWith("lyricsplus") -> "LyricsPlus"
        else -> rawSource
    }
}

@Composable
private fun AboutPage(
    modifier: Modifier,
    bottomClearance: Dp,
    version: String,
    canUseBackup: Boolean,
    onExport: () -> Unit,
    onImport: () -> Unit,
    openRepository: () -> Unit,
    updateResult: GitHubUpdates.Result,
    checkForUpdates: () -> Unit,
    openUpdateDialog: (GitHubUpdates.Result.Latest) -> Unit,
    openReleases: () -> Unit,
    copySupportGroup: () -> Unit,
    canExportDiagnostics: Boolean,
    onExportDiagnostics: () -> Unit,
) {
    SettingsList(modifier, bottomClearance) {
        SettingsPageTitle(R.string.tab_about)
        SettingsGroup(stringResource(R.string.section_app_info)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.app_name), color = COUITheme.colorScheme.onSurface)
                SettingSummary(stringResource(R.string.app_version, version))
                SettingSummary(stringResource(R.string.app_compatibility))
            }
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            AppLanguagePreference()
        }
        SettingsGroup(stringResource(R.string.section_support)) {
            val aboutContext = LocalContext.current
            BasicComponent(title = stringResource(R.string.open_repository), summary = GitHubUpdates.UPSTREAM_REPOSITORY, onClick = openRepository)
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            BasicComponent(
                title = stringResource(R.string.contributor_title),
                summary = stringResource(R.string.contributor_name),
                onClick = {
                    try {
                        aboutContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(GitHubUpdates.REPOSITORY_URL)))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(aboutContext, R.string.open_link_failed, Toast.LENGTH_SHORT).show()
                    }
                },
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            UpdatePreference(updateResult, checkForUpdates, openUpdateDialog, openReleases)
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            SupportGroupPreference(copySupportGroup)
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            TroubleshootingPreference(canExportDiagnostics, onExportDiagnostics)
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            BasicComponent(
                title = stringResource(R.string.diagnostics_export),
                summary = stringResource(R.string.diagnostics_export_hint),
                enabled = canExportDiagnostics,
                onClick = onExportDiagnostics,
            )
        }
        SettingsGroup(stringResource(R.string.section_backup)) {
            BasicComponent(
                title = stringResource(R.string.backup_export),
                summary = stringResource(R.string.backup_export_hint),
                enabled = canUseBackup,
                onClick = onExport,
            )
            HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
            BasicComponent(
                title = stringResource(R.string.backup_import),
                summary = stringResource(R.string.backup_import_hint),
                enabled = canUseBackup,
                onClick = onImport,
            )
        }
    }
}

@Composable
private fun TroubleshootingPreference(canExportDiagnostics: Boolean, onExportDiagnostics: () -> Unit) {
    val packageManager = LocalContext.current.packageManager
    var astraFlowInstalled by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val title = stringResource(R.string.troubleshoot)
    BasicComponent(title = title, onClick = {
        astraFlowInstalled = try {
            packageManager.getPackageInfo(ASTRAFLOW_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    })

    val installed = astraFlowInstalled ?: return
    val dark = isSystemInDarkTheme()
    val dismiss = { astraFlowInstalled = null }
    val dialogColors = CouiDialogDefaults.themeColors(dark)
    CouiDialog(
        onDismissRequest = dismiss,
        dark = dark,
        placement = CouiDialogPlacement.Center,
        title = title,
        message = if (installed) stringResource(R.string.troubleshoot_astraflow_installed)
            else stringResource(R.string.troubleshoot_send_log, SUPPORT_GROUP),
        colors = if (installed) dialogColors.copy(message = unavailableColor()) else dialogColors,
        dismissAction = if (installed) null else CouiDialogAction(stringResource(android.R.string.cancel), onClick = dismiss),
        confirmAction = CouiDialogAction(
            text = stringResource(if (installed) android.R.string.ok else R.string.diagnostics_export),
            enabled = installed || canExportDiagnostics,
            style = CouiDialogActionStyle.Primary,
            colors = CouiDialogDefaults.primaryActionColors(CouiTheme.colorSchemeFor(dark).accent),
            onClick = {
                dismiss()
                if (!installed) onExportDiagnostics()
            },
        ),
    )
}

@Composable
private fun SettingsTopBar(
    titleVisibility: () -> Float,
    showTitle: Boolean,
    showRestartReminder: Boolean,
    restartAction: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top))
            .padding(horizontal = 16.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().animateContentSize(tween(220), alignment = Alignment.TopCenter),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showRestartReminder) {
                    Text(
                        text = stringResource(R.string.restart_system_ui_recommended),
                        modifier = Modifier.weight(1f).padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
                        color = unavailableColor(),
                        style = COUITheme.textStyles.body2,
                    )
                    Spacer(Modifier.size(48.dp))
                }
            }
            if (!showRestartReminder) {
                Text(
                    text = stringResource(R.string.tab_tuning),
                    modifier = Modifier.graphicsLayer { alpha = titleVisibility() }
                        .then(if (showTitle) Modifier.semantics { heading() } else Modifier.clearAndSetSemantics {}),
                    color = COUITheme.colorScheme.onSurface,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        // animateContentSize clips its children; keep the COUI shadow outside it.
        Box(Modifier.align(Alignment.TopEnd).heightIn(min = 52.dp), contentAlignment = Alignment.CenterEnd) {
            restartAction()
        }
    }
}

@Composable
private fun SettingsPageTitle(@StringRes title: Int) {
    Text(
        text = stringResource(title),
        modifier = Modifier.semantics { heading() },
        color = COUITheme.colorScheme.onSurface,
        fontSize = 32.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun UpdatePreference(
    result: GitHubUpdates.Result,
    onCheck: () -> Unit,
    onOpenUpdateDialog: (GitHubUpdates.Result.Latest) -> Unit,
    onOpenReleases: () -> Unit,
) {
    val checking = result == GitHubUpdates.Result.Checking
    val newerRelease = (result as? GitHubUpdates.Result.Latest)?.takeIf { it.comparison == GitHubUpdates.Comparison.NEWER }
    val summary = when (result) {
        GitHubUpdates.Result.Idle -> null
        GitHubUpdates.Result.Checking -> stringResource(R.string.update_checking)
        GitHubUpdates.Result.NoRelease -> stringResource(R.string.update_no_release)
        GitHubUpdates.Result.Failed -> stringResource(R.string.update_check_failed)
        is GitHubUpdates.Result.Latest -> {
            val message = when (result.comparison) {
                GitHubUpdates.Comparison.NEWER -> R.string.update_available
                GitHubUpdates.Comparison.UP_TO_DATE -> R.string.update_up_to_date
                GitHubUpdates.Comparison.UNKNOWN -> R.string.update_latest_tag
            }
            stringResource(message, result.tag)
        }
    }
    BasicComponent(
        title = stringResource(R.string.update_title),
        summary = summary,
        endActions = {
            AboutActionButton(stringResource(R.string.check_updates), onCheck, enabled = !checking)
        },
    )
    if (newerRelease != null) {
        HorizontalDivider(Modifier.padding(horizontal = DividerDefaults.CardInset))
        ArrowPreference(
            title = stringResource(R.string.update_dialog_download),
            summary = newerRelease.tag,
            onClick = {
                if (!newerRelease.apkDownloadUrl.isNullOrBlank()) {
                    onOpenUpdateDialog(newerRelease)
                } else {
                    onOpenReleases()
                }
            },
        )
    }
}

@Composable
private fun SupportGroupPreference(onCopy: () -> Unit) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }
    BasicComponent(
        title = stringResource(R.string.support_group),
        summary = SUPPORT_GROUP,
        endActions = {
            CopySupportGroupButton(copied) {
                onCopy()
                copied = true
            }
        },
    )
}

@Composable
private fun CopySupportGroupButton(copied: Boolean, onClick: () -> Unit) {
    val normalColors = ButtonDefaults.textButtonColors()
    val success = installedColor()
    val background by animateColorAsState(
        targetValue = if (copied) lerp(normalColors.color, success, 0.16f) else normalColors.color,
        animationSpec = tween(220),
        label = "Copy button background",
    )
    val copyLabel = stringResource(R.string.copy_support_group)
    val copiedLabel = stringResource(R.string.support_group_copied)
    Button(
        onClick = onClick,
        minWidth = ButtonDefaults.MinWidthSmall,
        minHeight = ButtonDefaults.MinHeightSmall,
        cornerRadius = ButtonDefaults.CornerRadiusSmall,
        insideMargin = ButtonDefaults.InsideMarginSmall,
        colors = ButtonColors(background, normalColors.disabledColor, normalColors.textColor, normalColors.disabledTextColor),
    ) {
        AnimatedContent(
            targetState = copied,
            modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(if (copied) copiedLabel else copyLabel) },
            contentAlignment = Alignment.Center,
            transitionSpec = {
                (fadeIn(tween(140, delayMillis = 60)) togetherWith fadeOut(tween(90)))
                    .using(SizeTransform { _, _ -> tween(220) })
            },
            label = "Copy button label and size",
        ) { isCopied ->
            Text(
                text = if (isCopied) copiedLabel else copyLabel,
                color = if (isCopied) success else normalColors.textColor,
                style = COUITheme.textStyles.button.copy(fontSize = 14.sp),
            )
        }
    }
}

@Composable
private fun AboutActionButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    TextButton(
        text = label,
        onClick = onClick,
        enabled = enabled,
        minWidth = ButtonDefaults.MinWidthSmall,
        minHeight = ButtonDefaults.MinHeightSmall,
        cornerRadius = ButtonDefaults.CornerRadiusSmall,
        insideMargin = ButtonDefaults.InsideMarginSmall,
        textStyle = COUITheme.textStyles.button.copy(fontSize = 14.sp),
    )
}

@Composable
private fun RestartSystemUiButton(enabled: Boolean, onClick: () -> Unit) {
    val colors = COUITheme.colorScheme
    val haptic = rememberCouiHaptic()
    TopAppBarButton(
        onClick = {
            haptic(CouiHapticEffect.Strength)
            onClick()
        },
        enabled = enabled,
        style = CouiTopAppBarButtonDefaults.style(dark = isSystemInDarkTheme()),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_restart_rounded),
            contentDescription = stringResource(R.string.restart_system_ui),
            tint = if (enabled) colors.onSurface else colors.disabledOnSecondaryVariant,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
internal fun SettingsList(
    modifier: Modifier,
    bottomClearance: Dp,
    horizontalPadding: Dp = 16.dp,
    topPadding: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier.verticalScroll(rememberScrollState())
            .padding(start = horizontalPadding, end = horizontalPadding, top = topPadding, bottom = 12.dp + bottomClearance),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) { content() }
}

@Composable
internal fun SettingsGroup(title: String?, notice: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingSummary(title)
                if (notice != null) Text(notice, color = unavailableColor(), style = COUITheme.textStyles.body2)
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 24.dp,
            insideMargin = PaddingValues(0.dp),
            colors = CardDefaults.defaultColors(color = CouiPageDefaults.themeColors().card),
        ) { content() }
    }
}

@Composable
internal fun SettingSummary(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = COUITheme.colorScheme.onSurfaceVariantSummary, style = COUITheme.textStyles.body2)
}
