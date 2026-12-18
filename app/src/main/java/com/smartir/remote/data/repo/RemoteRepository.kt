package com.smartir.remote.data.repo

import com.smartir.remote.data.db.MacroDao
import com.smartir.remote.data.db.RemoteDao
import com.smartir.remote.data.db.RemoteEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** Every change updates only its own column, so two quick changes cannot undo each other. */
@Singleton
class RemoteRepository @Inject constructor(private val dao: RemoteDao, private val macros: MacroDao) {
    fun observeAll(): Flow<List<RemoteEntity>> = dao.observeAll()
    fun observe(id: Long): Flow<RemoteEntity?> = dao.observe(id)
    suspend fun get(id: Long) = dao.get(id)
    suspend fun getAll() = dao.getAll()
    suspend fun insert(r: RemoteEntity): Long = dao.insert(r)
    suspend fun touch(id: Long) = dao.touch(id, System.currentTimeMillis())
    suspend fun setFavorite(id: Long, value: Boolean) = dao.setFavorite(id, value)
    suspend fun setHidden(id: Long, keys: Set<String>) = dao.setHidden(id, keys.joinToString(","))
    suspend fun setOverrides(id: Long, map: Map<String, String>) = dao.setOverrides(id, RemoteEntity.encodeOverrides(map))
    suspend fun rename(id: Long, name: String) { if (name.isNotBlank()) dao.rename(id, name.trim()) }

    suspend fun delete(id: Long) {
        macros.deleteForRemote(id)
        dao.delete(id)
    }

    suspend fun duplicate(id: Long, suffix: String) {
        val r = dao.get(id) ?: return
        val copy = dao.insert(r.copy(id = 0, name = "${r.name} ($suffix)", favorite = false, lastUsed = 0, createdAt = System.currentTimeMillis()))
        macros.get(id).forEach { macros.insert(it.copy(id = 0, remoteId = copy)) }
    }
}
