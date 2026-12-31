package shop.terramoor.github.io.systemui

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.service.notification.StatusBarNotification
import android.util.Log
import io.github.libxposed.api.XposedInterface.ExceptionMode
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import io.github.libxposed.api.error.XposedFrameworkError
import shop.terramoor.github.io.diagnostics.DiagnosticLog
import shop.terramoor.github.io.diagnostics.DiagnosticProvider
import shop.terramoor.github.io.diagnostics.diagnosticStack
import shop.terramoor.github.io.settings.CapsuleSettings
import shop.terramoor.github.io.settings.ColorOsCompat
import java.lang.reflect.Method

class TerraMoorModule : XposedModule() {
    private var targetProcess = false
    private var diagnostics: DiagnosticLog? = null

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        targetProcess = param.processName == NativeContract.SYSTEM_UI
        if (targetProcess) Log.i(TAG, "onModuleLoaded: SystemUI pid=${android.os.Process.myPid()}")
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!targetProcess) return
        if (!param.isFirstPackage || param.packageName != NativeContract.SYSTEM_UI) {
            Log.i(TAG, "onPackageReady filtered: first=${param.isFirstPackage}, systemUi=${param.packageName == NativeContract.SYSTEM_UI}")
            return
        }
        val hooks = ArrayList<HookHandle>()
        try {
            val journal = DiagnosticProvider.systemUiLog { moduleApplicationInfo.packageName }
            diagnostics = journal
            journal.note("onModuleLoaded reached, SystemUI pid=${android.os.Process.myPid()}; onPackageReady first=true; Xposed API $apiVersion")
            Log.i(TAG, "TerraMoor module entered SystemUI, pid=${android.os.Process.myPid()}")
            val host = NativeContract.Host(param.classLoader, ::optionalMissing)
            journal.note("Required host contract resolved: classes=${NativeContract.HOST},${host.mediaClassName}; cos16=${host.isSeedlingMediaMode}")
            val runtime = CapsuleRuntime(host, journal, moduleApplicationInfo.packageName,
                { getRemotePreferences(CapsuleSettings.GROUP) }, ::installPlugin)
            hooks += after(host.attach) { instance, _, _ -> runtime.hostChanged(instance) }
            journal.note("Required hook installed: ${host.attach.declaringClass.name}#${host.attach.name}")
            hooks += after(host.detach) { instance, _, _ -> runtime.hostDetached(instance) }
            journal.note("Required hook installed: ${host.detach.declaringClass.name}#${host.detach.name}")
            host.pluginAdded?.let { method -> installOptional(hooks, "Plugin-added hook") {
                after(method) { instance, _, _ -> runtime.hostChanged(instance) }
            } }
            host.pluginRemoved?.let { method -> installOptional(hooks, "Plugin-removed hook") {
                after(method) { instance, _, _ -> runtime.pluginRemoved(instance) }
            } }
            val publication = installMediaPublication(host, runtime, hooks)
            host.pauseTimeout?.let { timeout -> installOptional(hooks, "Media pause timeout hook") {
                hook(timeout.run).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val retained = try {
                        chain.thisObject?.let(runtime::retainPausedCapsule) == true
                    } catch (failure: Throwable) {
                        if (!isExpectedFailure(failure)) throw failure
                        report("Media pause timeout", failure)
                        false
                    }
                    if (retained) null else chain.proceed()
                }
            } }
            host.release?.let { method -> installOptional(hooks, "Media release hook") {
                after(method) { instance, _, _ -> runtime.mediaReleased(instance) }
            } }
            installOptional(hooks, "Lockscreen & AOD lyrics bridge hook") {
                val reentrant = ThreadLocal<Boolean>()
                val getStringMethod = android.media.MediaMetadata::class.java.getDeclaredMethod("getString", String::class.java)
                hook(getStringMethod).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (res != null && (res as? String)?.isNotBlank() == true) return@intercept res
                    if (chain.args.firstOrNull() != shop.terramoor.github.io.lyrics.LyricPayload.KEY) return@intercept res
                    if (reentrant.get() == true) return@intercept res
                    val metadata = chain.thisObject as? android.media.MediaMetadata ?: return@intercept res
                    reentrant.set(true)
                    try {
                        runtime.bridgeLyricInfo(metadata) ?: res
                    } finally {
                        reentrant.set(false)
                    }
                }
            }
            runtime.fluidCloudHooked = true
            if (!ColorOsCompat.isColorOs16) {
                // ColorOS 17: SystemUIPlugin checks BaseBundle.getBoolean("isLyricSupported") and
                // "immersiveFullBgEnable" and reads LRC lyrics via BaseBundle.getString("lyric")
                // in com.oplus.systemui.plugins.shared.data.media.parse.a
                installOptional(hooks, "COS17 BaseBundle isLyricSupported hook") {
                    val bundleCls = android.os.BaseBundle::class.java
                    val getBool1 = bundleCls.getDeclaredMethod("getBoolean", String::class.java)
                    val getBool2 = bundleCls.getDeclaredMethod("getBoolean", String::class.java, Boolean::class.javaPrimitiveType)
                    val getStr1 = bundleCls.getDeclaredMethod("getString", String::class.java)
                    val getStr2 = bundleCls.getDeclaredMethod("getString", String::class.java, String::class.java)
                    hooks += hook(getBool2).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val key = chain.args.firstOrNull() as? String
                        if ((key == "isLyricSupported" || key == "immersiveFullBgEnable") && runtime.isLockscreenBridgeEnabled()) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }
                    hooks += hook(getStr1).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        val key = chain.args.firstOrNull() as? String
                        if (key == "lyric" && (res as? String).isNullOrBlank() && runtime.isLockscreenBridgeEnabled()) {
                            runtime.currentCleanLrcForCos17() ?: res
                        } else {
                            res
                        }
                    }
                    hooks += hook(getStr2).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        val key = chain.args.firstOrNull() as? String
                        if (key == "lyric" && (res as? String).isNullOrBlank() && runtime.isLockscreenBridgeEnabled()) {
                            runtime.currentCleanLrcForCos17() ?: res
                        } else {
                            res
                        }
                    }
                    hook(getBool1).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val key = chain.args.firstOrNull() as? String
                        if ((key == "isLyricSupported" || key == "immersiveFullBgEnable") && runtime.isLockscreenBridgeEnabled()) {
                            true
                        } else {
                            chain.proceed()
                        }
                    }.also { runtime.lockscreenHooked = true }
                }
                // ColorOS 17: inject native "lyric" CustomAction into PlaybackState as fallback
                installOptional(hooks, "COS17 PlaybackState lyric action hook") {
                    val psCls = android.media.session.PlaybackState::class.java
                    val getCustomActions = psCls.getDeclaredMethod("getCustomActions")
                    hook(getCustomActions).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!runtime.isLockscreenBridgeEnabled()) return@intercept res
                        @Suppress("UNCHECKED_CAST")
                        val existing = (res as? List<android.media.session.PlaybackState.CustomAction>).orEmpty()
                        val hasLyric = existing.any {
                            val name = it.name?.toString().orEmpty()
                            val action = it.action.orEmpty()
                            name.equals("lyric", ignoreCase = true) || action.equals("lyric", ignoreCase = true)
                        }
                        if (hasLyric) return@intercept res
                        val lyricAction = android.media.session.PlaybackState.CustomAction.Builder(
                            "lyric",
                            "lyric",
                            android.R.drawable.ic_media_play,
                        ).build()
                        ArrayList<android.media.session.PlaybackState.CustomAction>(existing.size + 1).apply {
                            add(lyricAction)
                            addAll(existing)
                        }
                    }.also { runtime.lockscreenHooked = true }
                }
            }
            // Lockscreen & Notification media lyrics pipeline hook (ColorOS 16 only — on COS 17 this overwrites the song title)
            if (ColorOsCompat.isColorOs16) {
                installOptional(hooks, "Lockscreen loadLyricInBg hook") {
                    val mgrCls = param.classLoader.loadClass("com.android.systemui.media.controls.pipeline.OplusMediaDataManagerEx")
                    val lyricDataCls = param.classLoader.loadClass("com.android.systemui.media.controls.models.player.OplusMediaLyricData")
                    val loadMethod = mgrCls.getDeclaredMethod(
                        "loadLyricInBg",
                        String::class.java,
                        android.media.MediaMetadata::class.java,
                        String::class.java,
                        String::class.java,
                        String::class.java,
                        lyricDataCls,
                    )
                    hook(loadMethod).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        val original = chain.proceed()
                        val hasExistingLines = if (original != null) {
                            val lines = runCatching { lyricDataCls.getMethod("getLines").invoke(original) as? List<*> }.getOrNull()
                            !lines.isNullOrEmpty()
                        } else false
                        if (hasExistingLines) return@intercept original
                        val metadata = chain.args.getOrNull(1) as? android.media.MediaMetadata
                        val song = chain.args.getOrNull(2) as? String
                        val artist = chain.args.getOrNull(3) as? String
                        runtime.loadLockscreenLyricSync(param.classLoader, metadata, song, artist) ?: original
                    }.also { runtime.lockscreenHooked = true }
                }
                // AOD & Lockscreen display policy unlock hooks (ColorOS 16)
                installOptional(hooks, "AOD OplusMediaLyricData.isEnabled hook") {
                    val lyricDataCls = param.classLoader.loadClass("com.android.systemui.media.controls.models.player.OplusMediaLyricData")
                    val isEnabledMethod = lyricDataCls.getDeclaredMethod("isEnabled", Int::class.javaPrimitiveType)
                    hook(isEnabledMethod).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) true else chain.proceed()
                    }.also { runtime.aodHooked = true }
                }
                installOptional(hooks, "AOD Seedling LyricData.getEnabledAod hook") {
                    val seedlingLyricCls = param.classLoader.loadClass("com.oplus.systemui.seedlingservice.mediaControl.LyricData")
                    val getAod = seedlingLyricCls.getDeclaredMethod("getEnabledAod")
                    hook(getAod).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) true else chain.proceed()
                    }.also { runtime.aodHooked = true }
                }
            }
            // Unlock ColorOS 16 AOD media whitelist (Spotify-only restriction -> allow ALL music players)
            installOptional(hooks, "AOD all-player whitelist unlock") {
                val aodCls = param.classLoader.loadClass("com.oplusos.systemui.aod.mediapanel.AodMediaDataListener")
                val allowAllList = object : java.util.AbstractList<String>() {
                    override val size: Int get() = 1
                    override fun get(index: Int): String = "com.spotify.music"
                    override fun contains(element: String?): Boolean = true
                }
                for (fieldName in listOf("aodMediaWhiteList", "aodMediaWhiteListExp")) {
                    runCatching {
                        val f = aodCls.getDeclaredField(fieldName).apply { isAccessible = true }
                        f.set(null, allowAllList)
                    }
                }
                val getter = aodCls.getDeclaredMethod("access\$getAodMediaWhiteListExp\$cp")
                hook(getter).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (runtime.isAodWhitelistUnlocked()) allowAllList else chain.proceed()
                }.also {
                    runCatching {
                        val getterCn = aodCls.getDeclaredMethod("access\$getAodMediaWhiteList\$cp")
                        hooks += hook(getterCn).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                            if (runtime.isAodWhitelistUnlocked()) allowAllList else chain.proceed()
                        }
                    }
                    runtime.aodHooked = true
                }
            }
            installOptional(hooks, "AOD AodMediaLayout live lyrics overlay hook") {
                val layoutCls = param.classLoader.loadClass("com.oplus.systemui.aod.aodclock.off.media.AodMediaLayout")
                val ctor = layoutCls.getDeclaredConstructor(
                    android.content.Context::class.java,
                    android.util.AttributeSet::class.java,
                    Int::class.javaPrimitiveType,
                )
                val rootField = runCatching {
                    layoutCls.getDeclaredField("mRootView").apply { isAccessible = true }
                }.getOrNull()
                hook(ctor).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    val layout = chain.thisObject as? android.view.ViewGroup
                    if (layout != null) {
                        val nativeRoot = runCatching { rootField?.get(layout) as? android.view.View }.getOrNull()
                        runtime.bindAodMediaLayout(layout, nativeRoot)
                    }
                    res
                }.also {
                    runCatching {
                        val setVis = layoutCls.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
                        hooks += hook(setVis).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            val layout = chain.thisObject as? android.view.ViewGroup
                            val vis = chain.args.firstOrNull() as? Int
                            if (layout != null && vis == android.view.View.VISIBLE) {
                                val nativeRoot = runCatching { rootField?.get(layout) as? android.view.View }.getOrNull()
                                runtime.onAodMediaLayoutVisible(layout, nativeRoot)
                            }
                            res
                        }
                    }
                    runCatching {
                        val onMeta = layoutCls.getDeclaredMethod(
                            "onPrimaryMetadataOrStateChanged",
                            android.media.MediaMetadata::class.java,
                            Int::class.javaPrimitiveType,
                        )
                        hooks += hook(onMeta).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            val layout = chain.thisObject as? android.view.ViewGroup
                            if (layout != null) {
                                val nativeRoot = runCatching { rootField?.get(layout) as? android.view.View }.getOrNull()
                                runtime.onAodMediaLayoutVisible(layout, nativeRoot)
                            }
                            res
                        }
                    }
                    runtime.aodHooked = true
                }
            }
            installOptional(hooks, "AOD DozeService steady-doze anti-flicker hook") {
                val dozeCls = param.classLoader.loadClass("com.android.systemui.doze.DozeService")
                val setState = dozeCls.getMethod("setDozeScreenState", Int::class.javaPrimitiveType)
                hook(setState).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val state = chain.args.firstOrNull() as? Int
                    if (state == android.view.Display.STATE_DOZE_SUSPEND && runtime.shouldKeepAodDozeActive()) {
                        null
                    } else {
                        chain.proceed()
                    }
                }
            }
            installOptional(hooks, "AOD AodRootLayout visibility lifecycle hook") {
                val rootCls = param.classLoader.loadClass("com.oplus.systemui.aod.aodclock.off.AodRootLayout")
                val ctor = rootCls.getDeclaredConstructor(
                    android.content.Context::class.java,
                    android.util.AttributeSet::class.java,
                    Int::class.javaPrimitiveType,
                )
                hook(ctor).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    val v = chain.thisObject as? android.view.ViewGroup
                    if (v != null) {
                        var lastVisible = false
                        v.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                            val nowVisible = view.visibility == android.view.View.VISIBLE && view.isShown
                            if (nowVisible) {
                                lastVisible = true
                                runtime.onAodRootVisibilityChanged(true)
                            } else if (lastVisible) {
                                lastVisible = false
                                runtime.onAodRootVisibilityChanged(false)
                            }
                        }
                    }
                    res
                }
            }
            installOptional(hooks, "AOD AodMediaViewHolder live lyrics hook") {
                val vhCls = param.classLoader.loadClass("com.oplusos.systemui.aod.mediapanel.AodMediaViewHolder")
                val ctor = vhCls.declaredConstructors.firstOrNull { it.parameterCount == 2 }
                    ?: throw NativeContract.Mismatch("missing AodMediaViewHolder 2-arg ctor")
                val titleField = vhCls.getDeclaredField("titleText").apply { isAccessible = true }
                val artistField = vhCls.getDeclaredField("artistText").apply { isAccessible = true }
                val playerField = runCatching {
                    vhCls.getDeclaredField("player").apply { isAccessible = true }
                }.getOrNull()
                val containerField = runCatching {
                    vhCls.getDeclaredField("playerContainer").apply { isAccessible = true }
                }.getOrNull()
                val albumField = runCatching {
                    vhCls.getDeclaredField("albumView").apply { isAccessible = true }
                }.getOrNull()
                hook(ctor).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    val holder = chain.thisObject
                    if (holder != null) {
                        val titleTv = titleField.get(holder) as? android.widget.TextView
                        val artistTv = artistField.get(holder) as? android.widget.TextView
                        val playerVg = runCatching { playerField?.get(holder) as? android.view.ViewGroup }.getOrNull()
                        val containerV = runCatching { containerField?.get(holder) as? android.view.View }.getOrNull()
                        val albumIv = runCatching { albumField?.get(holder) as? android.widget.ImageView }.getOrNull()
                        runtime.bindAodMediaViews(playerVg, containerV, albumIv, titleTv, artistTv)
                    }
                    res
                }.also { runtime.aodHooked = true }
            }
            installOptional(hooks, "Lockscreen media card lyrics area hook") {
                val rowCls = param.classLoader.loadClass("com.oplus.systemui.statusbar.notification.customcard.OplusCustomRow")
                val onMeasureMethod = findMethodInHierarchy(
                    rowCls,
                    "onMeasure",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                ) ?: throw NativeContract.Mismatch("missing OplusCustomRow.onMeasure")
                val onLayoutMethod = findMethodInHierarchy(
                    rowCls,
                    "onLayout",
                    Boolean::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                )
                if (onLayoutMethod != null) {
                    hooks += after(onLayoutMethod) { instance, _, _ ->
                        if (rowCls.isInstance(instance)) {
                            (instance as? android.view.ViewGroup)?.let(runtime::onLockscreenMediaRowLayout)
                        }
                    }
                }
                after(onMeasureMethod) { instance, _, _ ->
                    if (rowCls.isInstance(instance)) {
                        (instance as? android.view.ViewGroup)?.let(runtime::onLockscreenMediaRowMeasured)
                    }
                }
            }
            installOptional(hooks, "Lockscreen Seedling LyricData.getEnabledNotification hook") {
                val seedlingLyricCls = param.classLoader.loadClass("com.oplus.systemui.seedlingservice.mediaControl.LyricData")
                val getNotif = seedlingLyricCls.getDeclaredMethod("getEnabledNotification")
                hook(getNotif).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    when {
                        !ColorOsCompat.isColorOs16 -> false
                        runtime.isLockscreenLyricAreaEnabled() -> false
                        runtime.isLockscreenBridgeEnabled() -> true
                        else -> chain.proceed()
                    }
                }
            }
            journal.note("Hook status: cos16=${ColorOsCompat.isColorOs16}, fluidCloud=${runtime.fluidCloudHooked}, lockscreen=${runtime.lockscreenHooked}, aod=${runtime.aodHooked}")
            journal.note("Required media publication hook installed: ${publication.declaringClass.name}#${publication.name}")
            Log.i(TAG, "SystemUI hooks ready")
            journal.note("SystemUI host hooks installed")
        } catch (failure: Throwable) {
            if (!isExpectedFailure(failure)) throw failure
            hooks.forEach { it.unhook() }
            report("Host contract", failure)
        }
    }

    private fun installMediaPublication(host: NativeContract.Host, runtime: CapsuleRuntime,
                                        hooks: MutableList<HookHandle>): Method {
        if (host.isSeedlingMediaMode) {
            val loaded = host.cos16MediaLoaded ?: throw NativeContract.Mismatch("missing ColorOS 16 onMediaDataLoaded")
            hooks += after(loaded) { instance, _, _ -> runtime.mediaChanged(instance, true, null) }
            host.cos16MediaRemoved?.let { removed ->
                installOptional(hooks, "ColorOS 16 onMediaDataRemoved hook") {
                    after(removed) { instance, _, _ -> runtime.mediaChanged(instance, true, null) }
                }
            }
            host.cos16UpdateSeedlings?.let { updated ->
                installOptional(hooks, "ColorOS 16 updateSeedlings hook") {
                    after(updated) { instance, _, _ -> runtime.mediaChanged(instance, true, null) }
                }
            }
            return loaded
        }
        host.send?.let { send ->
            try {
                hooks += after(send) { instance, _, result -> runtime.mediaChanged(instance, result == true, null) }
                return send
            } catch (failure: Throwable) {
                if (!isExpectedFailure(failure)) throw failure
                report("Primary media publication hook", failure)
            }
        }
        val dispatch = host.dispatchMethod()
        hooks += after(dispatch) { instance, args, result ->
            if (result == true) {
                if (args.firstOrNull() == "cancelLiveAlert") runtime.mediaReleased(instance)
                else (args.getOrNull(1) as? StatusBarNotification)?.let { runtime.mediaChanged(instance, true, it) }
            }
        }
        return dispatch
    }

    private fun installPlugin(plugin: NativeContract.Plugin, runtime: CapsuleRuntime): List<HookHandle> {
        val hooks = ArrayList<HookHandle>()
        try {
            hooks += after(plugin.draw) { receiver, args, _ ->
                (args.firstOrNull() as? Canvas)?.let { runtime.draw(receiver, it) }
            }
            diagnostics?.note("Required plugin hook installed: ${plugin.draw.declaringClass.name}#${plugin.draw.name}")
            plugin.measure?.let { method -> installOptional(hooks, "Capsule measure width hook") {
                before(method, "Capsule measure width") { receiver, _ ->
                    runtime.prepareCapsuleMeasure(receiver)
                }
            } }
            plugin.widthChange?.let { method -> installOptional(hooks, "Capsule width handoff hook") {
                after(method) { receiver, args, _ ->
                    if (args.firstOrNull() == true) runtime.nativeWidthAnimationStarted(receiver)
                }.also { runtime.viewportHookInstalled() }
            } }
            plugin.closeAnimation?.let { installMediaClose(hooks, it, runtime) }
            plugin.mediaCardScene?.let { installMediaCardScene(hooks, it, runtime) }
            plugin.animation?.let { animation -> installOptional(hooks, "Content animation hook") {
                hook(animation.contentFrame).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                    val restore = try {
                        chain.thisObject?.let(runtime::stabilizeMediaContentFrame)
                    } catch (failure: Throwable) {
                        if (!isExpectedFailure(failure)) throw failure
                        report("Media content layout", failure)
                        null
                    }
                    try {
                        chain.proceed()
                    } finally {
                        restore?.invoke()
                    }
                }
            } }
            plugin.contentChanged?.let { method -> installOptional(hooks, "Early content update hook") {
                after(method) { receiver, _, _ -> runtime.contentChanged(receiver) }
            } }
            plugin.layout?.let { method -> installOptional(hooks, "Plugin layout hook") {
                after(method) { receiver, _, _ -> runtime.containerLaidOut(receiver) }
            } }
            if (!ColorOsCompat.isColorOs16) {
                installOptional(hooks, "COS17 MPSectionViewModel lyricUiMode=false hook") {
                    val pluginLoader = plugin.draw.declaringClass.classLoader
                        ?: throw NativeContract.Mismatch("missing plugin classLoader")
                    val cls = pluginLoader.loadClass(
                        "com.oplus.systemui.plugins.shared.template.section.media.MPSectionViewModel\$lyricUiMode\$1"
                    )
                    val invokeSuspend = cls.getDeclaredMethod("invokeSuspend", Any::class.java)
                    hook(invokeSuspend).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) java.lang.Boolean.FALSE else chain.proceed()
                    }
                }
                installOptional(hooks, "COS17 TextView.setText title-lyric guard") {
                    val setText = android.widget.TextView::class.java.getDeclaredMethod(
                        "setText",
                        CharSequence::class.java,
                    )
                    hook(setText).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) {
                            val tv = chain.thisObject as? android.widget.TextView
                            val s = chain.args.firstOrNull()?.toString()?.trim()
                            if (tv != null && !s.isNullOrEmpty()) {
                                if (tv.id != android.view.View.NO_ID) {
                                    val title = runtime.currentSongTitleForCos17()
                                    val artist = runtime.currentArtistForCos17()
                                    val name = runCatching { tv.resources.getResourceEntryName(tv.id) }.getOrNull() ?: ""
                                    if (!title.isNullOrBlank() && s != title && runtime.isLyricLineForCos17(s)) {
                                        if (name.contains("title", ignoreCase = true) ||
                                            name.contains("song", ignoreCase = true) ||
                                            name.contains("name", ignoreCase = true)
                                        ) {
                                            return@intercept chain.proceed(arrayOf(title))
                                        }
                                    }
                                    if (!title.isNullOrBlank() && !artist.isNullOrBlank() && s != artist &&
                                        s.startsWith(title) && s.contains(artist) &&
                                        !name.contains("title", ignoreCase = true) &&
                                        !name.contains("song", ignoreCase = true)
                                    ) {
                                        return@intercept chain.proceed(arrayOf(artist))
                                    }
                                }
                                if (runtime.isLyricLineForCos17(s)) {
                                    val gravity = runtime.cos17LockscreenGravity()
                                    if (gravity != null) {
                                        tv.gravity = gravity
                                    }
                                    if (s.endsWith(")")) {
                                        val raw = chain.args.firstOrNull() as? CharSequence
                                        val rawStr = raw?.toString()
                                        val rawOpenIdx = rawStr?.lastIndexOf(" (") ?: -1
                                        if (raw != null && rawStr != null && rawOpenIdx > 0) {
                                            val spannable = android.text.SpannableStringBuilder(raw)
                                            val scale = runtime.lockscreenSecondRowScaleFactor()
                                            android.util.Log.i("TerraMoor", "cos17 lockscreen lyric: scale=$scale newline=${runtime.isLockscreenSecondRowNewline()}")
                                            val spanStart = if (runtime.isLockscreenSecondRowNewline()) {
                                                tv.isSingleLine = false
                                                if (tv.maxLines == 1) tv.maxLines = 4
                                                spannable.replace(rawOpenIdx, rawOpenIdx + 2, "\n")
                                                if (spannable.endsWith(")")) {
                                                    spannable.delete(spannable.length - 1, spannable.length)
                                                }
                                                rawOpenIdx + 1
                                            } else {
                                                rawOpenIdx
                                            }
                                            spannable.getSpans(spanStart, spannable.length, android.text.style.MetricAffectingSpan::class.java)
                                                ?.forEach { spannable.removeSpan(it) }
                                            spannable.setSpan(
                                                android.text.style.RelativeSizeSpan(scale),
                                                spanStart,
                                                spannable.length,
                                                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                                            )
                                            return@intercept chain.proceed(arrayOf(spannable))
                                        }
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                }
                installOptional(hooks, "COS17 MPSectionViewModel canUpdateLyric=false hook") {
                    val pluginLoader = plugin.draw.declaringClass.classLoader
                        ?: throw NativeContract.Mismatch("missing plugin classLoader")
                    val cls = pluginLoader.loadClass(
                        "com.oplus.systemui.plugins.shared.template.section.media.MPSectionViewModel\$canUpdateLyric\$1"
                    )
                    val invokeSuspend = cls.getDeclaredMethod("invokeSuspend", Any::class.java)
                    hook(invokeSuspend).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) java.lang.Boolean.FALSE else chain.proceed()
                    }
                }
                installOptional(hooks, "COS17 TextView.setText title-lyric guard") {
                    val setText = android.widget.TextView::class.java.getDeclaredMethod(
                        "setText",
                        CharSequence::class.java,
                    )
                    hook(setText).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (runtime.isLockscreenBridgeEnabled()) {
                            val tv = chain.thisObject as? android.widget.TextView
                            val s = chain.args.firstOrNull()?.toString()?.trim()
                            if (tv != null && !s.isNullOrEmpty()) {
                                if (tv.id != android.view.View.NO_ID) {
                                    val title = runtime.currentSongTitleForCos17()
                                    val artist = runtime.currentArtistForCos17()
                                    val name = runCatching { tv.resources.getResourceEntryName(tv.id) }.getOrNull() ?: ""
                                    if (!title.isNullOrBlank() && s != title && runtime.isLyricLineForCos17(s)) {
                                        if (name.contains("title", ignoreCase = true) ||
                                            name.contains("song", ignoreCase = true) ||
                                            name.contains("name", ignoreCase = true)
                                        ) {
                                            return@intercept chain.proceed(arrayOf(title))
                                        }
                                    }
                                    if (!title.isNullOrBlank() && !artist.isNullOrBlank() && s != artist &&
                                        s.startsWith(title) && s.contains(artist) &&
                                        !name.contains("title", ignoreCase = true) &&
                                        !name.contains("song", ignoreCase = true)
                                    ) {
                                        return@intercept chain.proceed(arrayOf(artist))
                                    }
                                }
                                if (runtime.isLyricLineForCos17(s)) {
                                    val gravity = runtime.cos17LockscreenGravity()
                                    if (gravity != null) {
                                        tv.gravity = gravity
                                    }
                                    if (s.endsWith(")")) {
                                        val raw = chain.args.firstOrNull() as? CharSequence
                                        val rawStr = raw?.toString()
                                        val rawOpenIdx = rawStr?.lastIndexOf(" (") ?: -1
                                        if (raw != null && rawStr != null && rawOpenIdx > 0) {
                                            val spannable = android.text.SpannableStringBuilder(raw)
                                            val scale = runtime.lockscreenSecondRowScaleFactor()
                                            android.util.Log.i("TerraMoor", "cos17 lockscreen lyric: scale=$scale newline=${runtime.isLockscreenSecondRowNewline()}")
                                            val spanStart = if (runtime.isLockscreenSecondRowNewline()) {
                                                tv.isSingleLine = false
                                                if (tv.maxLines == 1) tv.maxLines = 4
                                                spannable.replace(rawOpenIdx, rawOpenIdx + 2, "\n")
                                                if (spannable.endsWith(")")) {
                                                    spannable.delete(spannable.length - 1, spannable.length)
                                                }
                                                rawOpenIdx + 1
                                            } else {
                                                rawOpenIdx
                                            }
                                            spannable.getSpans(spanStart, spannable.length, android.text.style.MetricAffectingSpan::class.java)
                                                ?.forEach { spannable.removeSpan(it) }
                                            spannable.setSpan(
                                                android.text.style.RelativeSizeSpan(scale),
                                                spanStart,
                                                spannable.length,
                                                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                                            )
                                            return@intercept chain.proceed(arrayOf(spannable))
                                        }
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                }
                installOptional(hooks, "COS17 LyricsRecyclerView keepScreenOn hook") {
                    val pluginLoader = plugin.draw.declaringClass.classLoader
                        ?: throw NativeContract.Mismatch("missing plugin classLoader")
                    val rvCls = pluginLoader.loadClass(
                        "com.oplus.systemui.plugins.shared.template.component.media.view.LyricsRecyclerView"
                    )
                    val onDraw = findMethodInHierarchy(rvCls, "onDraw", Canvas::class.java)
                        ?: throw NativeContract.Mismatch("missing LyricsRecyclerView.onDraw")
                    val onDetach = findMethodInHierarchy(rvCls, "onDetachedFromWindow")
                    var wakeLock: android.os.PowerManager.WakeLock? = null
                    var activeView: android.view.View? = null
                    val handler = android.os.Handler(android.os.Looper.getMainLooper())
                    val userActivityMethod = runCatching {
                        android.os.PowerManager::class.java.getMethod(
                            "userActivity",
                            Long::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                            Int::class.javaPrimitiveType,
                        )
                    }.getOrNull()
                    val visRect = android.graphics.Rect()
                    val immersiveLyricVis = java.util.concurrent.atomic.AtomicBoolean(true)
                    fun isLyricsScreenVisible(v: android.view.View?): Boolean {
                        if (!immersiveLyricVis.get()) return false
                        if (v == null || !v.isAttachedToWindow || !v.isShown || v.alpha <= 0.05f) return false
                        if (v.width <= 0 || v.height <= 0 || v.scaleX <= 0.1f || v.scaleY <= 0.1f) return false
                        var p: android.view.ViewParent? = v.parent
                        while (p is android.view.View) {
                            if (p.alpha <= 0.05f || p.visibility != android.view.View.VISIBLE || p.scaleX <= 0.1f || p.scaleY <= 0.1f) return false
                            p = p.parent
                        }
                        if (!runtime.isKeepLockscreenOnInLyricsEnabled() || !runtime.isActivelyPlaying()) return false
                        val minH = (v.resources.displayMetrics.heightPixels / 3).coerceAtLeast(500)
                        return v.getGlobalVisibleRect(visRect) && visRect.height() > minH
                    }
                    val heartbeat = object : Runnable {
                        override fun run() {
                            val v = activeView
                            if (isLyricsScreenVisible(v)) {
                                v?.keepScreenOn = true
                                runCatching { wakeLock?.acquire(15_000L) }
                                runCatching {
                                    val pm = v!!.context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                                    if (pm != null && userActivityMethod != null) {
                                        userActivityMethod.invoke(pm, android.os.SystemClock.uptimeMillis(), 0, 0)
                                    }
                                }
                                handler.postDelayed(this, 1_000L)
                            } else {
                                v?.keepScreenOn = false
                                runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
                                activeView = null
                            }
                        }
                    }
                    if (onDetach != null) {
                        hooks += after(onDetach) { receiver, _, _ ->
                            (receiver as? android.view.View)?.keepScreenOn = false
                            activeView = null
                            handler.removeCallbacks(heartbeat)
                            runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
                        }
                    }
                    runCatching {
                        val lr0Cls = pluginLoader.loadClass("com.oplus.systemui.plugins.r8.lr0")
                        val lr0Invoke = lr0Cls.getDeclaredMethod("invoke", Any::class.java)
                        hooks += after(lr0Invoke) { _, args, _ ->
                            val vis = args.firstOrNull() as? Boolean ?: return@after
                            immersiveLyricVis.set(vis)
                            if (!vis) {
                                activeView = null
                                handler.removeCallbacks(heartbeat)
                                runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
                            }
                        }
                    }
                    after(onDraw) { receiver, _, _ ->
                        val v = receiver as? android.view.View ?: return@after
                        val want = isLyricsScreenVisible(v)
                        if (v.keepScreenOn != want) v.keepScreenOn = want
                        if (want) {
                            if (wakeLock == null) {
                                val pm = v.context.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                                @Suppress("DEPRECATION")
                                wakeLock = pm?.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "ColorLyric:LockscreenLyrics")
                                    ?.apply { setReferenceCounted(false) }
                            }
                            if (activeView !== v) {
                                activeView = v
                                handler.removeCallbacks(heartbeat)
                                handler.post(heartbeat)
                            }
                        } else {
                            activeView = null
                            handler.removeCallbacks(heartbeat)
                            if (wakeLock?.isHeld == true) runCatching { wakeLock?.release() }
                        }
                    }
                }
            }
            return hooks
        } catch (failure: Throwable) {
            hooks.forEach { it.unhook() }
            throw failure
        }
    }

    private fun installMediaCardScene(hooks: MutableList<HookHandle>, scene: NativeContract.Plugin.MediaCardScene,
                                      runtime: CapsuleRuntime) {
        val installed = mutableListOf<HookHandle>()
        try {
            installed += before(scene.begin, "Media card viewport begin") { receiver, args ->
                val name = (args.firstOrNull() as? Enum<*>)?.name ?: return@before
                scene.container(receiver)?.let { runtime.beginMediaCardScene(it, name) }
            }
            installed += before(scene.end, "Media card viewport end") { receiver, _ ->
                scene.container(receiver)?.let(runtime::endMediaCardScene)
            }
            hooks += installed
            diagnostics?.note("Optional media card viewport handoff hooks installed")
        } catch (failure: Throwable) {
            installed.forEach { it.unhook() }
            if (!isExpectedFailure(failure)) throw failure
            report("Optional media card viewport handoff hooks", failure)
        }
    }

    private fun installMediaClose(hooks: MutableList<HookHandle>, contract: NativeContract.Plugin.CloseAnimation,
                                  runtime: CapsuleRuntime) {
        val building = ThreadLocal<NativeContract.Plugin.CloseAnimation.Shape>()
        var geometryHook: HookHandle? = null
        try {
            geometryHook = after(contract.buildGeometry) { helper, _, result ->
                val shape = building.get()?.takeIf { it.helper === helper } ?: return@after
                (result as? ValueAnimator)?.let { runtime.anchorMediaClose(shape, it) }
            }
            hooks += hook(contract.build).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
                val previous = building.get()
                val shape = try {
                    chain.thisObject?.let(contract::shape)
                } catch (failure: Throwable) {
                    if (!isExpectedFailure(failure)) throw failure
                    report("Media close geometry", failure)
                    null
                }
                building.set(shape)
                try {
                    chain.proceed()
                } finally {
                    if (previous == null) building.remove() else building.set(previous)
                }
            }
            hooks += geometryHook
            diagnostics?.note("Optional media close geometry hooks installed")
        } catch (failure: Throwable) {
            geometryHook?.unhook()
            if (!isExpectedFailure(failure)) throw failure
            report("Optional media close geometry hooks", failure)
        }
    }

    private fun findMethodInHierarchy(cls: Class<*>, name: String, vararg params: Class<*>?): Method? {
        var cur: Class<*>? = cls
        val resolvedParams = params.filterNotNull().toTypedArray()
        while (cur != null) {
            runCatching { return cur.getDeclaredMethod(name, *resolvedParams) }
            cur = cur.superclass
        }
        return null
    }

    private inline fun installOptional(hooks: MutableList<HookHandle>, feature: String, install: () -> HookHandle) {
        try {
            hooks += install()
            diagnostics?.note("Optional $feature installed")
        } catch (failure: Throwable) {
            if (!isExpectedFailure(failure)) throw failure
            report("Optional $feature", failure)
        }
    }

    private fun optionalMissing(feature: String, failure: NativeContract.Mismatch) = report("Optional $feature", failure)

    private fun report(step: String, failure: Throwable) {
        reportFailure(step, failure)
        diagnostics?.failure(step, failure)
    }

    private fun before(method: Method, step: String, action: (Any, List<Any?>) -> Unit): HookHandle =
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
            try {
                chain.thisObject?.let { action(it, chain.args) }
            } catch (failure: Throwable) {
                if (!isExpectedFailure(failure)) throw failure
                report(step, failure)
            }
            chain.proceed()
        }

    private fun after(method: Method, action: (Any, List<Any?>, Any?) -> Unit): HookHandle =
        hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept { chain ->
            val result = chain.proceed()
            try {
                chain.thisObject?.let { action(it, chain.args, result) }
            } catch (failure: Throwable) {
                if (!isExpectedFailure(failure)) throw failure
                report(method.name, failure)
            }
            result
        }
}

internal const val TAG = "TerraMoor"

internal fun isExpectedFailure(failure: Throwable): Boolean =
    failure is Exception || failure is LinkageError || failure is XposedFrameworkError

internal fun reportFailure(step: String, failure: Throwable) {
    diagnosticStack(step, failure).forEach { Log.w(TAG, it) }
}
