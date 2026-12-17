package org.satark.satark_mobile

import android.content.Context
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager

@android.annotation.TargetApi(31)
internal class CellularState(private val context: Context, private val update: (String) -> Unit) :
    TelephonyCallback(), TelephonyCallback.CallStateListener {
    private val phone = context.getSystemService(TelephonyManager::class.java)
    fun start() = phone.registerTelephonyCallback(context.mainExecutor, this)
    fun stop() = phone.unregisterTelephonyCallback(this)

    override fun onCallStateChanged(state: Int) {
        update(when (state) {
            TelephonyManager.CALL_STATE_OFFHOOK -> "Cellular call active"
            TelephonyManager.CALL_STATE_RINGING -> "Incoming cellular call"
            else -> "Cellular line idle"
        })
    }
}
