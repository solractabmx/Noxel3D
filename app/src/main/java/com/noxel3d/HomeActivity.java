package com.noxel3d;

import com.solractabmx.craft.R;
import android.app.Activity;
import android.app.AlertDialog;
import android.net.Uri;
import com.noxel3d.data.GameSettings;
import com.noxel3d.mod.ModFeature;
import com.noxel3d.mod.ModLoader;
import com.noxel3d.mod.ModRegistry;
import com.noxel3d.data.WorldSave;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.noxel3d.data.WorldStore;
import com.noxel3d.net.LanDiscovery;
import com.noxel3d.net.Protocol;
import com.noxel3d.world.TimeMode;
import com.noxel3d.world.WorldMode;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Single launcher screen. Create, Project, Multiplayer, Options and Settings are
 * panels shown one at a time in this activity instead of separate screens.
 */
public class HomeActivity extends Activity {

    private WorldStore store;
    private TextView modsInfo;
    private static final int REQ_PICK_MOD = 42;
    private View panelHome, panelCreate, panelProject, panelMulti, panelSettings;
    private View panelWorldSettings;
    private GameSettings gameSettings;
    private TextView[] lookChips, flyChips, fpsChips, hapticChips, renderDistanceChips;
    private TextView languageEs, languageEn;
    private EditText settingsName;
    private TextView settingsType, timeCycle, timeDayOnly, timeNight;
    private View currentPanel;
    private EditText worldNameInput;
    private TextView flatChip, terrainChip;
    private TextView emptyText, lanEmpty;
    private ArrayAdapter<String> adapter;
    private ArrayAdapter<String> lanAdapter;
    private String selectedWorld;
    private WorldMode selectedMode = WorldMode.FLAT;
    private boolean joinCreative = false;

    /**
     * Android 16 gives apps with internet access local network access automatically.
     * The runtime prompt only applies from Android 17 (SDK 37), so we ask from there.
     */
    private static final String LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK";
    private static final int REQ_LOCAL_NETWORK = 41;
    private Runnable pendingNetworkAction;

    private LanDiscovery discovery;
    private List<LanDiscovery.HostInfo> lanHosts = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshLan = new Runnable() {
        @Override
        public void run() {
            refreshLanList();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.noxel3d.content.Content.load(getApplicationContext());
        com.noxel3d.engine.model.Models.load(getApplicationContext());
        setContentView(R.layout.activity_home);
        WindowInsets2.apply(this);

        store = new WorldStore(this);
        panelHome = findViewById(R.id.panel_home);
        panelCreate = findViewById(R.id.panel_create);
        panelProject = findViewById(R.id.panel_project);
        panelMulti = findViewById(R.id.panel_multi);
        panelSettings = findViewById(R.id.panel_settings);
        panelWorldSettings = findViewById(R.id.panel_world_settings);
        gameSettings = new GameSettings(this);
        lookChips = new TextView[]{findViewById(R.id.set_look_low), findViewById(R.id.set_look_normal), findViewById(R.id.set_look_high)};
        flyChips = new TextView[]{findViewById(R.id.set_fly_slow), findViewById(R.id.set_fly_normal), findViewById(R.id.set_fly_fast)};
        fpsChips = new TextView[]{findViewById(R.id.set_fps_on), findViewById(R.id.set_fps_off)};
        hapticChips = new TextView[]{findViewById(R.id.set_haptics_on), findViewById(R.id.set_haptics_off)};
        renderDistanceChips = new TextView[]{findViewById(R.id.set_render_auto), findViewById(R.id.set_render_near), findViewById(R.id.set_render_normal), findViewById(R.id.set_render_far)};
        languageEs = findViewById(R.id.set_language_es);
        languageEn = findViewById(R.id.set_language_en);
        bindSettingChips();
        settingsName = findViewById(R.id.settings_name);
        settingsType = findViewById(R.id.settings_type);
        timeCycle = findViewById(R.id.time_cycle);
        timeDayOnly = findViewById(R.id.time_day_only);
        timeNight = findViewById(R.id.time_night);
        worldNameInput = findViewById(R.id.world_name);
        flatChip = findViewById(R.id.btn_mode_flat);
        terrainChip = findViewById(R.id.btn_mode_terrain);
        emptyText = findViewById(R.id.empty_text);
        lanEmpty = findViewById(R.id.lan_empty);

        // Each row plays the world; its Edit and Delete icons act on that world.
        adapter = new ArrayAdapter<String>(this, R.layout.row_world, R.id.row_name, new ArrayList<>()) {
            @Override
            public View getView(int position, View convertView, android.view.ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                String name = getItem(position);
                row.setOnClickListener(v -> playWorld(name));
                row.findViewById(R.id.row_edit).setOnClickListener(v -> {
                    selectedWorld = name;
                    openWorldSettings();
                });
                row.findViewById(R.id.row_delete).setOnClickListener(v -> {
                    selectedWorld = name;
                    confirmDeleteWorld();
                });
                return row;
            }
        };
        ListView list = findViewById(R.id.world_list);
        list.setAdapter(adapter);

        lanAdapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        ListView lanList = findViewById(R.id.lan_list);
        lanList.setAdapter(lanAdapter);
        lanList.setOnItemClickListener((parent, view, position, id) -> {
            if (position < lanHosts.size()) joinHost(lanHosts.get(position));
        });

        findViewById(R.id.btn_home_create).setOnClickListener(v -> {
            worldNameInput.setText("");
            selectMode(WorldMode.FLAT);
            showPanel(panelCreate);
        });
        findViewById(R.id.btn_home_project).setOnClickListener(v -> {
            refreshProjects();
            showPanel(panelProject);
        });
        findViewById(R.id.btn_home_multi).setOnClickListener(v -> showPanel(panelMulti));
        findViewById(R.id.btn_home_settings).setOnClickListener(v -> showPanel(panelSettings));

        findViewById(R.id.btn_back_create).setOnClickListener(v -> showPanel(panelHome));
        findViewById(R.id.btn_back_project).setOnClickListener(v -> showPanel(panelHome));
        findViewById(R.id.btn_back_multi).setOnClickListener(v -> showPanel(panelHome));
        findViewById(R.id.btn_back_settings).setOnClickListener(v -> showPanel(panelHome));

        flatChip.setOnClickListener(v -> selectMode(WorldMode.FLAT));
        terrainChip.setOnClickListener(v -> selectMode(WorldMode.TERRAIN));

        findViewById(R.id.btn_create_confirm).setOnClickListener(v -> createWorld());

        findViewById(R.id.btn_back_world_settings).setOnClickListener(v -> {
            refreshProjects();
            showPanel(panelProject);
        });
        findViewById(R.id.btn_rename).setOnClickListener(v -> renameWorld());
        timeCycle.setOnClickListener(v -> selectTime(TimeMode.CYCLE));
        timeDayOnly.setOnClickListener(v -> selectTime(TimeMode.DAY_ONLY));
        timeNight.setOnClickListener(v -> selectTime(TimeMode.NIGHT_ONLY));
        findViewById(R.id.btn_delete_world).setOnClickListener(v -> confirmDeleteWorld());

        findViewById(R.id.btn_join_creative).setOnClickListener(v -> joinCreative = true);
        findViewById(R.id.btn_join_survival).setOnClickListener(v -> joinCreative = false);

        if (ModFeature.ENABLED) {
            ModLoader.loadAll(this);
            modsInfo = findViewById(R.id.mods_info);
            findViewById(R.id.btn_install_mod).setOnClickListener(v -> pickModFile());
            findViewById(R.id.btn_remove_mods).setOnClickListener(v -> removeAllMods());
            refreshModsInfo();
        } else {
            // Modding is off: hide the Mods card in Settings. The code stays for later.
            android.view.View install = findViewById(R.id.btn_install_mod);
            if (install.getParent() instanceof android.view.View) {
                ((android.view.View) install.getParent()).setVisibility(android.view.View.GONE);
            }
        }
        showPanel(panelHome);
        requestNetworkAtStart();
    }

    /** Asks for local network access when the app opens (Android 17+ only). Quiet if declined. */
    private void requestNetworkAtStart() {
        if (Build.VERSION.SDK_INT < 37
                || checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        requestPermissions(new String[]{LOCAL_NETWORK}, REQ_LOCAL_NETWORK);
    }

    private void bindSettingChips() {
        for (int i = 0; i < lookChips.length; i++) {
            final int v = i;
            lookChips[i].setOnClickListener(x -> { gameSettings.setLookLevel(v); refreshSettingChips(); });
        }
        for (int i = 0; i < flyChips.length; i++) {
            final int v = i;
            flyChips[i].setOnClickListener(x -> { gameSettings.setFlyLevel(v); refreshSettingChips(); });
        }
        for (int i = 0; i < renderDistanceChips.length; i++) { final int distance = i == 0 ? 0 : i + 1; renderDistanceChips[i].setOnClickListener(x -> { gameSettings.setRenderDistance(distance); refreshSettingChips(); }); }
        fpsChips[0].setOnClickListener(x -> { gameSettings.setShowFps(true); refreshSettingChips(); });
        fpsChips[1].setOnClickListener(x -> { gameSettings.setShowFps(false); refreshSettingChips(); });
        hapticChips[0].setOnClickListener(x -> { gameSettings.setHaptics(true); refreshSettingChips(); });
        hapticChips[1].setOnClickListener(x -> { gameSettings.setHaptics(false); refreshSettingChips(); });
        languageEs.setOnClickListener(x -> changeLanguage("es"));
        languageEn.setOnClickListener(x -> changeLanguage("en"));
        refreshSettingChips();
    }

    private void refreshSettingChips() {
        for (int i = 0; i < lookChips.length; i++) lookChips[i].setSelected(gameSettings.lookLevel() == i);
        for (int i = 0; i < flyChips.length; i++) flyChips[i].setSelected(gameSettings.flyLevel() == i);
        for (int i = 0; i < renderDistanceChips.length; i++) renderDistanceChips[i].setSelected(gameSettings.renderDistance() == (i == 0 ? 0 : i + 1));
        fpsChips[0].setSelected(gameSettings.showFps());
        fpsChips[1].setSelected(!gameSettings.showFps());
        hapticChips[0].setSelected(gameSettings.haptics());
        hapticChips[1].setSelected(!gameSettings.haptics());
        languageEs.setSelected("es".equals(gameSettings.language()));
        languageEn.setSelected("en".equals(gameSettings.language()));
    }

    private void changeLanguage(String language) {
        if (language.equals(gameSettings.language())) return;
        gameSettings.setLanguage(language);
        recreate();
    }

    /** Shows the loaded mods and any errors, in the Settings screen. */
    private void refreshModsInfo() {
        java.util.List<String> lines = ModLoader.report();
        if (lines.isEmpty()) {
            modsInfo.setText(getString(R.string.no_mods));
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (String line : lines) sb.append(line).append('\n');
        sb.append(getString(R.string.mod_count, ModRegistry.entries().size()));
        modsInfo.setText(sb.toString());
    }

    private void pickModFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        startActivityForResult(i, REQ_PICK_MOD);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_MOD || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = uri.getLastPathSegment();
        if (name == null) name = "mod";
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[^A-Za-z0-9_.-]", "_");
        if (!name.endsWith(ModLoader.EXTENSION)) name = name + ModLoader.EXTENSION;

        try (InputStream in = getContentResolver().openInputStream(uri);
             OutputStream out = new FileOutputStream(new File(ModLoader.modsDir(this), name))) {
            if (in == null) throw new IOException("the file could not be opened");
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
        } catch (IOException e) {
            Toast.makeText(this, getString(R.string.could_not_copy_mod), Toast.LENGTH_LONG).show();
            return;
        }
        ModLoader.loadAll(this);
        refreshModsInfo();
        Toast.makeText(this, getString(R.string.installed, name), Toast.LENGTH_SHORT).show();
    }

    private void removeAllMods() {
        File[] files = ModLoader.modsDir(this).listFiles();
        if (files != null) {
            for (File f : files) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        ModLoader.loadAll(this);
        refreshModsInfo();
        Toast.makeText(this, getString(R.string.all_mods_removed), Toast.LENGTH_SHORT).show();
    }

    private void selectMode(WorldMode mode) {
        selectedMode = mode;
        flatChip.setSelected(mode == WorldMode.FLAT);
        terrainChip.setSelected(mode == WorldMode.TERRAIN);
    }

    private void showPanel(View panel) {
        View[] all = {panelHome, panelCreate, panelProject, panelMulti, panelSettings, panelWorldSettings};
        for (View v : all) {
            v.setVisibility(v == panel ? View.VISIBLE : View.GONE);
        }
        currentPanel = panel;

        if (panel == panelMulti) {
            ensureNetworkAccess(this::startLanSearch);
        } else {
            handler.removeCallbacks(refreshLan);
        }
    }

    private void startLanSearch() {
        if (discovery == null) discovery = new LanDiscovery();
        discovery.startListening();
        handler.removeCallbacks(refreshLan);
        handler.post(refreshLan);
    }

    /** Runs the action now if local network access is allowed; otherwise asks first. */
    private void ensureNetworkAccess(Runnable action) {
        if (Build.VERSION.SDK_INT < 37
                || checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED) {
            action.run();
            return;
        }
        pendingNetworkAction = action;
        requestPermissions(new String[]{LOCAL_NETWORK}, REQ_LOCAL_NETWORK);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_LOCAL_NETWORK || pendingNetworkAction == null) return;

        // Run the action either way. If the system blocks the network, the game
        // screen reports the connection error instead of stopping here.
        Runnable action = pendingNetworkAction;
        pendingNetworkAction = null;
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (!granted) {
            Toast.makeText(this, getString(R.string.local_network_denied),
                    Toast.LENGTH_SHORT).show();
        }
        action.run();
    }

    private void refreshLanList() {
        if (discovery == null) return;
        lanHosts = discovery.hosts();
        lanAdapter.clear();
        for (LanDiscovery.HostInfo h : lanHosts) {
            String mode = "terrain".equals(h.mode) ? getString(R.string.terrain) : getString(R.string.flat);
            lanAdapter.add(h.name + "  ·  " + mode + "  ·  " + h.address);
        }
        lanEmpty.setVisibility(lanHosts.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void joinHost(LanDiscovery.HostInfo host) {
        ensureNetworkAccess(() -> startActivity(new Intent(this, GameActivity.class)
                .putExtra(GameActivity.EXTRA_WORLD, host.name)
                .putExtra(GameActivity.EXTRA_JOIN_HOST, host.address)
                .putExtra(GameActivity.EXTRA_JOIN_PORT, host.port)
                .putExtra(GameActivity.EXTRA_MODE, joinCreative ? GameActivity.MODE_EDIT : GameActivity.MODE_PLAY)));
    }

    private void refreshProjects() {
        adapter.clear();
        adapter.addAll(store.list());
        emptyText.setVisibility(adapter.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void createWorld() {
        String name = WorldStore.clean(worldNameInput.getText().toString());
        if (name.isEmpty()) name = getString(R.string.new_world_default);
        if (!store.add(name, selectedMode)) {
            Toast.makeText(this, getString(R.string.world_exists), Toast.LENGTH_SHORT).show();
            return;
        }
        playWorld(name);
    }

    /** Plays a world at once, in the mode it was last played in (Survival unless changed in the pause menu). */
    private void playWorld(String name) {
        selectedWorld = name;
        boolean creative = store.isCreative(name);
        startActivity(new Intent(this, GameActivity.class)
                .putExtra(GameActivity.EXTRA_WORLD, name)
                .putExtra(GameActivity.EXTRA_WORLD_MODE, store.modeOf(name).key())
                .putExtra(GameActivity.EXTRA_TIME_MODE, store.timeOf(name).key())
                .putExtra(GameActivity.EXTRA_MODE, creative ? GameActivity.MODE_EDIT : GameActivity.MODE_PLAY));
    }

    private void openWorldSettings() {
        if (selectedWorld == null) return;
        settingsName.setText(selectedWorld);
        settingsType.setText(store.modeOf(selectedWorld) == WorldMode.TERRAIN ? getString(R.string.terrain_world) : getString(R.string.flat_world));
        showTimeChips(store.timeOf(selectedWorld));
        showPanel(panelWorldSettings);
    }

    private void selectTime(TimeMode time) {
        if (selectedWorld == null) return;
        store.setTime(selectedWorld, time);
        showTimeChips(time);
    }

    private void showTimeChips(TimeMode time) {
        timeCycle.setSelected(time == TimeMode.CYCLE);
        timeDayOnly.setSelected(time == TimeMode.DAY_ONLY);
        timeNight.setSelected(time == TimeMode.NIGHT_ONLY);
    }

    private void renameWorld() {
        if (selectedWorld == null) return;
        String newName = WorldStore.clean(settingsName.getText().toString());
        if (newName.isEmpty()) {
            Toast.makeText(this, getString(R.string.enter_name), Toast.LENGTH_SHORT).show();
            return;
        }
        if (newName.equals(selectedWorld)) return;
        if (!store.rename(selectedWorld, newName)) {
            Toast.makeText(this, getString(R.string.world_exists), Toast.LENGTH_SHORT).show();
            return;
        }
        WorldSave.rename(this, selectedWorld, newName);
        selectedWorld = newName;
        Toast.makeText(this, getString(R.string.renamed), Toast.LENGTH_SHORT).show();
    }

    private void confirmDeleteWorld() {
        if (selectedWorld == null) return;
        final String name = selectedWorld;
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_world_title)
                .setMessage(getString(R.string.delete_world_message, name))
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    store.delete(name);
                    WorldSave.delete(this, name);
                    selectedWorld = null;
                    refreshProjects();
                    showPanel(panelProject);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(refreshLan);
        if (discovery != null) discovery.stop();
    }

    @Override
    public void onBackPressed() {
        if (currentPanel != null && currentPanel != panelHome) {
            showPanel(panelHome);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        com.noxel3d.ui.UiSound.onTouch(getWindow().getDecorView(), ev);
        return super.dispatchTouchEvent(ev);
    }
}
