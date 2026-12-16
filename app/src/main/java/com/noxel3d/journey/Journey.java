package com.noxel3d.journey;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Goals that unlock as the player plays. Each goal unlocks once and tells the listener
 * its title. Goals come from assets/content/journey.txt. Thread-safe: the game thread and
 * the rendering thread both report events.
 */
public final class Journey {

    /** Told when a goal unlocks. */
    public interface Listener {
        void unlocked(String title);
    }

    /** Saves which goals are done, so they stay unlocked. */
    public interface Store {
        Set<String> load();

        void save(Set<String> done);
    }

    /** One goal. */
    public static final class Goal {
        public final String id;
        public final String kind;
        public final String arg;
        public final String title;

        public Goal(String id, String kind, String arg, String title) {
            this.id = id;
            this.kind = kind;
            this.arg = arg;
            this.title = title;
        }
    }

    private final List<Goal> goals;
    private final Set<String> done;
    private final Store store;
    private final Listener listener;

    public Journey(List<Goal> goals, Store store, Listener listener) {
        this.goals = goals;
        this.store = store;
        this.listener = listener;
        this.done = new HashSet<>(store.load());
    }

    /** Reads the goal lines. Lines that do not have four or more words are an error. */
    public static List<Goal> parse(String text) {
        List<Goal> out = new ArrayList<>();
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] t = line.split("\\s+", 4);
            if (t.length < 4) throw new IllegalArgumentException("journey.txt line " + (i + 1) + ": expected id kind argument title");
            out.add(new Goal(t[0], t[1], t[2], t[3]));
        }
        return out;
    }

    /** An event happened: a block of this name was broken, or an item was owned, or the player swam. */
    public synchronized void event(String kind, String arg) {
        for (Goal g : goals) {
            if (!g.kind.equals(kind) || done.contains(g.id)) continue;
            if (g.arg.equals("-") || g.arg.equals(arg)) unlock(g);
        }
    }

    /** The player is at this height. Depth goals unlock at or below their argument. */
    public synchronized void atHeight(int y) {
        for (Goal g : goals) {
            if (!g.kind.equals("depth") || done.contains(g.id)) continue;
            if (y <= Integer.parseInt(g.arg)) unlock(g);
        }
    }

    public synchronized boolean isDone(String id) {
        return done.contains(id);
    }

    private void unlock(Goal g) {
        done.add(g.id);
        store.save(new HashSet<>(done));
        if (listener != null) listener.unlocked(g.title);
    }
}
