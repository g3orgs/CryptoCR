package org.cryptoqr.android;

import android.app.AlertDialog;
import android.app.LocaleManager;
import android.os.Build;
import android.view.View;
import android.widget.ListView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {28, 35}, qualifiers = "de-rDE")
public class AppLanguageTest {
    @Test public void chooseEnglishInSettingsAndReopenApp() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals("Verschlüsseln", activity.getString(R.string.encrypt));
        tap(activity, "Einstellungen", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        tap(activity, "Sprache: Systemsprache", View.FIND_VIEWS_WITH_TEXT);
        selectLanguage("English");
        if (Build.VERSION.SDK_INT >= 33) {
            assertEquals("en", activity.getSystemService(LocaleManager.class)
                    .getApplicationLocales().toLanguageTags());
        }
        MainActivity reopened = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals("Encrypt", reopened.getString(R.string.encrypt));
        tap(reopened, "Settings", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        tap(reopened, "Language: English", View.FIND_VIEWS_WITH_TEXT);
        selectLanguage("System default");
        MainActivity reset = Robolectric.buildActivity(MainActivity.class).setup().get();
        assertEquals("Verschlüsseln", reset.getString(R.string.encrypt));
    }

    private static void tap(MainActivity activity, String label, int flags) {
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, label, flags);
        assertFalse("Missing " + label, matches.isEmpty());
        assertTrue(matches.get(0).performClick());
    }

    private static void selectLanguage(String label) {
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        ListView list = dialog.getListView();
        for (int i = 0; i < list.getCount(); i++) {
            if (label.equals(list.getItemAtPosition(i))) {
                assertTrue(list.performItemClick(null, i, list.getItemIdAtPosition(i)));
                return;
            }
        }
        throw new AssertionError("Missing language " + label);
    }
}
