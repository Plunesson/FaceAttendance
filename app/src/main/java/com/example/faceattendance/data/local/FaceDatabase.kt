package com.example.faceattendance.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [FaceTemplateEntity::class], version = 1, exportSchema = false)
abstract class FaceDatabase : RoomDatabase() {
    abstract fun faceTemplateDao(): FaceTemplateDao
}
