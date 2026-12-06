package org.cryptoqr.android;

import android.app.AlertDialog;
import android.view.View;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "de-rDE")
public class LicenseScreenTest {
    @Test public void opensProjectLicenseOfflineAndReturnsToAbout() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        openCatalog(activity);
        tap(activity, "CryptoQR · Apache License 2.0");
        assertNotNull(find(activity, "Lizenztexte und Hinweise"));
        TextView legalText = (TextView) find(activity, "END OF TERMS AND CONDITIONS");
        assertTrue(legalText.isTextSelectable());
        assertTrue(legalText.getText().toString().contains("Grant of Patent License"));
        tap(activity, activity.getString(R.string.back));
        assertNotNull(find(activity, "Mitgelieferte Komponenten"));
        tap(activity, activity.getString(R.string.back));
        assertNotNull(find(activity, activity.getString(R.string.about_body)));
    }

    @Test @Config(qualifiers = "en-rUS")
    public void opensBundledNoticeAndRestoresItAfterRecreation() throws Exception {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity activity = controller.get();
        openCatalog(activity);
        assertNotNull(find(activity, "Bundled components"));
        List<LicenseCatalog.Component> entries = LicenseCatalog.bundled(activity.getAssets());
        assertFalse(entries.isEmpty());
        for (LicenseCatalog.Component component : entries) {
            assertFalse(component.name().isEmpty());
            assertFalse(component.license().isEmpty());
            assertFalse(component.files().isEmpty());
            for (String filename : component.files()) {
                assertFalse(filename, LicenseCatalog.read(activity.getAssets(), filename).trim().isEmpty());
            }
        }
        LicenseCatalog.Component first = entries.get(0);
        tap(activity, first.name() + " " + first.version() + "\n" + first.license());
        controller.recreate();
        activity = controller.get();
        TextView source = (TextView) find(activity, "Source: " + first.source());
        assertTrue(source.getUrls().length > 0);
        String notice = LicenseCatalog.read(activity.getAssets(), first.files().get(0));
        assertEquals(notice, ((TextView) find(activity, notice)).getText().toString());
    }

    @Test public void showsGermanCryptoParameters() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        String message = openCryptoDetails(activity);
        assertTrue(message.contains("3 Durchläufe und 4 parallele Bahnen"));
        assertTrue(message.contains("Authentifizierungstag (16 Byte)"));
    }

    @Test @Config(qualifiers = "en-rUS")
    public void showsEnglishCryptoParameters() {
        MainActivity activity = Robolectric.buildActivity(MainActivity.class).setup().get();
        String message = openCryptoDetails(activity);
        assertTrue(message.contains("3 passes and 4 parallel lanes"));
        assertTrue(message.contains("16-byte authentication tag"));
    }

    private static String openCryptoDetails(MainActivity activity) {
        openAbout(activity);
        tap(activity, activity.getString(R.string.crypto_details));
        AlertDialog parameters = ShadowAlertDialog.getLatestAlertDialog();
        assertTrue(parameters.isShowing());
        String message = ((TextView) parameters.findViewById(android.R.id.message)).getText().toString();
        assertTrue(message.contains("Argon2id v0x13"));
        assertTrue(message.contains("64 MiB"));
        assertTrue(message.contains("AES-256-GCM"));
        return message;
    }

    private static void openAbout(MainActivity activity) {
        tap(activity, activity.getString(R.string.settings));
        tap(activity, activity.getString(R.string.about));
    }

    private static void openCatalog(MainActivity activity) {
        openAbout(activity);
        tap(activity, activity.getString(R.string.licenses_title));
    }

    private static View find(MainActivity activity, String text) {
        ArrayList<View> matches = new ArrayList<>();
        activity.getWindow().getDecorView().findViewsWithText(matches, text,
                View.FIND_VIEWS_WITH_TEXT | View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertFalse("Missing view for " + text.substring(0, Math.min(60, text.length())), matches.isEmpty());
        return matches.get(0);
    }

    private static void tap(MainActivity activity, String text) {
        assertTrue(find(activity, text).performClick());
    }
}
