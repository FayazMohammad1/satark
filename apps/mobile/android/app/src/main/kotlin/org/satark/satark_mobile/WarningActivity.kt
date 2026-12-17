package org.satark.satark_mobile

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import org.json.JSONObject

internal fun Context.warningCode() = getSharedPreferences("warning_settings",0).getString("language","en") ?: "en"

/** Only the immutable notification for an actual warning can initiate feedback. */
class WarningActivity : Activity() {
    companion object {
        fun action(app: Context, id: String, type: String): PendingIntent {
            val intent = Intent(app,WarningActivity::class.java).setAction(id)
                .putExtra("type",type).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return PendingIntent.getActivity(app,0,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val id = intent.action ?: return finish()
        val copy = Advice.forCode(warningCode())
        AlertDialog.Builder(this).setIcon(R.mipmap.ic_launcher).setTitle(copy.message(intent.getStringExtra("type").orEmpty()))
            .setItems(copy.choices.toTypedArray()) { _,index -> submit(id,Advice.codes[index]) }
            .setNegativeButton(android.R.string.cancel) { _,_ -> finish() }
            .setOnCancelListener { finish() }.show()
    }

    private fun submit(id: String, choice: String) {
        val app = applicationContext
        Thread {
            val status = runCatching {
                val credentials = DeviceCredentialStore.get(app) ?: return@runCatching 401
                val body = JSONObject().put("signalId",id).put("choice",choice)
                SignalDelivery.post(credentials,body.toString(),"feedback").first
            }.getOrDefault(0)
            val message = when (status) {
                200 -> if (choice=="family") "Call request posted in the family dashboard." else "Feedback saved. Protection stays on."
                409 -> "No active family alert. Contact someone you trust directly."
                401,403,404 -> "This warning is no longer available for this phone."
                else -> "Could not confirm delivery. Check the connection and try again."
            }
            runOnUiThread {
                Toast.makeText(app,message,Toast.LENGTH_LONG).show()
                finish()
            }
        }.start()
    }
}
