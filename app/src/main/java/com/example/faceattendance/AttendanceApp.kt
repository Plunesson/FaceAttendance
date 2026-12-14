package com.example.faceattendance

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Application entry point. Hilt generates the DI component from this annotation. */
@HiltAndroidApp
class AttendanceApp : Application()
