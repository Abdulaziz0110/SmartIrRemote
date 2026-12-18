package com.smartir.remote.ui

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.smartir.remote.MainActivity
import com.smartir.remote.R
import com.smartir.remote.data.db.RemoteEntity

/** Long-press launcher shortcuts that open a saved remote directly. */
object Shortcuts {
    const val EXTRA_REMOTE = "remoteId"

    /** Remotes that get a shortcut, in order. Compare this before calling [update]: the system limits updates. */
    fun pick(remotes: List<RemoteEntity>): List<Pair<Long, String>> = remotes
        .sortedWith(compareByDescending<RemoteEntity> { it.favorite }.thenByDescending { it.lastUsed })
        .take(4).map { it.id to it.name }

    fun update(ctx: Context, remotes: List<Pair<Long, String>>) {
        runCatching {
            val infos = remotes.take(ShortcutManagerCompat.getMaxShortcutCountPerActivity(ctx)).map { (id, name) ->
                val label = name.ifBlank { ctx.getString(R.string.app_name) }
                ShortcutInfoCompat.Builder(ctx, "remote_$id")
                    .setShortLabel(label.take(24))
                    .setLongLabel(label)
                    .setIcon(IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
                    .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(EXTRA_REMOTE, id))
                    .build()
            }
            ShortcutManagerCompat.setDynamicShortcuts(ctx, infos)
        }
    }
}
