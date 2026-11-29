package com.limelight.hub;

import android.app.Application;

/** Startet vor allem anderen und hängt den Absturz-Melder ein. */
public class HubApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        AbsturzMelder.installiere(this);
    }
}
