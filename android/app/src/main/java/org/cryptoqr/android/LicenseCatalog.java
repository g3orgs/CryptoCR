package org.cryptoqr.android;

import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Offline license texts, as shipped with this build. */
final class LicenseCatalog {
    private LicenseCatalog() { }

    record Component(String name, String version, String license, String source, List<String> files) {
        static Component project(String appVersion) {
            return new Component("CryptoQR", appVersion, "Apache License 2.0",
                    "https://github.com/g3orgs/CryptoCR", Collections.singletonList("Apache-2.0.txt"));
        }
    }

    static List<Component> bundled(AssetManager assets) throws IOException, JSONException {
        JSONArray entries = new JSONArray(read(assets, "index.json"));
        List<Component> components = new ArrayList<>(entries.length());
        for (int i = 0; i < entries.length(); i++) {
            JSONObject entry = entries.getJSONObject(i);
            JSONArray documents = entry.getJSONArray("files");
            List<String> filenames = new ArrayList<>(documents.length());
            for (int j = 0; j < documents.length(); j++) filenames.add(documents.getString(j));
            components.add(new Component(entry.getString("name"), entry.getString("version"),
                    entry.getString("license"), entry.getString("source"), filenames));
        }
        return components;
    }

    static String read(AssetManager assets, String filename) throws IOException {
        try (InputStreamReader reader = new InputStreamReader(
                assets.open("licenses/" + filename), StandardCharsets.UTF_8)) {
            StringBuilder contents = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while ((count = reader.read(buffer)) != -1) contents.append(buffer, 0, count);
            return contents.toString();
        }
    }
}
