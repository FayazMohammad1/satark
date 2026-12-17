package org.satark.satark_mobile

import android.telecom.Call
import android.telecom.CallScreeningService

class SatarkCallScreeningService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {

        val response = CallResponse.Builder()
            .setDisallowCall(false)
            .setRejectCall(false)
            .setSilenceCall(false)
            .setSkipCallLog(false)
            .setSkipNotification(false)
            .build()
        respondToCall(details, response)
        CallActivity.resetCell()
        if (android.os.Build.VERSION.SDK_INT >= 29 && details.callDirection == Call.Details.DIRECTION_INCOMING &&
            getSharedPreferences("signal_debug", MODE_PRIVATE).getBoolean("monitoring", false)) {
            val phone = NotificationEvidence.number(details.handle?.schemeSpecificPart)
            val sender = NotificationEvidence.unsavedRef(this,phone)
            val id = java.util.UUID.randomUUID()
            SignalDelivery.send(this,"unknown_call","call_screening","unknown",sender,signalId=id)
            if (sender != null) {
                CallActivity.watch(this,id,sender,true)
                CallCheckService.offer(this,id,true)
            }
        }
    }
}
