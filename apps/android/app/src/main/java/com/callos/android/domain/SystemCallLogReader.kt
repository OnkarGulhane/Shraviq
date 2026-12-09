package com.callos.android.domain

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat

interface CallLogReader {
    fun hasCallLogPermission(): Boolean
    fun readRecentCalls(sinceEpochMs: Long, limit: Int = 200): List<RawAndroidCallRecord>
}

class SystemCallLogReader(
    private val context: Context,
) : CallLogReader {

    override fun hasCallLogPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG,
        ) == PackageManager.PERMISSION_GRANTED

    override fun readRecentCalls(sinceEpochMs: Long, limit: Int): List<RawAndroidCallRecord> {
        if (!hasCallLogPermission()) return emptyList()

        val projection = arrayOf(
            CallLog.Calls._ID,
            CallLog.Calls.TYPE,
            CallLog.Calls.NUMBER,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION,
            CallLog.Calls.PHONE_ACCOUNT_ID,
        )
        val selection = "${CallLog.Calls.DATE} >= ?"
        val selectionArgs = arrayOf(sinceEpochMs.toString())
        val sortOrder = "${CallLog.Calls.DATE} DESC"

        val results = mutableListOf<RawAndroidCallRecord>()
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            selection,
            selectionArgs,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(CallLog.Calls._ID)
            val typeIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val numIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val dateIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val durIdx = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val simIdx = cursor.getColumnIndex(CallLog.Calls.PHONE_ACCOUNT_ID)

            while (cursor.moveToNext() && results.size < limit) {
                results.add(
                    RawAndroidCallRecord(
                        systemCallLogId = cursor.getLong(idIdx),
                        androidCallType = cursor.getInt(typeIdx),
                        phoneNumber = cursor.getString(numIdx),
                        timestampEpochMs = cursor.getLong(dateIdx),
                        durationSeconds = cursor.getInt(durIdx),
                        simAccountLabel = if (simIdx >= 0) cursor.getString(simIdx) else null,
                    ),
                )
            }
        }
        return results
    }
}
