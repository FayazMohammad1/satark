package org.satark.satark_mobile

import android.app.Activity
import android.content.Intent
import android.net.Uri
import io.flutter.plugin.common.MethodChannel
import java.util.concurrent.Executors

/** A share only queues a URI. Reading starts after the citizen's confirmation. */
internal class RecordingInbox(private val activity: Activity) {
    private val worker = Executors.newSingleThreadExecutor()
    val folder = RecordingFolder(activity,worker)
    private var reader: RecordingReader? = null
    private var pending: Uri? = null
    private var selected: Uri? = null
    private var channel: MethodChannel? = null
    private var shield: ShieldOffer? = null
    private var picker: MethodChannel.Result? = null

    @Suppress("DEPRECATION")
    fun accept(intent: Intent) {
        if (intent.action == "org.satark.OPEN_SHIELD") channel?.invokeMethod("incoming",null)
        if (intent.action != Intent.ACTION_SEND || intent.type?.startsWith("audio/") != true) return
        val uri = runCatching {
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                ?: intent.clipData?.takeIf { it.itemCount == 1 }?.getItemAt(0)?.uri
        }.getOrNull() ?: return
        if (uri.scheme != "content" || intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION == 0) return
        pending = uri
        intent.removeExtra(Intent.EXTRA_STREAM)
        channel?.invokeMethod("incoming",null)
    }

    fun picked(uri: Uri?) {
        selected = uri?.takeIf { it.scheme == "content" }
        picker?.success(selected != null)
        picker = null
    }

    fun bind(port: MethodChannel) {
        channel = port
        port.setMethodCallHandler { call, result ->
            when (call.method) {
                "takeShield" -> {
                    shield = PostCallShield.take(activity)
                    val prefs = activity.getSharedPreferences("signal_debug",0)
                    result.success(shield?.let { mapOf("deviceId" to prefs.getString("deviceId",null),
                        "callId" to it.call.toString(), "shareTranscript" to prefs.getBoolean("shieldText",false)) })
                }
                "shieldPost" -> {
                    val offer = shield
                    val route = call.argument<String>("route")
                    val body = call.argument<String>("body")
                    if (offer == null || route == null || body == null ||
                        route !in setOf("transcribe","recording-review")) {
                        result.error("expired","Check expired.",null)
                    } else worker.execute {
                        try {
                            val credentials = DeviceCredentialStore.get(activity)
                            if (credentials == null || !PostCallShield.enabled(activity,offer.run)) {
                                activity.runOnUiThread { result.error("expired","Monitoring or pairing changed.",null) }
                                return@execute
                            }
                            val payload = org.json.JSONObject(body).put("callId",offer.call.toString())
                            val (status,response) = SignalDelivery.post(credentials,payload.toString(),route)
                            activity.runOnUiThread { result.success(mapOf("status" to status,"response" to response)) }
                        } catch (_: Exception) {
                            activity.runOnUiThread { result.success(mapOf("status" to 503)) }
                        }
                    }
                }
                "pending" -> result.success(pending != null)
                "claim" -> {
                    selected = pending
                    pending = null
                    result.success(selected != null)
                }
                "configureFolder" -> folder.configure { result.success(it) }
                "forgetFolder" -> { folder.forget(); result.success(true) }
                "pick" -> {
                    if (call.argument<Boolean>("manual") == true) shield = null
                    if (picker != null) result.error("busy","Picker already open",null)
                    else if (shield != null) {
                        picker = result
                        folder.pick { picked(it) }
                    } else {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            type = "audio/*"
                            addCategory(Intent.CATEGORY_OPENABLE)
                        }
                        picker = result
                        try { activity.startActivityForResult(intent,707) }
                        catch (_: Exception) {
                            picker = null
                            result.error("picker","No audio picker available.",null)
                        }
                    }
                }
                "next" -> {
                    val uri = selected
                    worker.execute {
                        try {
                            if (reader == null) {
                                reader = RecordingReader()
                                reader!!.open(activity,requireNotNull(uri))
                            }
                            val bytes = reader!!.next()
                            activity.runOnUiThread { result.success(bytes) }
                        } catch (error: Exception) {
                            release()
                            val message = if (error is SecurityException)
                                "File access expired. Save the audio and choose it from Review a saved call."
                                else "Cannot read this recording. Choose a playable WAV or M4A up to one hour."
                            activity.runOnUiThread { result.error("decode",message,null) }
                        }
                    }
                }
                "close" -> {
                    shield = null
                    selected = null
                    worker.execute { release() }
                    result.success(true)
                }
                else -> result.notImplemented()
            }
        }
    }

    private fun release() {
        runCatching { reader?.close() }
        reader = null
    }

    fun destroy() {
        folder.destroy()
        worker.execute { release() }
        worker.shutdown()
        channel?.setMethodCallHandler(null)
    }
}
