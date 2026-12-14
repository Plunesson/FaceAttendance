package com.example.faceattendance.ui.navigation

import android.net.Uri
import com.example.faceattendance.data.model.Role
import com.example.faceattendance.data.model.UserProfile

/** All route strings for the app. */
object Routes {
    // Batch 1 (kept for reference; no longer in the graph)
    const val SETUP_CHECK = "setup_check"

    // Auth + role homes
    const val SPLASH = "splash"
    const val LOGIN = "login"
    const val CHANGE_PASSWORD = "change_password?forced={forced}"
    const val ADMIN_HOME = "admin/home"
    const val TEACHER_HOME = "teacher/home"
    const val STUDENT_HOME = "student/home"

    fun changePassword(forced: Boolean) = "change_password?forced=$forced"

    fun homeFor(role: Role): String = when (role) {
        Role.ADMIN -> ADMIN_HOME
        Role.TEACHER -> TEACHER_HOME
        Role.STUDENT -> STUDENT_HOME
    }

    /** Where a freshly authenticated user must land: forced password change first, else their role home. */
    fun startFor(profile: UserProfile): String =
        if (profile.mustChangePassword) changePassword(forced = true) else homeFor(profile.role)

    // Admin live scan (register new student / update face)
    const val ADMIN_SCAN = "admin/scan?mode={mode}&name={name}&rollNo={rollNo}&uid={uid}"

    fun adminScanNew(name: String, rollNo: String) =
        "admin/scan?mode=new&name=${Uri.encode(name)}&rollNo=${Uri.encode(rollNo)}"

    fun adminScanUpdate(uid: String, name: String) =
        "admin/scan?mode=update&name=${Uri.encode(name)}&uid=${Uri.encode(uid)}"

    // Teacher: class detail, live attendance session, history detail
    const val TEACHER_CLASS_DETAIL = "teacher/class/{classId}"
    const val TEACHER_SESSION = "teacher/session/{classId}/{sessionId}"
    const val TEACHER_HISTORY_DETAIL = "teacher/history/{sessionId}"

    fun teacherClass(classId: String) = "teacher/class/${Uri.encode(classId)}"

    fun teacherSession(classId: String, sessionId: String) =
        "teacher/session/${Uri.encode(classId)}/${Uri.encode(sessionId)}"

    fun teacherHistoryDetail(sessionId: String) = "teacher/history/${Uri.encode(sessionId)}"
}
