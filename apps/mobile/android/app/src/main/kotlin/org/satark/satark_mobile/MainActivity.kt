package org.satark.satark_mobile

import android.app.AppOpsManager
import android.app.role.RoleManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.os.Build
import android.os.Process
import android.provider.Settings
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private val inbox = RecordingInbox(this)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        inbox.accept(intent)
    }

    private val channelName = "org.satark.mobile/permissions"

    private val debugPrefs get() = getSharedPreferences("signal_debug", MODE_PRIVATE)
    private var notificationRequest: MethodChannel.Result? = null

    private val setupPrefs get() = getSharedPreferences("android_setup", MODE_PRIVATE)
    private var setup: MethodChannel.Result? = null
    private val settingsQueue = java.util.ArrayDeque<Pair<String,Intent>>()

    private fun setupAccess(result: MethodChannel.Result) {
        if (setup != null) return result.success(false)
        setup = result
        setupPrefs.edit().putBoolean("setupOffered", true).apply()
        val runtime = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            add(Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.READ_PHONE_STATE)
            add(Manifest.permission.RECORD_AUDIO)
        }.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        settingsQueue.add("notificationAccess" to Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        settingsQueue.add("usageAccess" to Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        settingsQueue.add("overlay" to Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:$packageName")))
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING))
                settingsQueue.add("callScreening" to roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        }
        if (runtime.isEmpty()) nextSetting() else requestPermissions(runtime.toTypedArray(), 709)
    }

    private fun nextSetting() {
        while (settingsQueue.isNotEmpty()) {
            val (key, intent) = settingsQueue.removeFirst()
            if (permissionStatus()[key] != true &&
                runCatching { startActivityForResult(intent, 710) }.isSuccess) return
        }
        setup?.success(true)
        setup = null
    }

    private var contactsRequest: MethodChannel.Result? = null

    private val recorder = ClipService.recorder
    private var micRequest: MethodChannel.Result? = null
    private var fileRequest: MethodChannel.Result? = null

    private var stopState: (() -> Unit)? = null
    private var phoneRequest: MethodChannel.Result? = null

    private fun clearClipControls() {
        stopService(Intent(this,ClipService::class.java))
        ReviewShortcut.stopClip = null
        stopState?.invoke()
        stopState = null
    }

    override fun onDestroy() {
        clearClipControls()
        recorder.discard()
        inbox.destroy()
        super.onDestroy()
    }

    @Deprecated("Activity result callback")
    override fun onActivityResult(code: Int, status: Int, data: Intent?) {
        super.onActivityResult(code, status, data)
        if (code == 710) return nextSetting()
        if (code == 708) {
            inbox.folder.picked(if (status==RESULT_OK) data?.data else null)
            return
        }
        if (code == 707) {
            inbox.picked(if (status==RESULT_OK) data?.data else null)
            return
        }
        if (code != 705) return
        val result = fileRequest ?: return
        fileRequest = null
        val uri = data?.data
        if (status != RESULT_OK || uri == null || uri.scheme != "content") {
            result.success(null)
            return
        }
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)!!.use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val block = ByteArray(8192)
                    while (true) {
                        val count = stream.read(block)
                        if (count < 0) break
                        require(out.size() + count <= 5500000)
                        out.write(block,0,count)
                    }
                    out.toByteArray()
                }
                val audio = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                runOnUiThread { result.success(audio) }
            } catch (_: Exception) {
                runOnUiThread { result.error("file","Choose a WAV or M4A under 5.5 MB.",null) }
            }
        }.start()
    }

    private fun stopMonitoring() {
        debugPrefs.edit().putBoolean("monitoring", false).apply()
        CloudReview.clear()
        ChatInvite.clear()
        SignalDelivery.clear()
        CallActivity.clear()
        CallCheckService.cancel(this)
        stopService(Intent(this, SatarkMonitoringService::class.java))
    }

    private fun forgetPairing() {
        CallDiagnostics.clear()
        stopMonitoring()
        inbox.folder.forget()
        DeviceCredentialStore.clear(this)
        debugPrefs.edit().clear().apply()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 709) return nextSetting()
        if (requestCode == 706) {
            phoneRequest?.success(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            phoneRequest = null
        }
        if (requestCode == 704) {
            micRequest?.success(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            micRequest = null
        }
        if (requestCode == 703) {
            contactsRequest?.success(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            contactsRequest = null
        }
        if (requestCode == 702) {
            notificationRequest?.success(grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            notificationRequest = null
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        inbox.accept(intent)
        inbox.bind(MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "org.satark.mobile/recordings"))
        val channel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName)
        channel.setMethodCallHandler { call, result ->
                when (call.method) {
                    "chatProbe" -> {
                        if (Build.VERSION.SDK_INT < 34) {
                            result.error("version","The screen test requires Android 14 or newer.",null)
                        } else {
                            runCatching { startActivity(Intent().setClassName(this,"$packageName.ChatProbeActivity")) }
                                .onSuccess { result.success(true) }
                                .onFailure { result.error("unavailable","Screen test unavailable in this build.",null) }
                        }
                    }
                    "callWarning" -> {
                        SignalDelivery.reviewedCall(this,call.argument<String>("callId"),call.argument<String>("signalId"))
                        SignalDelivery.warn(this,call.argument<String>("reason") ?: "Review this call before paying.",call.argument<String>("signalId"))
                        result.success(true)
                    }
                    "warningLanguage" -> {
                        val code=call.argument<String>("code")
                        if (code !in Advice.languages) result.error("language","Unknown language",null)
                        else {
                            getSharedPreferences("warning_settings",0).edit().putString("language",code).apply()
                            result.success(true)
                        }
                    }
                    "chatShortcut", "shield", "shieldText", "paymentBanner" -> {
                        val enabled = call.argument<Boolean>("enabled") == true
                        debugPrefs.edit().putBoolean(call.method,enabled).apply()
                        if (!enabled && call.method == "chatShortcut") ChatInvite.dismiss()
                        if (!enabled && call.method == "paymentBanner") PaymentBanner.clear()
                        if (!enabled && call.method == "shield") PostCallShield.clear()
                        result.success(true)
                    }
                    "overlaySettings" -> {
                        val settings = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            android.net.Uri.parse("package:$packageName"))
                        runCatching { startActivity(settings) }
                            .onSuccess { result.success(true) }
                            .onFailure { result.error("overlay","Open Display over other apps in Settings.",null) }
                    }
                    "callChecks" -> {
                        val enabled = call.argument<Boolean>("enabled") == true
                        debugPrefs.edit().putBoolean("callChecks",enabled).apply()
                        if (!enabled) CallCheckService.cancel(this)
                        result.success(true)
                    }
                    "cloudReview" -> {
                        CloudReview.clear()
                        debugPrefs.edit().putBoolean("cloudReview",call.argument<Boolean>("enabled") == true).apply()
                        result.success(true)
                    }
                    "requestMic" -> {
                        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) result.success(true)
                        else {
                            micRequest = result
                            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO),704)
                        }
                    }
                    "shortcutSettings" -> openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS, result)
                    "phonePermission" -> {
                        if (Build.VERSION.SDK_INT < 31) result.success(false)
                        else if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) result.success(true)
                        else {
                            phoneRequest = result
                            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE),706)
                        }
                    }
                    "recordClip" -> {
                        try {
                            check(!CallCheckService.busy)
                            val service = Intent(this,ClipService::class.java)
                            if (Build.VERSION.SDK_INT >= 26) startForegroundService(service) else startService(service)
                            recorder.start()
                            ReviewShortcut.stopClip = { channel.invokeMethod("stopFromShortcut",null) }
                            if (Build.VERSION.SDK_INT >= 31 && checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                                var active = false
                                val state = CellularState(this) {
                                    channel.invokeMethod("cellState",it)
                                    if (it == "Cellular call active") active = true
                                    if (active && it == "Cellular line idle") ReviewShortcut.stopClip?.invoke()
                                }
                                runCatching { state.start(); stopState = { state.stop() } }
                            }
                            result.success(true)
                        }
                        catch (_: Exception) { clearClipControls(); result.error("mic","Microphone unavailable.",null) }
                    }
                    "takeClip" -> {
                        clearClipControls()
                        try { result.success(recorder.take()) }
                        catch (_: Exception) { result.error("mic","No usable audio. Try a longer clip.",null) }
                    }
                    "discardClip" -> { clearClipControls(); recorder.discard(); result.success(true) }
                    "pickClip" -> {
                        fileRequest = result
                        @Suppress("DEPRECATION")
                        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "audio/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        },705)
                    }
                    "setupAccess" -> setupAccess(result)
                    "skipSetup" -> result.success(setupPrefs.edit().putBoolean("setupOffered", true).commit())
                    "permissionStatus" -> result.success(permissionStatus() + Advice.languages.associate {
                        "language_$it" to (warningCode()==it)
                    })
                    "callPreview" -> {
                        val id = call.argument<String>("deviceId")
                        val paired = id != null && id == debugPrefs.getString("deviceId", null)
                        result.success(if (paired && CallDiagnostics.enabled(this)) CallDiagnostics.read() else null)
                    }
                    "clearCallPreview" -> { CallDiagnostics.clear(); result.success(true) }
                    "debugSnapshot" -> result.success(debugSnapshot())
                    "storeDeviceCredential" -> {
                        val origin = call.argument<String>("origin")
                        val token = call.argument<String>("token")
                        if (origin.isNullOrBlank() || token.isNullOrBlank()) {
                            result.error("invalid_args", "Missing device credential", null)
                        } else {
                            forgetPairing()
                            debugPrefs.edit().putString("owner", call.argument<String>("owner"))
                                .putString("origin", origin).putString("deviceId", call.argument<String>("id")).apply()
                            DeviceCredentialStore.put(this, origin, token)
                            result.success(true)
                        }
                    }
                    "restorePairing" -> {
                        val matches = debugPrefs.getString("owner", null) == call.argument<String>("owner") &&
                            debugPrefs.getString("origin", null) == call.argument<String>("origin")
                        if (!matches) forgetPairing()
                        result.success(debugPrefs.getString("deviceId", null))
                    }
                    "forgetPairing" -> { forgetPairing(); result.success(true) }
                    "startMonitoring" -> startMonitoring(result)
                    "setSpokenWarnings" -> {
                        getSharedPreferences("signal_debug", MODE_PRIVATE).edit()
                            .putBoolean("spoken_warnings", call.argument<Boolean>("enabled") == true).apply()
                        result.success(true)
                    }
                    "stopMonitoring" -> {
                        stopMonitoring()
                        result.success(true)
                    }
                    "requestNotificationPermission" -> {
                        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            notificationRequest = result
                            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 702)
                        } else result.success(true)
                    }
                    "requestContacts" -> {
                        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                            result.success(true)
                        } else if (contactsRequest == null) {
                            contactsRequest = result
                            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 703)
                        } else result.success(false)
                    }
                    "openUsageSettings" -> openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS, result)
                    "openNotificationSettings" -> openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, result)
                    "requestCallScreeningRole" -> requestCallScreeningRole(result)
                    else -> result.notImplemented()
                }
            }
    }

    override fun onResume() {
        super.onResume()
        // An APK update can stop usage polling while the citizen's monitoring opt-in remains set.
        if (!debugPrefs.getBoolean("monitoring",false) || SatarkMonitoringService.running) return
        val allowed = permissionStatus()
        val paired = runCatching { DeviceCredentialStore.get(this) != null }.getOrDefault(false)
        val notifications = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (shouldResumeMonitoring(debugPrefs.getBoolean("monitoring",false),SatarkMonitoringService.running,
                paired,notifications,allowed["usageAccess"]==true || allowed["notificationAccess"]==true)) {
            runCatching { launchMonitor() }.onFailure { stopMonitoring() }
        } else stopMonitoring()
    }

    private fun launchMonitor() {
        val intent = Intent(this, SatarkMonitoringService::class.java)
            .setAction(SatarkMonitoringService.ACTION_START)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
    }

    private fun startMonitoring(result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            result.error("notification_permission", "Allow notifications first", null)
            return
        }
        val usageAllowed = (permissionStatus()["usageAccess"] == true)
        val notificationAllowed = (permissionStatus()["notificationAccess"] == true)
        if (!usageAllowed && !notificationAllowed) {
            result.error("signal_permission", "Allow app usage or notification access first", null)
            return
        }
        if (DeviceCredentialStore.get(this) == null) {
            result.error("unpaired", "Pair this phone before starting monitoring", null)
            return
        }
        debugPrefs.edit().putBoolean("monitoring", true)
            .putLong("monitoringSince", System.currentTimeMillis())
            .putString("runId", java.util.UUID.randomUUID().toString()).apply()
        try { launchMonitor() }
        catch (_: Exception) {
            stopMonitoring()
            result.error("monitoring","Could not start monitoring.",null)
            return
        }
        result.success(true)
    }

    private fun permissionStatus(): Map<String, Boolean> {
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val usage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        val listener = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        val callScreening = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
        } else false
        return mapOf(
            "offerSetup" to !setupPrefs.getBoolean("setupOffered", false),
            "recordingFolder" to inbox.folder.configured(),
            "chatShortcut" to debugPrefs.getBoolean("chatShortcut",false),
            "chatSupported" to (Build.VERSION.SDK_INT>=34),
            "paymentBanner" to debugPrefs.getBoolean("paymentBanner",false),
            "shield" to debugPrefs.getBoolean("shield",false),
            "shieldText" to debugPrefs.getBoolean("shieldText",false),
            "overlay" to Settings.canDrawOverlays(this),
            "callChecks" to debugPrefs.getBoolean("callChecks",false),
            "cloudReview" to debugPrefs.getBoolean("cloudReview",false),
            "monitoring" to debugPrefs.getBoolean("monitoring", false),
            "contacts" to (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED),
            "spokenWarnings" to debugPrefs.getBoolean("spoken_warnings", false),
            "usageAccess" to (usage == AppOpsManager.MODE_ALLOWED),
            "notificationAccess" to listener,
            "callScreening" to callScreening,
            "phoneState" to (checkSelfPermission(Manifest.permission.READ_PHONE_STATE)==PackageManager.PERMISSION_GRANTED),
            "phoneStateSupported" to (Build.VERSION.SDK_INT >= 31),
        )
    }

    private fun debugSnapshot(): Map<String, Any> {
        val preferences = getSharedPreferences("signal_debug", MODE_PRIVATE)
        val appOps = getSystemService(APP_OPS_SERVICE) as AppOpsManager
        val usageMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        val packages = mutableListOf<String>()
        val durations = mutableMapOf<String, Long>()
        if (usageMode == AppOpsManager.MODE_ALLOWED) {
            val now = System.currentTimeMillis()
            val events = getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager
            events.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 24 * 60 * 60 * 1000L, now)
                .orEmpty()
                .filter { it.packageName != packageName }
                .forEach { stat ->
                    durations[stat.packageName] = (durations[stat.packageName] ?: 0L) + stat.totalTimeInForeground
                }
            val stream = events.queryEvents(now - 24 * 60 * 60 * 1000L, now)
            val event = UsageEvents.Event()
            while (stream.hasNextEvent()) {
                stream.getNextEvent(event)
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && event.packageName != packageName) {
                    packages.add(event.packageName)
                }
            }
        }
        return mapOf(
            "usageAccess" to (usageMode == AppOpsManager.MODE_ALLOWED),
            "recentForegroundPackages" to packages.distinct().takeLast(20),
            "preview" to (preferences.getString("lastPreview", null) ?: "None observed"),
            "lastCallCheck" to (preferences.getString("lastCallCheck",null) ?: "None yet"),
            "delivery" to (preferences.getString("delivery", null) ?: "None recorded"),
            "appUsageDurations" to durations.entries
                .sortedByDescending { it.value }
                .take(20)
                .map { mapOf("packageName" to it.key, "durationMs" to it.value) },
            "notificationCount" to preferences.getInt("notification_count", 0),
            "lastNotificationPackage" to (preferences.getString("last_notification_package", "") ?: ""),
            "lastNotificationTime" to preferences.getLong("last_notification_time", 0L),
        )
    }

    private fun openSettings(action: String, result: MethodChannel.Result) {
        try {
            startActivity(Intent(action))
            result.success(true)
        } catch (_: Exception) {
            result.success(false)
        }
    }

    private fun requestCallScreeningRole(result: MethodChannel.Result) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            result.success(false)
            return
        }
        val roles = getSystemService(RoleManager::class.java)
        if (!roles.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
            result.success(false)
            return
        }
        @Suppress("DEPRECATION")
        startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 701)
        result.success(true)
    }
}
