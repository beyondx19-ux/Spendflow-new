package com.spendflow.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isEmpty()) return

        // Reassemble multi-part SMS from the same sender
        val grouped = messages.groupBy { it.displayOriginatingAddress ?: "SMS" }
        val db = SpendDatabaseHelper(context.applicationContext)

        grouped.forEach { (sender, parts) ->
            val fullBody = parts.joinToString(separator = "") { it.messageBody ?: "" }
            val timestamp = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
            val smsId = "live_${timestamp}_${sender.hashCode()}_${fullBody.hashCode()}"

            val parsed = SmsParser.parse(smsId, sender, fullBody, timestamp)
            if (parsed != null) {
                db.insertIfNotExists(parsed)
            }
        }
    }
}
