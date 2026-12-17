package com.noxel3d.audio;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.util.Log;

import com.noxel3d.content.SoundEffects;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Plays sounds. Files and their names come from assets/sounds/sounds.txt. */
public final class SoundPlayer {

    private static SoundPool pool;
    private static final Map<String, Integer> IDS = new HashMap<>();
    private static int loopStream;
    private static String loopFile;

    private SoundPlayer() {}

    /** Loads every sound file. Call once at startup; calling again does nothing. */
    public static synchronized void init(Context context) {
        if (pool != null) return;
        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        pool = new SoundPool.Builder().setMaxStreams(12).setAudioAttributes(attributes).build();
        for (String file : SoundEffects.files()) {
            try (AssetFileDescriptor fd = context.getAssets().openFd("sounds/" + file)) {
                IDS.put(file, pool.load(fd, 1));
            } catch (IOException e) {
                Log.w("Noxel3D", "Missing sound file: " + file);
            }
        }
    }

    /** Plays the sound for a material and an action, such as ("stone", "place"). */
    public static synchronized void play(String material, String event) {
        playFile(SoundEffects.fileFor(material, event), 1f);
    }

    /** Plays a sound that is not tied to a material, such as ("ui", "click"), at a level from 0 to 1. */
    public static synchronized void playGroup(String group, String event, float level) {
        playFile(SoundEffects.file(group, event), level);
    }

    /** Starts a sound that repeats until {@link #stopLoop()}. Does nothing if it is already playing. */
    public static synchronized void startLoop(String group, String event) {
        String file = SoundEffects.file(group, event);
        if (pool == null || file == null || file.equals(loopFile)) return;
        stopLoop();
        Integer id = IDS.get(file);
        if (id == null) return;
        float v = SoundEffects.volume() * SoundEffects.setting("wind_volume");
        loopStream = pool.play(id, v, v, 1, -1, 1f);
        loopFile = file;
    }

    public static synchronized void stopLoop() {
        if (pool != null && loopFile != null) pool.stop(loopStream);
        loopFile = null;
        loopStream = 0;
    }

    /** Releases native audio resources when the owning game session is destroyed. */
    public static synchronized void release() {
        stopLoop();
        if (pool != null) {
            pool.release();
            pool = null;
        }
        IDS.clear();
    }

    private static void playFile(String file, float level) {
        if (pool == null || file == null) return;
        Integer id = IDS.get(file);
        if (id == null) return;
        float v = SoundEffects.volume() * level;
        pool.play(id, v, v, 1, 0, 1f);
    }
}
