package com.smartir.remote.data.repo

import com.smartir.remote.data.AppJson
import com.smartir.remote.data.db.MacroDao
import com.smartir.remote.data.db.MacroEntity
import com.smartir.remote.data.db.RemoteEntity
import com.smartir.remote.data.model.IrProfile
import kotlinx.serialization.Serializable
import javax.inject.Inject
import javax.inject.Singleton

/** Also reads files written by versions 1.0 - 1.2, which had no macros. */
@Serializable
data class BackupFile(
    val schema: Int = 2,
    val remotes: List<RemoteEntity> = emptyList(),
    /** profiles owned by the user plus every profile used by a saved remote */
    val userProfiles: List<IrProfile> = emptyList(),
    /** remoteId refers to the id inside this file */
    val macros: List<MacroEntity> = emptyList(),
)

@Singleton
class BackupRepository @Inject constructor(
    private val remotes: RemoteRepository,
    private val profiles: ProfileRepository,
    private val macros: MacroDao,
) {
    private suspend fun used(list: List<RemoteEntity>): List<IrProfile> =
        list.flatMap { listOf(it.profileId) + it.overrideMap().values }.toSet().mapNotNull { profiles.getById(it) }

    /** Saved remotes with every profile and macro they use, so the file also works on another phone. */
    suspend fun createBackup(): String {
        val all = remotes.getAll()
        val file = BackupFile(
            remotes = all, userProfiles = (profiles.userProfiles() + used(all)).distinctBy { it.id }, macros = macros.getAll(),
        )
        return AppJson.encodeToString(BackupFile.serializer(), file)
    }

    suspend fun shareRemote(id: Long): String? {
        val r = remotes.get(id) ?: return null
        val file = BackupFile(
            remotes = listOf(r.copy(id = 1, lastUsed = 0, favorite = false)), userProfiles = used(listOf(r)),
            macros = macros.get(id).map { it.copy(id = 0, remoteId = 1) },
        )
        return AppJson.encodeToString(BackupFile.serializer(), file)
    }

    /** @return number of remotes added, or null when the text is not a backup. Restoring twice adds nothing. */
    suspend fun restore(text: String): Int? {
        val file = runCatching { AppJson.decodeFromString(BackupFile.serializer(), text) }.getOrNull() ?: return null
        if (file.remotes.isEmpty() && file.userProfiles.isEmpty()) return null
        profiles.insertProfiles(file.userProfiles, isUser = true)
        val existing = remotes.getAll().map { Triple(it.name, it.profileId, it.createdAt) }.toSet()
        var added = 0
        for (r in file.remotes) {
            if (Triple(r.name, r.profileId, r.createdAt) in existing) continue
            val id = remotes.insert(r.copy(id = 0))
            file.macros.filter { it.remoteId == r.id }.forEach { macros.insert(it.copy(id = 0, remoteId = id)) }
            added++
        }
        return added
    }
}
