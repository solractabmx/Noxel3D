package com.noxel3d.journey;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Builds the Journey from the app's assets, with unlocked goals saved on the device. */
public final class JourneyLoader {

    private JourneyLoader() {}

    public static Journey load(Context context, Journey.Listener listener) {
        String text;
        try (InputStream in = context.getAssets().open("content/journey.txt")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            text = new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read journey.txt", e);
        }
        final SharedPreferences prefs = context.getSharedPreferences("journey", Context.MODE_PRIVATE);
        Journey.Store store = new Journey.Store() {
            @Override
            public Set<String> load() {
                return new HashSet<>(prefs.getStringSet("done", new HashSet<String>()));
            }

            @Override
            public void save(Set<String> done) {
                prefs.edit().putStringSet("done", new HashSet<>(done)).apply();
            }
        };
        return new Journey(Journey.parse(text), store, listener);
    }
}
