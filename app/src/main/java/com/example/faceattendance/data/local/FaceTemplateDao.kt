package com.example.faceattendance.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FaceTemplateDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: FaceTemplateEntity)

    @Query("SELECT * FROM face_templates WHERE studentUid = :uid")
    suspend fun get(uid: String): FaceTemplateEntity?

    @Query("SELECT * FROM face_templates WHERE studentUid IN (:uids)")
    suspend fun getByUids(uids: List<String>): List<FaceTemplateEntity>

    @Query("SELECT studentUid FROM face_templates")
    fun observeUids(): Flow<List<String>>

    @Query("DELETE FROM face_templates WHERE studentUid = :uid")
    suspend fun delete(uid: String)
}
