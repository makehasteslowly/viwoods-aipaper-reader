package com.makehasteslowly.inktools;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** Quick-settings tile: full black/white flash to clear e-ink ghosting. */
public class RefreshTileService extends TileService {
    @Override
    public void onStartListening() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(InkAccessibilityService.instance != null ? Tile.STATE_INACTIVE : Tile.STATE_UNAVAILABLE);
        t.setSubtitle(InkAccessibilityService.instance != null ? "Clear ghosting" : "Enable in Ink Tools");
        t.updateTile();
    }

    @Override
    public void onClick() {
        InkAccessibilityService s = InkAccessibilityService.instance;
        if (s != null) s.closeShadeAndFlash();
    }
}
