package com.ctos.buddy.app;

import android.content.Context;
import androidx.annotation.StringRes;

/**
 * The text of the activity log and of the other lines the robot writes itself, in the language of the robot. Looked up when the
 * line is made, so a language changed in the settings of the robot applies to what comes next.
 */
final class Words {
    private static Context context;

    private Words() {}

    static void init(Context app) {
        context = app.getApplicationContext();
    }

    static String of(@StringRes int id, Object... args) {
        return context == null ? "" : context.getString(id, args);
    }
}
