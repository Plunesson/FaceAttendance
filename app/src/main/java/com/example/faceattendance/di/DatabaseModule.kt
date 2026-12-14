package com.example.faceattendance.di

import android.content.Context
import androidx.room.Room
import com.example.faceattendance.data.local.FaceDatabase
import com.example.faceattendance.data.local.FaceTemplateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideFaceDatabase(@ApplicationContext context: Context): FaceDatabase =
        Room.databaseBuilder(context, FaceDatabase::class.java, "face_templates.db").build()

    @Provides
    fun provideFaceTemplateDao(db: FaceDatabase): FaceTemplateDao = db.faceTemplateDao()
}
