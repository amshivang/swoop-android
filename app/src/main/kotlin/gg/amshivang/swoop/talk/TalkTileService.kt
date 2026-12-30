// Copyright 2026 Shivang Shukla (amshivang)
// SPDX-License-Identifier: Apache-2.0

package gg.amshivang.swoop.talk

import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import gg.amshivang.swoop.R
import gg.amshivang.swoop.swoop
import gg.amshivang.swoop.ui.Language
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

class TalkTileService : TileService() {
    private var listening: Job? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onStartListening() {
        listening?.cancel()
        listening = CoroutineScope(Dispatchers.Main.immediate).launch {
            swoop.prefs.showAvatar.collectLatest { visible ->
                val tile = qsTile ?: return@collectLatest
                tile.label = getString(R.string.tile_label)
                tile.state = if (visible) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = getString(if (visible) R.string.avatar_hide else R.string.avatar_show)
                }
                tile.updateTile()
            }
        }
    }

    override fun onStopListening() {
        listening?.cancel()
        listening = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listening?.cancel()
        listening = null
        super.onDestroy()
    }

    override fun onClick() {
        val prefs = swoop.prefs
        prefs.setAvatar(!prefs.showAvatar.value)
    }
}
