package com.noxel3d;

import com.solractabmx.craft.R;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.opengl.GLSurfaceView;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.text.SpannableStringBuilder;
import android.text.Spannable;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.noxel3d.crafting.Recipe;
import com.noxel3d.crafting.Recipes;
import com.noxel3d.data.GameSettings;
import com.noxel3d.data.WorldSave;
import com.noxel3d.engine.camera.Camera;
import com.noxel3d.inventory.BlockIcons;
import com.noxel3d.inventory.InventoryModel;
import com.noxel3d.world.BlockType;
import com.noxel3d.engine.input.ActionController;
import com.noxel3d.engine.input.DpadController;
import com.noxel3d.engine.input.TouchLookController;
import com.noxel3d.engine.render.NoxelRenderer;
import com.noxel3d.net.GameClient;
import com.noxel3d.net.GameServer;
import com.noxel3d.net.LanDiscovery;
import com.noxel3d.net.MultiplayerSession;
import com.noxel3d.net.Protocol;
import com.noxel3d.world.PerlinNoise;
import com.noxel3d.world.World;
import com.noxel3d.world.WorldRestoreTask;
import com.noxel3d.world.TimeMode;
import com.noxel3d.world.WorldMode;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Runs the 3D view. Single player, hosting a LAN world, or joining one.
 * Mode "edit" is Creative (fly); mode "play" is Survival (walk).
 */
public class GameActivity extends Activity {

    public static final String EXTRA_WORLD = "world";
    public static final String EXTRA_MODE = "mode";
    public static final String EXTRA_WORLD_MODE = "worldMode";
    public static final String EXTRA_HOST = "host";
    public static final String EXTRA_TIME_MODE = "timeMode";
    public static final String EXTRA_JOIN_HOST = "joinHost";
    public static final String EXTRA_JOIN_PORT = "joinPort";
    public static final String MODE_EDIT = "edit";
    public static final String MODE_PLAY = "play";
    public static final String MODE_DEBUG = "debug";

    private GLSurfaceView glView;
    private Camera camera;
    private DpadController dpad;
    private ActionController actions;
    private TextView hud;
    private TextView fpsView;
    private String worldName = "World";
    private boolean walking;
    private boolean rendererStarted;

    private MultiplayerSession session;
    private GameServer server;
    private GameClient client;
    private LanDiscovery beacon;
    private World world;
    private GameSettings settings;
    private NoxelRenderer renderer;
    private boolean sprinting;
    private boolean paused;
    /** Debug mode: everything unlocked and extra detail on screen. */
    private boolean debug;
    /** Survival state: food (0 to 20), stamina (0 to 10), and the timers behind regen and hunger. */
    private static final float MAX_FOOD = 20f;
    private static final float MAX_STAMINA = 10f;
    private static final float TICK_SECONDS = 0.1f;
    private static final long TICK_MS = 100L;
    private static final long REGEN_DELAY_MS = 6000L;
    private float food = MAX_FOOD;
    private float stamina = MAX_STAMINA;
    private float regenTimer;
    private float starveTimer;
    private long lastHurtMs;
    private com.noxel3d.ui.HealthBar foodBar;
    private com.noxel3d.ui.HealthBar staminaBar;
    private final Runnable survivalTicker = new Runnable() {
        @Override
        public void run() {
            tickSurvival();
            uiHandler.postDelayed(this, TICK_MS);
        }
    };
    /** The blocks offered by the palette in this mode. */
    private byte[] palette = BlockType.creativePalette();
    /** Player health. Starts full; the bar above the hotbar shows it. */
    private static final int MAX_HEALTH = 20;
    private int health = MAX_HEALTH;
    private View damageFlash;
    private com.noxel3d.ui.HealthBar healthBar;

    /** Crafting grid: six slots on a second inventory model, reusing the stack rules. */
    private InventoryModel craft;
    private SlotView[] craftSlots;
    private SlotView resultSlot;
    private SlotView dragView;
    /** Last touch position on screen, so a drag starts under the finger. */
    private float touchRawX, touchRawY;
    private TextView craftStatus;
    /** How many items a drag takes from a stack: a number, or PICK_HALF / PICK_ALL. */
    private static final int PICK_ONE = 1;
    private static final int PICK_HALF = -1;
    private static final int PICK_ALL = -2;
    private int pickMode = PICK_ALL;
    private TextView[] pickChips;
    private com.noxel3d.ui.DebugRadar debugRadar;
    private final Runnable radarTicker = new Runnable() {
        @Override
        public void run() {
            if (renderer != null && debugRadar != null) {
                com.noxel3d.engine.render.DebugSnapshot s = renderer.debugSnapshot();
                if (s != null) debugRadar.setSnapshot(s);
            }
            uiHandler.postDelayed(this, 200);
        }
    };
    private InventoryModel dragFrom;
    private int dragIndex;
    /** The stack the player is holding after a long press (type -1 means nothing held). */
    private int cursorType = -1;
    private int cursorCount;
    private View pauseRoot;
    private View gameSettingsRoot;
    private TextView performanceOverlay;
    private TextView performanceMenuItem;
    private final Runnable performanceTicker = new Runnable() {
        @Override public void run() {
            if (performanceOverlay == null || performanceOverlay.getVisibility() != View.VISIBLE) return;
            if (renderer != null) performanceOverlay.setText(renderer.performanceText() + ("en".equals(settings.language()) ? "\n\nTap to hide" : "\n\nToca para ocultar"));
            uiHandler.postDelayed(this, 500L);
        }
    };
    private TextView[] gLook, gFly, gFps, gHaptics, gLight;
    private TimeMode timeMode = TimeMode.CYCLE;
    private WorldSave save;
    /** Serializes autosaves and lifecycle saves so an older snapshot cannot overwrite a newer one. */
    private final ExecutorService saveExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "solracraft-save");
        t.setDaemon(true);
        return t;
    });
    private byte[] savedTypes;
    private int[] savedCounts;
    private int[] savedWear;
    /** A save read before the renderer exists: its dropped items are restored when it is made. */
    private WorldSave.Data loadedData;
    private WorldRestoreTask restoreTask;
    private Map<Long, Byte> pendingRestoreEdits;
    private volatile boolean worldRestoreInProgress;

    private InventoryModel inventory;
    private SlotView[] hotbarSlots;
    private SlotView[] gridSlots;
    private View inventoryRoot;
    private int shownVersion = -1;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private static final long AUTOSAVE_MS = 60_000L;
    private final Runnable autoSave = new Runnable() {
        @Override
        public void run() {
            saveProgress();
            uiHandler.postDelayed(this, AUTOSAVE_MS);
        }
    };
    private final Runnable inventoryRefresh = new Runnable() {
        @Override
        public void run() {
            if (inventory.version() != shownVersion) updateInventorySlots();
            uiHandler.postDelayed(this, 200);
        }
    };

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.noxel3d.content.Content.load(getApplicationContext());
        com.noxel3d.audio.SoundPlayer.init(getApplicationContext());
        journey = com.noxel3d.journey.JourneyLoader.load(getApplicationContext(), this::journeyUnlocked);
        uiHandler.post(journeyTicker);
        com.noxel3d.engine.model.Models.load(getApplicationContext());
        setContentView(R.layout.activity_game);
        WindowInsets2.apply(this);

        Intent in = getIntent();
        String name = in.getStringExtra(EXTRA_WORLD);
        if (name != null) worldName = name;
        walking = MODE_PLAY.equals(in.getStringExtra(EXTRA_MODE));
        debug = MODE_DEBUG.equals(in.getStringExtra(EXTRA_MODE));
        timeMode = TimeMode.fromKey(in.getStringExtra(EXTRA_TIME_MODE));
        inventory = new InventoryModel(!walking);
        if (debug) {
            palette = BlockType.debugPalette();
            for (int i = 0; i < InventoryModel.HOTBAR; i++) inventory.setPalette(i, BlockType.debugPalette()[i]);
        }

        camera = new Camera(8f, World.SURFACE_Y + 3f, 16f);
        settings = new GameSettings(this);
        camera.setLookScale(settings.lookScale());
        camera.setFlySpeedScale(settings.flyScale());

        dpad = new DpadController();
        dpad.bind(
                findViewById(R.id.btn_up),
                findViewById(R.id.btn_down),
                findViewById(R.id.btn_left),
                findViewById(R.id.btn_right),
                findViewById(R.id.btn_rise),
                findViewById(R.id.btn_descend));

        if (walking) {
            ((ImageButton) findViewById(R.id.btn_rise)).setContentDescription(getString(R.string.jump));
            findViewById(R.id.btn_descend).setVisibility(View.GONE);
        }

        actions = new ActionController();
        hud = findViewById(R.id.hud_coords);
        fpsView = findViewById(R.id.fps_text);
        fpsView.setVisibility(settings.showFps() ? View.VISIBLE : View.GONE);
        if (walking) {
            // In Survival the centre of the D-pad toggles sprinting.
            View hub = findViewById(R.id.dpad_hub);
            hub.setClickable(true);
            hub.setAlpha(0.5f);
            hub.setOnClickListener(v -> {
                sprinting = !sprinting;
                v.setAlpha(sprinting ? 1f : 0.5f);
                if (renderer != null) renderer.setSprint(sprinting);
            });
        }
        setupInventoryUi();
        setupPauseMenu();
        healthBar = findViewById(R.id.health_bar);
        if (debug) {
            debugRadar = findViewById(R.id.debug_radar);
            debugRadar.setVisibility(View.VISIBLE);
            uiHandler.post(radarTicker);
        }
        damageFlash = findViewById(R.id.damage_flash);
        wakeControls();
        if (walking) {
            foodBar = findViewById(R.id.food_bar);
            staminaBar = findViewById(R.id.stamina_bar);
            foodBar.setStyle(0xFFE8892B, false);
            staminaBar.setStyle(0xFF4CAF50, false);
            foodBar.setVisibility(View.VISIBLE);
            uiHandler.post(survivalTicker);
        }
        uiHandler.post(craftTicker);
        healthBar.setHealth(health, MAX_HEALTH);
        uiHandler.post(inventoryRefresh);
        uiHandler.postDelayed(autoSave, AUTOSAVE_MS);

        glView = findViewById(R.id.gl_surface);
        setupPerformanceMonitorUi();
        glView.setEGLContextClientVersion(3);
        glView.setPreserveEGLContextOnPause(true);
        glView.setOnTouchListener(new TouchLookController(camera, actions, false));

        // The break button: hold to break, drag to look around while breaking.
        final TouchLookController breakTouch = new TouchLookController(camera, actions, true);
        findViewById(R.id.btn_break).setOnTouchListener((v, e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) v.setPressed(true);
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) v.setPressed(false);
            return breakTouch.onTouch(v, e);
        });

        String joinHost = in.getStringExtra(EXTRA_JOIN_HOST);
        if (joinHost != null) {
            hud.setText(getString(R.string.connecting_to, joinHost));
            joinGame(joinHost, in.getIntExtra(EXTRA_JOIN_PORT, Protocol.GAME_PORT));
            return;
        }

        WorldMode worldMode = WorldMode.fromKey(in.getStringExtra(EXTRA_WORLD_MODE));
        long seed = PerlinNoise.seedFromName(worldName);
        world = new World(worldMode, seed);
        loadProgress();

        if (in.getBooleanExtra(EXTRA_HOST, false)) {
            session = new MultiplayerSession();
            hostGame(world, worldMode);
        }
        startRenderer(world, session);
    }

    /** Opens the LAN port and announces the world. All network setup runs off the UI thread. */
    private void hostGame(World world, WorldMode worldMode) {
        final GameServer s = new GameServer(session, world, worldName, worldMode.key(),
                PerlinNoise.seedFromName(worldName), "Host");
        server = s;
        session.setServer(s);

        final String name = worldName;
        final String key = worldMode.key();
        new Thread(() -> {
            try {
                beacon = new LanDiscovery();
                beacon.startBeacon(name, key, Protocol.GAME_PORT);
                s.start();
            } catch (IOException e) {
                runOnUiThread(() -> Toast.makeText(GameActivity.this,
                        getString(R.string.lan_port_error), Toast.LENGTH_LONG).show());
            } catch (RuntimeException e) {
                runOnUiThread(() -> Toast.makeText(GameActivity.this,
                        getString(R.string.hosting_failed, e.getMessage()), Toast.LENGTH_LONG).show());
            }
        }, "noxel-host-start").start();
    }

    /** Connects and reads the world info, then starts the renderer on the UI thread. */
    private void joinGame(String host, int port) {
        session = new MultiplayerSession();
        client = new GameClient(session);
        final MultiplayerSession s = session;
        final GameClient c = client;

        new Thread(() -> {
            try {
                c.connect(host, port, "Player");
                runOnUiThread(() -> {
                    worldName = c.worldName;
                    world = new World(WorldMode.fromKey(c.modeKey), c.seed);
                    s.enqueueEdits(c.edits);
                    startRenderer(world, s);
                });
            } catch (IOException e) {
                runOnUiThread(() -> {
                    hud.setText(getString(R.string.could_not_connect_to, host));
                    Toast.makeText(this, getString(R.string.could_not_connect),
                            Toast.LENGTH_LONG).show();
                });
            }
        }, "noxel-connect").start();
    }

    private void startRenderer(World world, MultiplayerSession sess) {
        renderer = new NoxelRenderer(camera, dpad, actions,
                text -> hud.post(() -> hud.setText(formatHud(debug ? worldName : null, text))),
                fps -> fpsView.post(() -> showFps(fpsView, fps)),
                walking, world, sess, inventory, timeMode, settings.renderDistance());
        renderer.setJourney(journey);
        renderer.setPerformanceMonitoring(settings.showPerformanceMonitor());
        renderer.setLighting(settings.lighting());
        if (loadedData != null) {
            renderer.restoreDrops(loadedData.drops);
            loadedData = null;
        }
        renderer.setOnBlockChanged(() -> runOnUiThread(() -> {
            if (settings.haptics()) glView.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
        }));
        renderer.setSprint(sprinting);
        renderer.setDebug(debug);
        renderer.setOnEat(amount -> runOnUiThread(() -> {
            food = Math.min(MAX_FOOD, food + amount);
            syncSurvivalBars();
        }));
        renderer.setOnDamage(d -> runOnUiThread(() -> applyDamage(d)));
        glView.setRenderer(renderer);
        // Must come after setRenderer, or GLSurfaceView throws.
        glView.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        glView.onResume();
        rendererStarted = true;
        if (pendingRestoreEdits != null && !pendingRestoreEdits.isEmpty()) {
            worldRestoreInProgress = true;
            restoreTask = new WorldRestoreTask(world, renderer::queueWorldTask, pendingRestoreEdits,
                    completed -> worldRestoreInProgress = !completed);
            restoreTask.start();
            pendingRestoreEdits = null;
        }
    }

    private static final Pattern AXIS = Pattern.compile("(?<=^|\\s)[XYZ](?=\\s)");

    /**
     * Styled HUD card: world name, mode badge, axis letters dimmed, values bright,
     * origin and LAN lines muted. status is "MODE\n coords \n origin [\n LAN]".
     */
    /**
     * The top-left readout. Creative and Survival show only the position. Debug also shows
     * the name, mode, heading and details, styled by line.
     */
    private CharSequence formatHud(String worldName, String status) {
        String[] lines = status.split("\n");
        SpannableStringBuilder sb = new SpannableStringBuilder();
        boolean first = true;
        if (worldName != null) {
            sb.append(worldName);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            first = false;
        }
        for (String line : lines) {
            if (line.startsWith("Origin")) continue;
            if (!first) sb.append("\n");
            first = false;
            String displayLine = line;
            if (line.equals("SURVIVAL")) displayLine = getString(R.string.survival);
            else if (line.equals("CREATIVE")) displayLine = getString(R.string.creative);
            else if (line.equals("DEBUG")) displayLine = getString(R.string.debug);
            else if (line.startsWith("Facing")) displayLine = getString(R.string.facing) + line.substring("Facing".length());
            int start = sb.length();
            sb.append(displayLine);
            int end = sb.length();

            if (line.equals("SURVIVAL") || line.equals("CREATIVE") || line.equals("DEBUG")) {
                int color;
                if (line.equals("SURVIVAL")) color = Color.parseColor("#7CFC8A");
                else if (line.equals("CREATIVE")) color = Color.parseColor("#FFD166");
                else color = Color.parseColor("#FF7AE0");
                sb.setSpan(new ForegroundColorSpan(color), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (line.startsWith("Facing")) {
                sb.setSpan(new ForegroundColorSpan(Color.WHITE), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (line.startsWith("LAN")) {
                sb.setSpan(new ForegroundColorSpan(Color.parseColor("#9FD8FF")), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                Matcher m = AXIS.matcher(line);
                while (m.find()) {
                    sb.setSpan(new ForegroundColorSpan(Color.parseColor("#9FD8FF")),
                            start + m.start(), start + m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sb.setSpan(new StyleSpan(Typeface.BOLD),
                            start + m.start(), start + m.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return sb;
    }

    /** Restarts this world in another mode, or hosting it. Saves first. */
    private com.noxel3d.journey.Journey journey;

    /** Tells the player a goal was reached. Called from the rendering thread. */
    private void journeyUnlocked(String title) {
        runOnUiThread(() -> Toast.makeText(this, getString(R.string.journey, title), Toast.LENGTH_LONG).show());
    }

    /** Once a second: owning an item counts for goals. */
    private final Runnable journeyTicker = new Runnable() {
        @Override
        public void run() {
            if (journey != null) {
                for (int i = 0; i < InventoryModel.SLOTS; i++) {
                    if (inventory.countAt(i) > 0) {
                        journey.event("own", com.noxel3d.world.BlockType.nameOf(inventory.typeAt(i)));
                    }
                }
            }
            uiHandler.postDelayed(this, 1000L);
        }
    };

    private void restartWith(String mode, boolean host) {
        saveProgress(true);
        Intent next = new Intent(this, GameActivity.class).putExtras(getIntent());
        next.putExtra(EXTRA_MODE, mode);
        next.putExtra(EXTRA_HOST, host);
        startActivity(next);
        finish();
    }

    private void switchMode() {
        Intent in = getIntent();
        if (in.getStringExtra(EXTRA_JOIN_HOST) != null) {
            Toast.makeText(this, getString(R.string.leave_lan_mode), Toast.LENGTH_SHORT).show();
            return;
        }
        if (in.getBooleanExtra(EXTRA_HOST, false)) {
            Toast.makeText(this, getString(R.string.stop_hosting_mode), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean creativeNow = inventory.isCreative();
        new com.noxel3d.data.WorldStore(this).setCreative(in.getStringExtra(EXTRA_WORLD), !creativeNow);
        restartWith(creativeNow ? MODE_PLAY : MODE_EDIT, false);
    }

    private void hostFromPause() {
        Intent in = getIntent();
        if (in.getStringExtra(EXTRA_JOIN_HOST) != null || in.getBooleanExtra(EXTRA_HOST, false)) {
            Toast.makeText(this, getString(R.string.already_lan), Toast.LENGTH_SHORT).show();
            return;
        }
        restartWith(MODE_PLAY, true);
    }

    private void setupPauseMenu() {
        pauseRoot = findViewById(R.id.pause_root);
        gameSettingsRoot = findViewById(R.id.game_settings_root);

        findViewById(R.id.btn_pause).setOnClickListener(v -> pauseGame());
        findViewById(R.id.btn_resume).setOnClickListener(v -> resumeGame());
        findViewById(R.id.btn_pause_settings).setOnClickListener(v -> {
            pauseRoot.setVisibility(View.GONE);
            gameSettingsRoot.setVisibility(View.VISIBLE);
        });
        findViewById(R.id.btn_game_settings_back).setOnClickListener(v -> {
            gameSettingsRoot.setVisibility(View.GONE);
            pauseRoot.setVisibility(View.VISIBLE);
        });
        findViewById(R.id.btn_exit).setOnClickListener(v -> finish());
        findViewById(R.id.btn_pause_mode).setOnClickListener(v -> switchMode());
        findViewById(R.id.btn_pause_host).setOnClickListener(v -> hostFromPause());
        findViewById(R.id.btn_pause_debug).setOnClickListener(v -> restartWith(MODE_DEBUG, false));

        android.widget.FrameLayout pauseContainer = (android.widget.FrameLayout) pauseRoot;
        LinearLayout pauseCard = (LinearLayout) pauseContainer.getChildAt(0);
        android.widget.ScrollView pauseScroll = (android.widget.ScrollView) pauseCard.getChildAt(1);
        LinearLayout pauseItems = (LinearLayout) pauseScroll.getChildAt(0);
        performanceMenuItem = new TextView(this);
        performanceMenuItem.setTag("ui_button");
        performanceMenuItem.setTextColor(Color.WHITE);
        performanceMenuItem.setTextSize(15f);
        performanceMenuItem.setGravity(Gravity.CENTER_VERTICAL);
        performanceMenuItem.setPadding(dp(12), dp(12), dp(12), dp(12));
        performanceMenuItem.setOnClickListener(v -> {
            boolean show = performanceOverlay == null || performanceOverlay.getVisibility() != View.VISIBLE;
            setPerformanceMonitorVisible(show);
            if (show) resumeGame();
        });
        pauseItems.addView(performanceMenuItem, Math.max(0, pauseItems.getChildCount() - 1));
        refreshPerformanceMenuItem();

        gLook = new TextView[]{findViewById(R.id.g_look_low), findViewById(R.id.g_look_normal), findViewById(R.id.g_look_high)};
        gFly = new TextView[]{findViewById(R.id.g_fly_slow), findViewById(R.id.g_fly_normal), findViewById(R.id.g_fly_fast)};
        gFps = new TextView[]{findViewById(R.id.g_fps_on), findViewById(R.id.g_fps_off)};
        gHaptics = new TextView[]{findViewById(R.id.g_haptics_on), findViewById(R.id.g_haptics_off)};
        gLight = new TextView[]{findViewById(R.id.g_light_on), findViewById(R.id.g_light_off)};

        for (int i = 0; i < gLook.length; i++) {
            final int v = i;
            gLook[i].setOnClickListener(x -> {
                settings.setLookLevel(v);
                camera.setLookScale(settings.lookScale());
                refreshGameChips();
            });
        }
        for (int i = 0; i < gFly.length; i++) {
            final int v = i;
            gFly[i].setOnClickListener(x -> {
                settings.setFlyLevel(v);
                camera.setFlySpeedScale(settings.flyScale());
                refreshGameChips();
            });
        }
        gFps[0].setOnClickListener(x -> { settings.setShowFps(true); fpsView.setVisibility(View.VISIBLE); refreshGameChips(); });
        gFps[1].setOnClickListener(x -> { settings.setShowFps(false); fpsView.setVisibility(View.GONE); refreshGameChips(); });
        gHaptics[0].setOnClickListener(x -> { settings.setHaptics(true); refreshGameChips(); });
        gHaptics[1].setOnClickListener(x -> { settings.setHaptics(false); refreshGameChips(); });
        gLight[0].setOnClickListener(x -> { setLighting(true); refreshGameChips(); });
        gLight[1].setOnClickListener(x -> { setLighting(false); refreshGameChips(); });
        refreshGameChips();
    }

    private void setupPerformanceMonitorUi() {
        FrameLayout gameRoot = (FrameLayout) glView.getParent();
        performanceOverlay = new TextView(this);
        performanceOverlay.setTextColor(Color.WHITE);
        performanceOverlay.setTextSize(11f);
        performanceOverlay.setTypeface(Typeface.MONOSPACE);
        performanceOverlay.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xE61A2430);
        panel.setCornerRadius(dp(12));
        panel.setStroke(dp(1), 0x667CFC8A);
        performanceOverlay.setBackground(panel);
        performanceOverlay.setClickable(true);
        performanceOverlay.setOnClickListener(v -> setPerformanceMonitorVisible(false));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                Math.min(dp(310), getResources().getDisplayMetrics().widthPixels - dp(24)),
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
        lp.setMargins(dp(8), dp(42), dp(8), dp(8));
        gameRoot.addView(performanceOverlay, lp);
        setPerformanceMonitorVisible(settings.showPerformanceMonitor());
    }

    private void setPerformanceMonitorVisible(boolean visible) {
        if (performanceOverlay == null) return;
        settings.setShowPerformanceMonitor(visible);
        if (renderer != null) renderer.setPerformanceMonitoring(visible);
        performanceOverlay.setVisibility(visible ? View.VISIBLE : View.GONE);
        uiHandler.removeCallbacks(performanceTicker);
        if (visible) {
            if (renderer != null) performanceOverlay.setText(renderer.performanceText() + ("en".equals(settings.language()) ? "\n\nTap to hide" : "\n\nToca para ocultar"));
            uiHandler.postDelayed(performanceTicker, 500L);
        }
        refreshPerformanceMenuItem();
    }

    private void refreshPerformanceMenuItem() {
        if (performanceMenuItem == null || settings == null) return;
        boolean english = "en".equals(settings.language());
        boolean visible = settings.showPerformanceMonitor();
        performanceMenuItem.setText(english
                ? (visible ? "Hide performance monitor" : "Show performance monitor")
                : (visible ? "Ocultar monitor de rendimiento" : "Mostrar monitor de rendimiento"));
    }

    /** Turns lighting on or off, for the next frame and for later games. */
    private void setLighting(boolean on) {
        settings.setLighting(on);
        if (renderer != null) renderer.setLighting(on);
    }

    private void refreshGameChips() {
        for (int i = 0; i < gLook.length; i++) gLook[i].setSelected(settings.lookLevel() == i);
        for (int i = 0; i < gFly.length; i++) gFly[i].setSelected(settings.flyLevel() == i);
        gFps[0].setSelected(settings.showFps());
        gFps[1].setSelected(!settings.showFps());
        gHaptics[0].setSelected(settings.haptics());
        gHaptics[1].setSelected(!settings.haptics());
        gLight[0].setSelected(settings.lighting());
        gLight[1].setSelected(!settings.lighting());
    }

    /** Freezes the game: the GL thread stops, so nothing moves or breaks. Progress is saved. */
    private void pauseGame() {
        if (paused) return;
        paused = true;
        com.noxel3d.audio.SoundPlayer.stopLoop();
        ((TextView) findViewById(R.id.btn_pause_mode)).setText(
                inventory.isCreative() ? getString(R.string.switch_to_survival) : getString(R.string.switch_creative));
        pauseRoot.setVisibility(View.VISIBLE);
        returnCraftItems();
        saveProgress(true);
        if (rendererStarted) glView.onPause();
    }

    private void resumeGame() {
        paused = false;
        pauseRoot.setVisibility(View.GONE);
        gameSettingsRoot.setVisibility(View.GONE);
        if (rendererStarted) glView.onResume();
    }

    /** Back closes the top layer first: inventory, then settings, then the pause menu. */
    @Override
    public void onBackPressed() {
        if (inventoryRoot != null && inventoryRoot.getVisibility() == View.VISIBLE) {
            setInventoryOpen(false);
        } else if (gameSettingsRoot != null && gameSettingsRoot.getVisibility() == View.VISIBLE) {
            gameSettingsRoot.setVisibility(View.GONE);
            pauseRoot.setVisibility(View.VISIBLE);
        } else if (paused) {
            resumeGame();
        } else {
            pauseGame();
        }
    }

    private boolean craftReady;
    /** The recipe being crafted and how many inputs it uses. A change restarts the craft. */
    private Recipe craftRecipe;
    private int craftUnits;
    private final Runnable craftTicker = new Runnable() {
        @Override
        public void run() {
            updateCraft();
            uiHandler.postDelayed(this, 100);
        }
    };

    private static final long CONTROLS_IDLE_MS = 3000L;
    private static final float CONTROLS_IDLE_ALPHA = 0.35f;

    private View[] controls() {
        return new View[]{
                findViewById(R.id.hud_dpad), findViewById(R.id.hud_rise),
                findViewById(R.id.hud_break), findViewById(R.id.hotbar),
                findViewById(R.id.health_bar)
        };
    }

    /** Brings the controls back to full strength and restarts the idle timer. */
    private void wakeControls() {
        for (View v : controls()) {
            v.animate().cancel();
            v.animate().alpha(1f).setDuration(150).start();
        }
        uiHandler.removeCallbacks(fadeControls);
        uiHandler.postDelayed(fadeControls, CONTROLS_IDLE_MS);
    }

    private final Runnable fadeControls = () -> {
        for (View v : controls()) {
            v.animate().cancel();
            v.animate().alpha(CONTROLS_IDLE_ALPHA).setDuration(600).start();
        }
    };

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) wakeControls();
        com.noxel3d.ui.UiSound.onTouch(getWindow().getDecorView(), ev);
        return super.dispatchTouchEvent(ev);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    /** One inventory slot: a rounded box, a 3D block icon, and a stack count. */
    /** Blocks offered in Creative. */

    private static final class SlotView {
        final FrameLayout root;
        final ImageView icon;
        final TextView count;

        SlotView(FrameLayout root, ImageView icon, TextView count) {
            this.root = root;
            this.icon = icon;
            this.count = count;
        }
    }

    private void setupInventoryUi() {
        LinearLayout hotbarRow = findViewById(R.id.hotbar);
        hotbarSlots = new SlotView[InventoryModel.HOTBAR];
        for (int i = 0; i < InventoryModel.HOTBAR; i++) {
            final int index = i;
            hotbarSlots[i] = makeSlot();
            bindSlot(hotbarSlots[i].root, inventory, index, () -> {
                inventory.setSelected(index);
                updateInventorySlots();
            }, false);
            hotbarRow.addView(hotbarSlots[i].root, slotParams(dp(38)));
        }

        ImageButton chest = new ImageButton(this);
        chest.setImageResource(R.drawable.ic_chest);
        chest.setBackgroundResource(R.drawable.dpad_button);
        chest.setColorFilter(Color.WHITE);
        chest.setScaleType(ImageView.ScaleType.FIT_CENTER);
        chest.setPadding(dp(7), dp(7), dp(7), dp(7));
        chest.setContentDescription(getString(R.string.open_inventory));
        chest.setTag("ui_button");
        chest.setOnClickListener(v -> setInventoryOpen(true));
        hotbarRow.addView(chest, slotParams(dp(38)));

        inventoryRoot = findViewById(R.id.inventory_root);
        dragView = makeSlot();
        dragView.root.setVisibility(View.GONE);
        ((FrameLayout) inventoryRoot).addView(dragView.root, new FrameLayout.LayoutParams(dp(44), dp(44)));

        GridLayout grid = findViewById(R.id.inventory_grid);
        gridSlots = new SlotView[InventoryModel.SLOTS];
        for (int i = 0; i < InventoryModel.SLOTS; i++) {
            final int gridIndex = i;
            gridSlots[i] = makeSlot();
            bindSlot(gridSlots[i].root, inventory, gridIndex, () -> onGridTap(gridIndex), true);
            grid.addView(gridSlots[i].root, slotParams(dp(52)));
        }

        craft = new InventoryModel(false);
        GridLayout craftGrid = findViewById(R.id.craft_grid);
        craftSlots = new SlotView[9];
        for (int j = 0; j < craftSlots.length; j++) {
            final int craftIndex = j;
            craftSlots[j] = makeSlot();
            bindSlot(craftSlots[j].root, craft, craftIndex, () -> {
                tapSlot(craft, craftIndex, true);
                updateInventorySlots();
            }, true);
            craftGrid.addView(craftSlots[j].root, slotParams(dp(40)));
        }
        resultSlot = makeSlot();
        ((FrameLayout) findViewById(R.id.craft_result)).addView(
                resultSlot.root, new FrameLayout.LayoutParams(dp(56), dp(56)));
        resultSlot.root.setOnClickListener(v -> takeCraftResult());
        craftStatus = findViewById(R.id.craft_status);
        pickChips = new TextView[]{findViewById(R.id.pick_one), findViewById(R.id.pick_half), findViewById(R.id.pick_all)};
        findViewById(R.id.pick_one).setOnClickListener(v -> setPickMode(PICK_ONE));
        findViewById(R.id.pick_half).setOnClickListener(v -> setPickMode(PICK_HALF));
        findViewById(R.id.pick_all).setOnClickListener(v -> setPickMode(PICK_ALL));
        refreshPickChips();
        if (inventory.isCreative()) findViewById(R.id.craft_column).setVisibility(View.GONE);

        findViewById(R.id.btn_inventory_close).setOnClickListener(v -> setInventoryOpen(false));
        updateInventorySlots();
    }

    /**
     * Touch rules for a slot. A short tap runs tap. Holding still for a moment picks the
     * stack up; dragging then moves it, and releasing drops it on a slot (or back where it
     * came from). Dragging is for Survival only.
     */
    /** How long a slot must be held before a drag starts. Longer means fewer accidental drags. */
    private static final int DRAG_HOLD_MS = 450;

    private void bindSlot(View root, InventoryModel model, int index, Runnable tap, boolean draggable) {
        root.setOnClickListener(v -> tap.run());
        root.setOnTouchListener(new View.OnTouchListener() {
            private boolean down;
            private boolean dragging;
            private float startX, startY;
            private final Runnable startDrag = () -> {
                if (down && !dragging && !inventory.isCreative()
                        && model.countAt(index) > 0 && cursorType < 0) {
                    dragging = true;
                    beginDrag(model, index);
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                touchRawX = e.getRawX();
                touchRawY = e.getRawY();
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        down = true;
                        dragging = false;
                        startX = e.getRawX();
                        startY = e.getRawY();
                        v.postDelayed(startDrag, DRAG_HOLD_MS);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (dragging) {
                            moveDrag(e.getRawX(), e.getRawY());
                        } else if (down) {
                            float dx = e.getRawX() - startX;
                            float dy = e.getRawY() - startY;
                            if (dx * dx + dy * dy > dp(12) * dp(12)) v.removeCallbacks(startDrag);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.removeCallbacks(startDrag);
                        if (dragging) {
                            endDrag(e.getRawX(), e.getRawY());
                        } else if (down) {
                            v.performClick();
                        }
                        down = false;
                        dragging = false;
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        v.removeCallbacks(startDrag);
                        if (dragging) endDrag(-1f, -1f);
                        down = false;
                        dragging = false;
                        return true;
                    default:
                        return false;
                }
            }
        });
    }

    private void setPickMode(int mode) {
        pickMode = mode;
        refreshPickChips();
    }

    private void refreshPickChips() {
        int[] modes = {PICK_ONE, PICK_HALF, PICK_ALL};
        for (int i = 0; i < pickChips.length; i++) {
            pickChips[i].setSelected(pickMode == modes[i]);
        }
    }

    private void beginDrag(InventoryModel model, int index) {
        dragFrom = model;
        dragIndex = index;
        int have = model.countAt(index);
        int take = have;
        if (pickMode == PICK_ONE) take = 1;
        else if (pickMode == PICK_HALF) take = Math.max(1, (have + 1) / 2);
        byte type = model.typeAt(index);
        cursorType = type;
        cursorCount = take;
        int left = have - take;
        model.setSlot(index, left > 0 ? type : (byte) 0, left);
        showStack(dragView, (byte) cursorType, cursorCount, false, 1f);
        dragView.root.setVisibility(View.VISIBLE);
        moveDrag(touchRawX, touchRawY);
        updateInventorySlots();
    }

    private void moveDrag(float rawX, float rawY) {
        int[] root = new int[2];
        inventoryRoot.getLocationOnScreen(root);
        float half = dp(22);
        dragView.root.setTranslationX(rawX - root[0] - half);
        dragView.root.setTranslationY(rawY - root[1] - half);
    }

    private void endDrag(float rawX, float rawY) {
        dragView.root.setVisibility(View.GONE);
        InventoryModel targetModel = null;
        int targetIndex = -1;
        if (rawX >= 0) {
            for (int i = 0; i < gridSlots.length && targetModel == null; i++) {
                if (contains(gridSlots[i].root, rawX, rawY)) { targetModel = inventory; targetIndex = i; }
            }
            for (int j = 0; j < craftSlots.length && targetModel == null; j++) {
                if (contains(craftSlots[j].root, rawX, rawY)) { targetModel = craft; targetIndex = j; }
            }
        }
        if (targetModel != null) tapSlot(targetModel, targetIndex, false);
        if (cursorType >= 0) {
            if (targetModel == null) {
                dropToWorld((byte) cursorType, cursorCount);   // dragged out of the inventory
                clearCursor();
            } else {
                tapSlot(dragFrom, dragIndex, false);           // back where it came from
            }
        }
        clearCursor();
        updateInventorySlots();
    }

    private static boolean contains(View v, float rawX, float rawY) {
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return rawX >= loc[0] && rawX < loc[0] + v.getWidth()
                && rawY >= loc[1] && rawY < loc[1] + v.getHeight();
    }

    private SlotView makeSlot() {
        FrameLayout root = new FrameLayout(this);

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        icon.setPadding(dp(3), dp(3), dp(3), dp(3));
        root.addView(icon, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        TextView count = new TextView(this);
        count.setTextColor(Color.WHITE);
        count.setTextSize(11);
        count.setTypeface(null, Typeface.BOLD);
        count.setShadowLayer(3f, 0f, 1f, 0xFF000000);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.END);
        cp.setMargins(0, 0, dp(3), dp(2));
        root.addView(count, cp);

        return new SlotView(root, icon, count);
    }

    private LinearLayout.LayoutParams slotParams(int size) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        return lp;
    }

    /** One slot style for the whole game: a rounded tile, lit when selected. */
    private GradientDrawable slotDrawable(boolean selected) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(10));
        if (selected) {
            d.setColor(0xD95BB85F);
            d.setStroke(dp(2), 0xFFFFFFFF);
        } else {
            d.setColor(0xB8161F2E);
            d.setStroke(dp(1), 0x552A3A52);
        }
        return d;
    }

    private void setInventoryOpen(boolean open) {
        if (!open) dropCraftItems();
        inventoryRoot.setVisibility(open ? View.VISIBLE : View.GONE);
        if (open) updateInventorySlots();
    }

    /** Redraws every slot. Runs on the UI thread. */
    private void updateInventorySlots() {
        shownVersion = inventory.version();
        for (int j = 0; j < craftSlots.length; j++) {
            showStack(craftSlots[j], craft.typeAt(j), craft.countAt(j), false, 1f);
        }
        updateResultSlot();
        for (int i = 0; i < hotbarSlots.length; i++) applySlot(hotbarSlots[i], i, true);
        for (int i = 0; i < gridSlots.length; i++) {
            if (inventory.isCreative()) showPaletteSlot(gridSlots[i], i);
            else applySlot(gridSlots[i], i, false);
        }
    }

    /** Creative: tapping a palette block puts it in the selected hotbar slot. */
    private void onGridTap(int gridIndex) {
        if (!inventory.isCreative()) {
            tapSlot(inventory, gridIndex, false);
            updateInventorySlots();
            return;
        }
        if (gridIndex >= palette.length) return;
        inventory.setPalette(inventory.selected(), palette[gridIndex]);
        updateInventorySlots();
    }

    /** Creative palette entry (the grid shows these, not stacks). */
    private void showPaletteSlot(SlotView s, int i) {
        GradientDrawable d = slotDrawable(false);
        s.root.setBackground(d);
        if (i < palette.length) {
            s.icon.setImageBitmap(BlockIcons.icon(palette[i]));
        } else {
            s.icon.setImageDrawable(null);
        }
        s.count.setText("");
        s.icon.setAlpha(1f);
    }

    /** The selected hotbar slot is bright; the other hotbar slots are dimmed. */
    /** Draws one stack in a slot: block icon and count, or an empty slot. */
    private void showStack(SlotView s, byte type, int count, boolean highlighted, float alpha) {
        GradientDrawable d = slotDrawable(highlighted);
        s.root.setBackground(d);
        if (count <= 0) {
            s.icon.setImageDrawable(null);
            s.count.setText("");
        } else {
            s.icon.setImageBitmap(BlockIcons.icon(type));
            s.count.setText(count > 1 ? String.valueOf(count) : "");
        }
        s.icon.setAlpha(alpha);
    }

    /**
     * Tap rules. With something held, a tap puts it in the slot (merging stacks, or
     * swapping). With nothing held, a tap picks up only if allowPickup is true.
     */
    private void tapSlot(InventoryModel m, int i, boolean allowPickup) {
        if (cursorType < 0) {
            if (allowPickup && m.countAt(i) > 0) {
                cursorType = m.typeAt(i);
                cursorCount = m.countAt(i);
                m.setSlot(i, (byte) 0, 0);
            }
            return;
        }
        byte t = (byte) cursorType;
        int c = m.countAt(i);
        if (c == 0) {
            m.setSlot(i, t, cursorCount);
            clearCursor();
        } else if (m.typeAt(i) == t) {
            int move = Math.min(InventoryModel.MAX_STACK - c, cursorCount);
            m.setSlot(i, t, c + move);
            cursorCount -= move;
            if (cursorCount == 0) clearCursor();
        } else {
            byte oldType = m.typeAt(i);
            int oldCount = c;
            m.setSlot(i, t, cursorCount);
            cursorType = oldType;
            cursorCount = oldCount;
        }
    }

    private void clearCursor() {
        cursorType = -1;
        cursorCount = 0;
    }

    /** Puts crafting items and any held stack back into the inventory. */
    private void returnCraftItems() {
        if (craft == null) return;
        for (int j = 0; j < craftSlots.length; j++) {
            int c = craft.countAt(j);
            byte t = craft.typeAt(j);
            craft.setSlot(j, (byte) 0, 0);
            for (int k = 0; k < c; k++) inventory.add(t);
        }
        if (cursorType >= 0) {
            for (int k = 0; k < cursorCount; k++) inventory.add((byte) cursorType);
            clearCursor();
        }
        if (craftSlots != null) updateInventorySlots();
    }

    private void applySlot(SlotView s, int index, boolean hotbar) {
        boolean selected = hotbar && index == inventory.selected();
        int count = inventory.countAt(index);

        GradientDrawable d = slotDrawable(selected);
        s.root.setBackground(d);

        if (count == 0) {
            s.icon.setImageDrawable(null);
            s.count.setText("");
        } else {
            s.icon.setImageBitmap(BlockIcons.icon(inventory.typeAt(index)));
            if (inventory.isCreative()) s.count.setText("\u221E");
            else s.count.setText(count > 1 ? String.valueOf(count) : "");
        }
        s.icon.setAlpha(selected ? 1f : (hotbar ? 0.7f : 1f));
    }

    /** Finds the recipe that matches the grid. Crafting is instant. */
    private void updateCraft() {
        Recipes.Match m = Recipes.match(craft, craftSlots.length);
        Recipe recipe = m == null ? null : m.recipe;
        int units = m == null ? 0 : m.units;
        if (recipe == null) {
            craftRecipe = null;
            craftUnits = 0;
            craftReady = false;
        } else {
            if (recipe != craftRecipe || units != craftUnits) {
                craftRecipe = recipe;
                craftUnits = units;
                craftReady = true;     // crafting is instant
            }
        }
        updateResultSlot();
    }

    /** Shows the output, ready to take at once. */
    private void updateResultSlot() {
        if (craftRecipe != null) {
            showStack(resultSlot, craftRecipe.output, craftUnits * craftRecipe.outputPerInput, false, 1f);
            craftStatus.setText(R.string.done);
            craftStatus.setTextColor(0xFF7CFC8A);
        } else {
            showStack(resultSlot, (byte) 0, 0, false, 1f);
            craftStatus.setText("");
        }
    }

    /** Tap DONE: the grid's inputs become outputs. */
    private void takeCraftResult() {
        if (!craftReady || craftRecipe == null || cursorType >= 0 || inventory.isCreative()) return;
        int amount = craftUnits * craftRecipe.outputPerInput;
        for (int j = 0; j < craftSlots.length; j++) {
            if (craft.countAt(j) > 0) craft.setSlot(j, (byte) 0, 0);
        }
        int left = 0;
        for (int k = 0; k < amount; k++) {
            if (!inventory.add(craftRecipe.output)) left++;
        }
        if (left > 0) dropToWorld(craftRecipe.output, left);
        craftRecipe = null;
        craftUnits = 0;
        craftReady = false;
        updateInventorySlots();
    }

    /** Closing the inventory drops whatever is in the crafting grid, and any held stack. */
    private void dropCraftItems() {
        if (craft == null) return;
        for (int j = 0; j < craftSlots.length; j++) {
            int c = craft.countAt(j);
            if (c > 0) {
                byte t = craft.typeAt(j);
                craft.setSlot(j, (byte) 0, 0);
                dropToWorld(t, c);
            }
        }
        if (cursorType >= 0) {
            dropToWorld((byte) cursorType, cursorCount);
            clearCursor();
        }
        craftReady = false;
        updateInventorySlots();
    }

    private void dropToWorld(byte type, int count) {
        if (renderer != null) renderer.queueDrop(type, count);
    }

    /** Runs every 0.1 s in Survival: stamina, hunger, starvation and health regeneration. */
    private void tickSurvival() {
        if (paused) return;
        float dt = TICK_SECONDS;

        boolean moving = renderer != null && renderer.isMoving();
        boolean sprintingNow = sprinting && moving && stamina > 0f;
        if (sprintingNow) stamina = Math.max(0f, stamina - dt);
        else stamina = Math.min(MAX_STAMINA, stamina + 2f * dt);
        if (renderer != null) renderer.setSprint(sprintingNow);

        // Hunger: one point every 40 seconds.
        food = Math.max(0f, food - dt / 40f);

        if (food <= 0f) {
            regenTimer = 0f;
            starveTimer += dt;
            if (starveTimer >= 4f) {
                starveTimer = 0f;
                applyDamage(1);
            }
        } else {
            starveTimer = 0f;
            boolean recentlyHurt = System.currentTimeMillis() - lastHurtMs < REGEN_DELAY_MS;
            if (!recentlyHurt && health < MAX_HEALTH) {
                regenTimer += dt;
                if (regenTimer >= 2f) {
                    regenTimer = 0f;
                    health = Math.min(MAX_HEALTH, health + 1);
                }
            } else {
                regenTimer = 0f;
            }
        }
        syncSurvivalBars();
    }

    private void syncSurvivalBars() {
        if (healthBar != null) healthBar.setHealth(health, MAX_HEALTH);
        if (foodBar != null) foodBar.setValue(food, MAX_FOOD);
        if (staminaBar != null) {
            staminaBar.setValue(stamina, MAX_STAMINA);
            staminaBar.setVisibility(stamina < MAX_STAMINA ? View.VISIBLE : View.GONE);
        }
    }

    /** Fall damage: lower health, flash the screen red, and die at zero. */
    private void applyDamage(int amount) {
        if (paused) return;
        lastHurtMs = System.currentTimeMillis();
        health = Math.max(0, health - amount);
        healthBar.setHealth(health, MAX_HEALTH);
        flashRed(amount);
        if (health == 0) onDeath();
    }

    /** The screen goes red for a moment. Bigger hits flash stronger. */
    private void flashRed(int amount) {
        if (damageFlash == null) return;
        damageFlash.animate().cancel();
        damageFlash.setAlpha(Math.min(0.6f, 0.2f + 0.08f * amount));
        damageFlash.setVisibility(View.VISIBLE);
        damageFlash.animate().alpha(0f).setDuration(700)
                .withEndAction(() -> damageFlash.setVisibility(View.GONE)).start();
    }

    /** Respawn at the origin with full health and an empty inventory and crafting grid. */
    private void onDeath() {
        Toast.makeText(this, getString(R.string.died),
                Toast.LENGTH_LONG).show();
        inventory.clearAll();
        for (int j = 0; j < craftSlots.length; j++) craft.setSlot(j, (byte) 0, 0);
        clearCursor();
        health = MAX_HEALTH;
        healthBar.setHealth(health, MAX_HEALTH);
        updateInventorySlots();
        food = MAX_FOOD;
        stamina = MAX_STAMINA;
        syncSurvivalBars();
        if (renderer != null) renderer.requestRespawn();
    }

    /** Green at 50+ FPS, amber at 30+, red below. */
    private static void showFps(TextView view, int fps) {
        int color;
        if (fps >= 50) color = Color.parseColor("#7CFC8A");
        else if (fps >= 30) color = Color.parseColor("#FFD166");
        else color = Color.parseColor("#FF6B6B");

        view.setText("\u25CF  " + fps + " FPS");
        view.setTextColor(color);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (rendererStarted && !paused) glView.onResume();
    }

    /** Restores this world's saved edits and, in Survival, the stash. Joined worlds are not saved. */
    private void loadProgress() {
        save = new WorldSave(this, worldName);
        WorldSave.Data d = save.load();
        if (d == null) {
            savedTypes = inventory.typesCopy();
            savedCounts = inventory.countsCopy();
            savedWear = inventory.wearCopy();
            return;
        }
        if (!d.edits.isEmpty()) {
            // Protect the original save even if renderer startup fails.
            worldRestoreInProgress = true;
            pendingRestoreEdits = d.edits;
        }
        savedTypes = d.types;
        savedCounts = d.counts;
        savedWear = d.wear != null ? d.wear : inventory.wearCopy();
        if (!inventory.isCreative()) inventory.restore(d.types, d.counts);
        if (d != null && !inventory.isCreative()) inventory.restoreWear(d.wear);
        if (d != null) {
            if (renderer != null) renderer.restoreDrops(d.drops);
            else loadedData = d;
        }
    }

    /** Copies the state on the UI thread, then writes the file in the background. */
    private void saveProgress() {
        saveProgress(false);
    }

    /**
     * Saves the world's edits, the inventory and its tool durability, and the dropped items.
     * With sync set, the file is written before this returns, so it survives the app closing.
     */
    private void saveProgress(boolean sync) {
        // Never overwrite the original save with a partially restored world.
        if (save == null || world == null || client != null || worldRestoreInProgress) return;
        if (!inventory.isCreative()) {
            savedTypes = inventory.typesCopy();
            savedCounts = inventory.countsCopy();
            savedWear = inventory.wearCopy();
        }
        final Map<Long, Byte> edits = world.editsSnapshot();
        final byte[] types = savedTypes;
        final int[] counts = savedCounts;
        final int[] wear = savedWear;
        final java.util.List<float[]> drops = renderer != null ? renderer.dropSnapshot()
                : loadedData != null ? loadedData.drops : new java.util.ArrayList<>();
        final WorldSave sv = save;
        Runnable write = () -> {
            try {
                sv.save(edits, types, counts, wear, drops);
            } catch (IOException e) {
                android.util.Log.w("SolraCraft", "Could not save the world", e);
            }
        };
        try {
            Future<?> pending = saveExecutor.submit(write);
            if (sync) pending.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            android.util.Log.w("SolraCraft", "Interrupted while waiting for world save", e);
        } catch (ExecutionException | java.util.concurrent.RejectedExecutionException e) {
            android.util.Log.e("SolraCraft", "Could not queue world save", e);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Do not leave crafting/cursor stacks outside the saved inventory when Android
        // backgrounds the activity (including when the system reclaims the process).
        returnCraftItems();
        saveProgress(true);
        if (rendererStarted) glView.onPause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        uiHandler.removeCallbacks(inventoryRefresh);
        uiHandler.removeCallbacks(performanceTicker);
        uiHandler.removeCallbacks(autoSave);
        uiHandler.removeCallbacks(craftTicker);
        uiHandler.removeCallbacks(survivalTicker);
        uiHandler.removeCallbacks(radarTicker);
        // If restoration is unfinished, leave the original save untouched.
        if (restoreTask != null) restoreTask.cancel();
        // Snapshot and synchronously commit the final state before shutting down workers.
        returnCraftItems();
        saveProgress(true);
        saveExecutor.shutdown();
        if (renderer != null) renderer.shutdown();
        com.noxel3d.audio.SoundPlayer.release();
        if (session != null) session.close();
        if (beacon != null) beacon.stop();
    }

    @Override
    protected void onStop() {
        super.onStop();
        com.noxel3d.audio.SoundPlayer.stopLoop();
    }
}
