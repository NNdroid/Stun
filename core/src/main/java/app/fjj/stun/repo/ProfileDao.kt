package app.fjj.stun.repo

import androidx.lifecycle.LiveData
import androidx.room.*

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY sortIndex ASC, id ASC")
    fun getAll(): LiveData<List<Profile>>

    @Query("SELECT * FROM profiles ORDER BY sortIndex ASC, id ASC")
    fun getAllStatic(): List<Profile>

    @Query("SELECT * FROM profiles WHERE id = :id")
    fun getById(id: String): Profile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insert(profile: Profile)

    /** Insert a complete import batch before orphaned profile images are collected. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(profiles: List<Profile>)

    @Update
    fun update(profile: Profile): Int

    @Delete
    fun delete(profile: Profile)

    @Query("DELETE FROM profiles")
    fun deleteAll()

    @Query("UPDATE profiles SET totalTx = totalTx + :deltaTx, totalRx = totalRx + :deltaRx WHERE id = :id")
    fun addTrafficStats(id: String, deltaTx: Long, deltaRx: Long)

    @Query("UPDATE profiles SET totalTx = :tx, totalRx = :rx WHERE id = :id")
    fun updateTrafficStats(id: String, tx: Long, rx: Long)

    @Query("UPDATE profiles SET lastConnectedAt = :epochMs WHERE id = :id")
    fun updateLastConnectedAt(id: String, epochMs: Long)

    /**
     * 归属某条订阅的节点数。
     *
     * ⚠️ 调用方必须自己挡掉空 `subId`：手动节点的 `subId` 就是空串，
     * `subId = ''` 会**匹配全部手动节点**（"删订阅时顺带删它的节点"会变成清库）。
     */
    @Query("SELECT COUNT(*) FROM profiles WHERE subId = :subId")
    fun countBySubId(subId: String): Int
}

