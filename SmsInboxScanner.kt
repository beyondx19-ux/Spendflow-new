package com.spendflow.app

import android.content.Context
import android.provider.Telephony

object SmsInboxScanner {

    /**
     * Scans the phone's SMS inbox and inserts newly detected bank/UPI debit messages.
     * Returns the count of newly imported transactions.
     */
    fun syncInbox(context: Context, db: SpendDatabaseHelper): Int {
        var newlyAdded = 0
        val projection = arrayOf(
            Telephony.Sms._ID,
            Telephony.Sms.ADDRESS,
            Telephony.Sms.BODY,
            Telephony.Sms.DATE
        )

        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            projection,
            null,
            null,
            "${Telephony.Sms.DATE} DESC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addrIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateIdx = cursor.getColumnIndexOrThrow(Telephony.Sms.DATE)

            while (cursor.moveToNext()) {
                val smsId = "inbox_${cursor.getString(idIdx)}"
                val sender = cursor.getString(addrIdx) ?: ""
                val body = cursor.getString(bodyIdx) ?: ""
                val dateMillis = cursor.getLong(dateIdx)

                val parsed = SmsParser.parse(smsId, sender, body, dateMillis)
                if (parsed != null && db.insertIfNotExists(parsed)) {
                    newlyAdded++
                }
            }
        }
        return newlyAdded
    }
}
