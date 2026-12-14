package com.imagebatchbox.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: TaskEntity)

    @Query("UPDATE image_tasks SET status = :status WHERE id = :id")
    suspend fun setStatus(id: String, status: String)

    @Query("UPDATE image_tasks SET status = :status, sourceHash = :sourceHash, outputUri = :outputUri, error = :error, warning = :warning, finishedAt = :finishedAt WHERE id = :id")
    suspend fun finish(id: String, status: String, sourceHash: String?, outputUri: String?, error: String?, warning: String?, finishedAt: Long)

    @Query("UPDATE image_tasks SET status = 'FAILED', error = '任务被应用中断；请重新选择源图片后重试。', finishedAt = :finishedAt WHERE status = 'PROCESSING'")
    suspend fun markInterruptedAsFailed(finishedAt: Long)

    @Query("SELECT * FROM image_tasks ORDER BY createdAt DESC LIMIT 30")
    fun observeRecent(): Flow<List<TaskEntity>>
}
