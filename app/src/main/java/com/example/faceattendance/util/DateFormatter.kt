package com.example.faceattendance.util

import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import java.util.Locale

object DateFormatter {
    /** e.g. "14 Dec 2026, 10:32 AM"; "just now" while the server timestamp is still pending. */
    fun dateTime(ts: Timestamp?): String {
        if (ts == null) return "just now"
        return SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(ts.toDate())
    }

    /** e.g. "10:32 AM" */
    fun time(ts: Timestamp?): String {
        if (ts == null) return "just now"
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(ts.toDate())
    }
}
