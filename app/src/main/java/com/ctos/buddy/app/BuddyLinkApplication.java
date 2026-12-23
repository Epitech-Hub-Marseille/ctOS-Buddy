package com.ctos.buddy.app;

import com.bfr.buddysdk.BuddyApplication;

/** Required by the Buddy SDK, which hooks its lifecycle into the application class. */
public class BuddyLinkApplication extends BuddyApplication {
    @Override
    public void onCreate() {
        super.onCreate();
        AppPreferences.init(this);
        Words.init(this);
    }
}
