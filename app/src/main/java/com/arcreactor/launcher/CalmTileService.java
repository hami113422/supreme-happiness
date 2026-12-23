package com.arcreactor.launcher;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

/** "Calm" in Quick Settings, so the calm screen is one swipe away inside any app. */
public class CalmTileService extends TileService {

    static Intent calmIntent(Context context) {
        return new Intent(context, CalmActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    public void onClick() {
        Intent i = calmIntent(this);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE));
        } else {
            openOnAndroid13OrOlder(i);
        }
    }

    // Android 11-13 only have the Intent version; Android 14+ never reaches this.
    @SuppressLint("StartActivityAndCollapseDeprecated")
    @SuppressWarnings("deprecation")
    private void openOnAndroid13OrOlder(Intent i) {
        startActivityAndCollapse(i);
    }
}
