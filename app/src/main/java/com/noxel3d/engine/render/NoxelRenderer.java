package com.noxel3d.engine.render;

import com.noxel3d.content.WaterSettings;

import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import com.noxel3d.engine.camera.Camera;
import com.noxel3d.engine.input.ActionController;
import com.noxel3d.engine.input.DpadController;
import com.noxel3d.engine.movement.WalkPhysics;
import com.noxel3d.inventory.InventoryModel;
import com.noxel3d.net.MultiplayerSession;
import com.noxel3d.net.RemotePlayers;
import com.noxel3d.world.BlockType;
import com.noxel3d.world.DroppedItems;
import com.noxel3d.world.TimeMode;
import com.noxel3d.world.World;

import java.util.function.Consumer;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.IntConsumer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class NoxelRenderer implements GLSurfaceView.Renderer {

    private static final int STATUS_EVERY_N_FRAMES = 6;
    /** Hit and place range: short in Survival, longer in Creative. */
    private static final float SURVIVAL_REACH = 5f;
    private static final float CREATIVE_REACH = 10f;
    private static final float SWING_STEP = 0.12f;
    /** Seconds the finger must stay down before the shrink and break start. Taps do nothing. */
    private static final float HOLD_START_SECONDS = 0.15f;
    /** Survival: seconds to hold before a block breaks. */
    private static final float BREAK_SECONDS = 1.2f;
    /** Creative: seconds to hold before a block breaks. */
    private static final float EDIT_BREAK_SECONDS = 0.3f;
    /** Seconds to return to full size after releasing early. */
    private static final float REVERT_SECONDS = 0.25f;
    /** Seconds the crosshair may leave the block before the break reverses. */
    private static final float AIM_GRACE_SECONDS = 0.12f;
    /** How often this player's position is sent in multiplayer. */
    private static final long POSE_INTERVAL_NS = 100_000_000L;
    /** How often the FPS value is reported. */
    private static final long FPS_WINDOW_NS = 500_000_000L;
    private static final float HIGHLIGHT_SCALE = 1.002f;
    private static final float HIGHLIGHT_TINT = 1.25f;
    private static final float EYE_HEIGHT = 1.6f;
    /** Size of the held block, in hand space. */
    private static final float HELD_SCALE = 0.2f;

    private final Camera camera;
    private final DpadController dpad;
    private final ActionController actions;
    private final Consumer<String> status;
    private final IntConsumer fps;
    private final WalkPhysics walk;
    private final InventoryModel inventory;
    private final World world;
    private final MultiplayerSession session;
    private final ChunkRenderer chunks;
    private final TextureAtlas atlas = new TextureAtlas();
    private final HandRenderer hand = new HandRenderer();
    private final BlockOverlay overlay = new BlockOverlay();
    private final PlayerModelRenderer playerModels = new PlayerModelRenderer();
    private final SunRenderer sun = new SunRenderer();
    private final BlockOutline outline = new BlockOutline();

    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] mvp = new float[16];
    private final float[] look = new float[3];
    private final float[] heldMvp = new float[16];
    private final float[] sunDir = new float[3];
    private float daylight = 1f;
    private float skyR = 0.53f, skyG = 0.81f, skyB = 0.92f;
    private static final float[] DAY = {0.53f, 0.81f, 0.92f};
    private static final float[] NIGHT = {0.02f, 0.03f, 0.09f};

    private ShaderProgram program;
    private int uMvp;
    private int uTint;
    private int uSky;
    private ShaderProgram solid;
    private int solidUMvp;
    private int frame;
    private long lastNanos;
    private long lastPoseNanos;
    private long fpsWindowStart;
    private int fpsFrames;
    private volatile int latestFps;
    private volatile float latestFrameMs;

    /** Time of day, 0 to 1 over one full day. */
    private float dayTime = 0.2f;
    /** Steps through the day; the world's time setting maps it onto dayTime. */
    private float cyclePhase = 0.2f;
    private final TimeMode timeMode;
    /** Seconds for one full day and night. */
    private static final float DAY_SECONDS = 1200f;

    /** 1 means the hand is at rest. Set to 0 on a break to start a swing. */
    private float swingT = 1f;

    /** Places the selected hotbar block on the empty cell in front of the crosshair. */
    private volatile Runnable blockChangedCallback;
    private volatile boolean movingNow;
    private volatile java.util.function.Consumer<Float> eatCallback;

    /** Eating takes EAT_SECONDS. Food arrives in one bite at each time in BITE_TIMES. */
    private static final float EAT_SECONDS = 1.6f;
    private static final float[] BITE_TIMES = {0.4f, 0.8f, 1.2f};
    private float eatTimer = -1f;
    private byte eatType;
    private float eatFood;
    private int bitesDone;
    private final float[] eatM = new float[16];
    private final float[] eatMvp = new float[16];
    private ShaderProgram waterProgram;
    private int wMvp, wSky, wTime, wWaveHeight, wWaveLength, wWaveSpeed, wTopAlpha, wSideAlpha,
            wSpecular, wLight, wWaterTint;
    private float waterTime;
    /** The Journey: told about broken blocks, heights and swimming. Set by the game screen. */
    private com.noxel3d.journey.Journey journey;

    public void setJourney(com.noxel3d.journey.Journey j) {
        journey = j;
    }

    /** Reports the player's height and whether they are swimming. */
    private void reportPlayerToJourney() {
        if (journey == null || walk == null) return;
        int fx = (int) Math.floor(walk.footX());
        int fy = (int) Math.floor(walk.footY());
        int fz = (int) Math.floor(walk.footZ());
        journey.atHeight(fy);
        if (BlockType.isFluid(world.get(fx, fy + 1, fz))) journey.event("swim", "-");
    }
    private int uLighting;
    private int uFogRange, wFogRange;
    private int renderDistance;
    private final boolean adaptiveQuality;
    private int lowFpsWindows;
    private int highFpsWindows;
    private boolean lighting = true;

    /** Lighting on or off. Takes effect on the next frame. */
    public void setLighting(boolean on) {
        lighting = on;
    }
    private float fluidTimer;

    /** True while the player is pressing a movement control (used for stamina). */
    public boolean isMoving() {
        return movingNow;
    }

    /** Called on the GL thread when a blueberry is eaten (Survival only). */
    public void setOnEat(java.util.function.Consumer<Float> r) {
        eatCallback = r;
    }
    /** Called on the GL thread with the damage taken from a fall. */
    private volatile java.util.function.IntConsumer damageCallback;
    private volatile boolean respawnRequested;

    /** Items lying on the ground in the world. */
    private final DroppedItems dropped = new DroppedItems();

    /** Dropped items, for saving. */
    public java.util.List<float[]> dropSnapshot() {
        return dropped.snapshot();
    }

    /** Puts back saved dropped items. */
    public void restoreDrops(java.util.List<float[]> drops) {
        for (float[] d : drops) dropped.spawn((byte) d[0], (int) d[1], d[2], d[3], d[4]);
    }
    /** Items to drop, queued from the UI thread as {type, count}. */
    private final ConcurrentLinkedQueue<int[]> dropQueue = new ConcurrentLinkedQueue<>();
    /** Saved-world mutations are drained on the GL thread, never on the UI thread. */
    private final ConcurrentLinkedQueue<Runnable> worldTasks = new ConcurrentLinkedQueue<>();
    private static final int MAX_WORLD_TASKS_PER_FRAME = 1;
    private volatile boolean worldTasksClosed;
    private static final float DROP_SCALE = 0.28f;
    private static final float DROP_SPRITE = 0.32f;
    private static final float HELD_SPRITE = 0.45f;

    /** Drops items in front of the player. Safe to call from the UI thread. */
    public void queueDrop(byte type, int count) {
        dropQueue.add(new int[]{type, count});
    }

    private void processDrops() {
        int[] d;
        while ((d = dropQueue.poll()) != null) {
            float fx = camera.getX() + look[0] * 1.5f;
            float fy = camera.getY() - EYE_HEIGHT + 0.8f;
            float fz = camera.getZ() + look[2] * 1.5f;
            dropped.spawn((byte) d[0], d[1], fx, fy, fz, look[0] * 1.5f, 2f, look[2] * 1.5f);
        }
    }

    public void setOnDamage(java.util.function.IntConsumer c) {
        damageCallback = c;
    }

    /** Next frame, the Survival player is moved to the origin. */
    public void requestRespawn() {
        respawnRequested = true;
    }

    private boolean debug;
    private DebugWire debugWire;
    private volatile DebugSnapshot snapshot;

    /** The latest debug snapshot (position, facing, loaded chunks), or null outside debug. */
    public DebugSnapshot debugSnapshot() {
        return snapshot;
    }

    /** Thread-safe text snapshot for the optional UI diagnostics overlay. */
    public void setPerformanceMonitoring(boolean enabled) {
        chunks.setPerformanceEnabled(enabled);
    }

    public String performanceText() {
        String base = chunks.performanceSnapshot();
        return base.replace("FPS: see counter  |  frame budget: 16.7 ms",
                String.format(java.util.Locale.US, "FPS: %d  |  frame: %.2f ms", latestFps, latestFrameMs));
    }

    /** Debug mode shows extra detail under the status panel. */
    public void setDebug(boolean on) {
        debug = on;
    }

    private String debugText() {
        camera.getLook(look);
        int[] hit = world.raycastSolid(camera.getX(), camera.getY(), camera.getZ(),
                look[0], look[1], look[2], reach());
        String looking = "nothing";
        if (hit != null) {
            byte t = world.get(hit[0], hit[1], hit[2]);
            looking = BlockType.nameOf(t) + " at " + hit[0] + ", " + hit[1] + ", " + hit[2];
        }
        return "chunks " + chunks.loadedChunks() + "   items " + dropped.items().size()
                + "\nlooking at " + looking
                + "\nseed " + world.seed() + "   " + world.mode().key()
                + "   day " + Math.round(dayTime * 100) + "%";
    }

    private static final int MAP_RADIUS = 24;

    /** Reads the top block of every loaded column around the player. Runs on the GL thread. */
    private DebugSnapshot buildSnapshot() {
        int side = 2 * MAP_RADIUS + 1;
        byte[] tops = new byte[side * side];
        int[] heights = new int[side * side];
        Set<Long> loadedSet = new HashSet<>();
        for (int[] c : chunks.loadedCoords()) loadedSet.add(World.chunkKey(c[0], c[1]));

        int px = (int) Math.floor(camera.getX());
        int pz = (int) Math.floor(camera.getZ());
        for (int dz = -MAP_RADIUS; dz <= MAP_RADIUS; dz++) {
            for (int dx = -MAP_RADIUS; dx <= MAP_RADIUS; dx++) {
                int idx = (dz + MAP_RADIUS) * side + (dx + MAP_RADIUS);
                int wx = px + dx;
                int wz = pz + dz;
                long key = World.chunkKey(World.chunkCoord(wx), World.chunkCoord(wz));
                if (!loadedSet.contains(key)) {
                    tops[idx] = BlockType.AIR;
                    heights[idx] = -1;
                    continue;
                }
                byte top = BlockType.AIR;
                int h = -1;
                for (int y = World.MAX_Y; y >= World.MIN_Y; y--) {
                    byte b = world.get(wx, y, wz);
                    if (b != BlockType.AIR) {
                        top = b;
                        h = y;
                        break;
                    }
                }
                tops[idx] = top;
                heights[idx] = h;
            }
        }
        return new DebugSnapshot(px, pz, camera.getYaw(), MAP_RADIUS, tops, heights);
    }

    private float reach() {
        return walk != null ? SURVIVAL_REACH : CREATIVE_REACH;
    }

    /** Called on the GL thread after each block is broken or placed by this player. */
    public void setOnBlockChanged(Runnable r) {
        blockChangedCallback = r;
    }

    public void setSprint(boolean on) {
        if (walk != null) walk.setSprint(on);
    }

    private void notifyBlockChanged() {
        Runnable r = blockChangedCallback;
        if (r != null) r.run();
    }

    private float stepTimer;
    private float idleTimer;
    private float birdTimer = -1f;
    private final java.util.Random audioRandom = new java.util.Random();

    /**
     * Footsteps while walking on the ground, using the block under the player's feet. Standing
     * still for a moment starts the wind loop, with bird calls at random times. Timings come
     * from assets/sounds/sounds.txt.
     */
    private void updateAudio(float dt, boolean moving) {
        if (walk == null) return;
        if (moving && walk.isOnGround()) {
            idleTimer = 0f;
            birdTimer = -1f;
            com.noxel3d.audio.SoundPlayer.stopLoop();
            stepTimer += dt;
            if (stepTimer >= com.noxel3d.content.SoundEffects.setting("step_interval")) {
                stepTimer = 0f;
                byte under = world.get((int) Math.floor(walk.footX()),
                        (int) Math.floor(walk.footY() - 0.05f), (int) Math.floor(walk.footZ()));
                String material = BlockType.isFluid(under) ? "water" : BlockType.soundKind(under);
                com.noxel3d.audio.SoundPlayer.play(material, "step");
            }
            return;
        }
        stepTimer = 0f;
        if (moving) {
            idleTimer = 0f;
            return;
        }
        idleTimer += dt;
        if (idleTimer < com.noxel3d.content.SoundEffects.setting("idle_after")) return;
        com.noxel3d.audio.SoundPlayer.startLoop("ambient", "wind");
        float min = com.noxel3d.content.SoundEffects.setting("bird_min");
        float max = com.noxel3d.content.SoundEffects.setting("bird_max");
        if (birdTimer < 0f) birdTimer = min + audioRandom.nextFloat() * (max - min);
        birdTimer -= dt;
        if (birdTimer <= 0f) {
            com.noxel3d.audio.SoundPlayer.playGroup("ambient", "bird", 0.6f);
            birdTimer = min + audioRandom.nextFloat() * (max - min);
        }
    }

    /** Tapping while holding nothing to place: the block at the crosshair reacts. */
    private void interactAtTarget() {
        camera.getLook(look);
        int[] t = world.raycastAny(camera.getX(), camera.getY(), camera.getZ(),
                look[0], look[1], look[2], reach());
        if (t == null) return;
        BlockType.behaviourOf(world.get(t[0], t[1], t[2])).onInteract(world, t[0], t[1], t[2]);
    }

    private void placeBlock() {
        int type = inventory.selectedType();
        float food = type < 0 ? 0f : BlockType.foodValue((byte) type);
        if (food > 0f && walk != null) {
            if (eatTimer < 0f) startEating((byte) type, food);
            return;
        }
        if (type < 0 || !BlockType.isPlaceable((byte) type)) {
            interactAtTarget();
            return;
        }
        camera.getLook(look);
        int[] r = world.raycastPlace(camera.getX(), camera.getY(), camera.getZ(),
                look[0], look[1], look[2], reach());
        if (r == null) return;

        int x = r[3], y = r[4], z = r[5];
        if (y < World.MIN_Y || y > World.MAX_Y) return;
        if (overlapsPlayer(x, y, z)) return;
        if (dropped.occupies(x, y, z)) return;

        world.set(x, y, z, (byte) type);
        com.noxel3d.audio.SoundPlayer.play(BlockType.soundKind((byte) type), "place");
        BlockType.behaviourOf((byte) type).onPlace(world, x, y, z);
        inventory.consumeSelected();
        chunks.rebuildFor(x, z);
        swingT = 0f;
        notifyBlockChanged();
    }

    /** True if the unit cell at (x, y, z) would overlap the player's body. */
    private boolean overlapsPlayer(int x, int y, int z) {
        float px = camera.getX();
        float pz = camera.getZ();
        float feetY = camera.getY() - EYE_HEIGHT;
        return x + 1 > px - 0.3f && x < px + 0.3f
                && y + 1 > feetY && y < feetY + 1.8f
                && z + 1 > pz - 0.3f && z < pz + 0.3f;
    }

    /** Break in progress: the block being held, its type, and 0..1 progress. */
    private int[] target;
    private byte targetType;
    private float progress;
    /** Time the finger has been held on the current block before the break starts. */
    private float pendingHold;
    /** Seconds the crosshair has been off the breaking block. */
    private float offAimTime;

    /** walkMode false = Creative (fly), true = Survival (walk with gravity). */
    public NoxelRenderer(Camera camera, DpadController dpad, ActionController actions,
                         Consumer<String> status, IntConsumer fps, boolean walkMode,
                         World world, MultiplayerSession session, InventoryModel inventory,
                         TimeMode timeMode, int renderDistance) {
        this.inventory = inventory;
        this.adaptiveQuality = renderDistance == 0;
        this.renderDistance = renderDistance == 0 ? 3 : Math.max(2, Math.min(4, renderDistance));
        this.timeMode = timeMode;
        this.camera = camera;
        this.dpad = dpad;
        this.actions = actions;
        this.status = status;
        this.fps = fps;
        this.world = world;
        this.session = session;
        this.chunks = new ChunkRenderer(world, this.renderDistance);

        int spawnY = world.surfaceHeight(8, 8);
        this.walk = walkMode ? new WalkPhysics(8f, spawnY + 1f, 8f) : null;
        if (!walkMode) camera.setPosition(8f, spawnY + 4f, 8f);

        if (session != null) {
            session.setBlockHandler(new MultiplayerSession.BlockHandler() {
                @Override
                public void setBlock(int x, int y, int z, byte type) {
                    setBlockFromNetwork(x, y, z, type);
                }

                @Override
                public boolean applyBreak(int x, int y, int z) {
                    return applyBreakFromNetwork(x, y, z);
                }
            });
        }
    }

    /** Stops background world workers when the owning Activity is destroyed. */
    public synchronized boolean queueWorldTask(Runnable task) {
        if (task == null || worldTasksClosed) return false;
        worldTasks.offer(task);
        return true;
    }

    public synchronized void shutdown() {
        worldTasksClosed = true;
        worldTasks.clear();
        chunks.shutdown();
    }

    /** Runs a small bounded amount of world restoration work on the GL thread. */
    private void drainWorldTasks() {
        for (int i = 0; i < MAX_WORLD_TASKS_PER_FRAME; i++) {
            Runnable task = worldTasks.poll();
            if (task == null) break;
            try {
                task.run();
            } catch (RuntimeException error) {
                android.util.Log.e("SolraCraft", "Queued world task failed", error);
            }
        }
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        // New GL context: old GL names are invalid and must not be deleted in this context.
        chunks.onContextLost();
        atlas.onContextLost();
        GLES30.glClearColor(0.53f, 0.81f, 0.92f, 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);

        atlas.upload();
        program = new ShaderProgram(Shaders.VERTEX, Shaders.FRAGMENT);
        uMvp = program.uniform("uMvp");
        uTint = program.uniform("uTint");
        uSky = program.uniform("uSky");
        uLighting = program.uniform("uLighting");
        uFogRange = program.uniform("uFogRange");
        waterProgram = createWaterProgram();
        if (waterProgram != null) {
            wMvp = waterProgram.uniform("uMvp");
            wSky = waterProgram.uniform("uSky");
            wTime = waterProgram.uniform("uTime");
            wWaveHeight = waterProgram.uniform("uWaveHeight");
            wWaveLength = waterProgram.uniform("uWaveLength");
            wWaveSpeed = waterProgram.uniform("uWaveSpeed");
            wTopAlpha = waterProgram.uniform("uTopAlpha");
            wSideAlpha = waterProgram.uniform("uSideAlpha");
            wSpecular = waterProgram.uniform("uSpecular");
            wLight = waterProgram.uniform("uLight");
            wWaterTint = waterProgram.uniform("uWaterTint");
            wFogRange = waterProgram.uniform("uFogRange");
        }

        solid = new ShaderProgram(Shaders.SOLID_VERTEX, Shaders.SOLID_FRAGMENT);
        solidUMvp = solid.uniform("uMvp");

        hand.init();
        overlay.init();
        debugWire = new DebugWire();
        debugWire.init();
        playerModels.init();
        sun.init();
        outline.init();

        lastNanos = System.nanoTime();
        lastPoseNanos = lastNanos;
        fpsWindowStart = lastNanos;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES30.glViewport(0, 0, width, height);
        float aspect = (float) width / Math.max(1, height);
        Matrix.perspectiveM(projection, 0, 60f, aspect, 0.1f, 300f);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float rawFrameSeconds = Math.max(0f, (now - lastNanos) / 1e9f);
        float dt = Math.min(0.1f, rawFrameSeconds);
        lastNanos = now;
        latestFrameMs = rawFrameSeconds * 1000f;
        countFps(now);
        drainWorldTasks();

        boolean moving = dpad.getForward() != 0f || dpad.getStrafe() != 0f;
        movingNow = moving;
        float startX = camera.getX();
        float startY = camera.getY();
        float startZ = camera.getZ();

        if (walk != null) {
            if (respawnRequested) {
                respawnRequested = false;
                walk.teleport(0.5f, world.surfaceHeight(0, 0) + 1f, 0.5f);
            }
            walk.step(camera, world, dpad.getForward(), dpad.getStrafe(), dpad.isJumpHeld());
        } else {
            camera.fly(dpad.getForward(), dpad.getStrafe(), dpad.getVertical());
        }

        // Time of day: the sun travels across the sky and the sky darkens at night.
        cyclePhase = (cyclePhase + dt / DAY_SECONDS) % 1f;
        switch (timeMode) {
            case NIGHT_ONLY:
                // Keeps the sun below the horizon: 0.55 to 0.95 of the day.
                dayTime = 0.75f + 0.2f * (float) Math.sin(cyclePhase * 2.0 * Math.PI);
                break;
            case DAY_ONLY:
                // Keeps the sun above the horizon: 0.05 to 0.45 of the day.
                dayTime = 0.25f + 0.2f * (float) Math.sin(cyclePhase * 2.0 * Math.PI);
                break;
            case CYCLE:
            default:
                dayTime = cyclePhase;
                break;
        }
        double angle = dayTime * 2.0 * Math.PI;
        float sunY = (float) Math.sin(angle);
        float sunX = 0.25f;
        float sunZ = -(float) Math.cos(angle);
        float len = (float) Math.sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ);
        sunDir[0] = sunX / len;
        sunDir[1] = sunY / len;
        sunDir[2] = sunZ / len;
        daylight = Math.max(0f, Math.min(1f, (sunY + 0.15f) / 0.4f));
        skyR = NIGHT[0] + (DAY[0] - NIGHT[0]) * daylight;
        skyG = NIGHT[1] + (DAY[1] - NIGHT[1]) * daylight;
        skyB = NIGHT[2] + (DAY[2] - NIGHT[2]) * daylight;
        GLES30.glClearColor(skyR, skyG, skyB, 1f);

        // Breaking is stopped by moving the player, not by looking around.
        float moveX = camera.getX() - startX;
        float moveY = camera.getY() - startY;
        float moveZ = camera.getZ() - startZ;
        boolean playerMoving = moving || dpad.getVertical() != 0f || dpad.isJumpHeld()
                || moveX * moveX + moveY * moveY + moveZ * moveZ > 1e-8f;

        if (walk != null) {
            int fallDamage = walk.takeFallDamage();
            if (fallDamage > 0 && damageCallback != null) damageCallback.accept(fallDamage);
        }

        camera.getLook(look);
        dropped.update(world, dt);
        processDrops();
        if (walk != null) {
            dropped.pickup(camera.getX(), camera.getY() - EYE_HEIGHT, camera.getZ(), inventory);
        }
        int[] hit = world.raycastSolid(camera.getX(), camera.getY(), camera.getZ(),
                look[0], look[1], look[2], reach());

        actions.consumeTap();
        updateBreaking(hit, dt, walk != null ? BREAK_SECONDS : EDIT_BREAK_SECONDS, playerMoving);
        updateEating(dt);
        updateAudio(dt, playerMoving);
        reportPlayerToJourney();
        waterTime += dt;
        fluidTimer += dt;
        if (fluidTimer >= WaterSettings.flowInterval()) {
            fluidTimer = 0f;
            try {
                rebuildFlowChunks(world.flow.tick(world, WaterSettings.flowCells()));
            } catch (Throwable t) {
                android.util.Log.e("Noxel3D", "Water flow failed; flow is paused", t);
                fluidTimer = Float.NEGATIVE_INFINITY;
            }
        }
        if (actions.consumePlace()) placeBlock();

        if (swingT < 1f) {
            swingT = Math.min(1f, swingT + SWING_STEP);
        }

        camera.viewMatrix(view);
        Matrix.multiplyMM(mvp, 0, projection, 0, view, 0);

        if (session != null) {
            session.drain();
            session.players().update();
            if (now - lastPoseNanos >= POSE_INTERVAL_NS) {
                lastPoseNanos = now;
                session.sendPose(camera.getX(), camera.getY() - EYE_HEIGHT, camera.getZ(),
                        camera.getYaw(), camera.getPitch());
            }
        }

        int playerCx = World.chunkCoord((int) Math.floor(camera.getX()));
        int playerCz = World.chunkCoord((int) Math.floor(camera.getZ()));
        chunks.update(playerCx, playerCz);

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        sun.draw(projection, view, camera.getX(), camera.getY(), camera.getZ(),
                sunDir[0], sunDir[1], sunDir[2], daylight);

        program.use();
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES30.glUniform3f(uTint, 1f, 1f, 1f);
        // Under water the sky colour becomes a deep blue, like looking through water.
        boolean underwater = BlockType.isFluid(world.get(
                (int) Math.floor(camera.getX()), (int) Math.floor(camera.getY()), (int) Math.floor(camera.getZ())));
        float[] uw = WaterSettings.underwater();
        float sr = underwater ? uw[0] : skyR;
        float sg = underwater ? uw[1] : skyG;
        float sb = underwater ? uw[2] : skyB;
        GLES30.glUniform3f(uSky, sr, sg, sb);
        GLES30.glUniform1f(uLighting, lighting ? 1f : 0f);
        float fogStart = renderDistance * World.CHUNK_SIZE * 0.55f;
        float fogEnd = renderDistance * World.CHUNK_SIZE * 0.95f;
        GLES30.glUniform2f(uFogRange, fogStart, fogEnd);
        atlas.bind();
        chunks.draw(camera.getX(), camera.getZ(), look[0], look[2]);
        if (waterProgram != null) {
            try {
                drawWaterPass(camera.getX(), camera.getZ(), look[0], look[2], sr, sg, sb);
            } catch (Throwable t) {
                android.util.Log.e("Noxel3D", "Water drawing failed; water is off", t);
                waterProgram = null;
            }
        }
        drawHighlight(hit);
        for (DroppedItems.Item it : dropped.items()) {
            if (BlockType.isPlaceable(it.type)) {
                overlay.drawAt(uTint, it.type, it.x, it.y, it.z, DROP_SCALE, 1f);
            } else if (ItemModels.has(it.type)) {
                overlay.drawModel(uTint, it.type, it.x, it.y, it.z, ItemModels.dropScale(it.type));
            } else {
                overlay.drawSprite(uTint, it.type, it.x, it.y, it.z, DROP_SPRITE, true);
            }
        }

        int[] outlined = target != null ? target : hit;
        if (outlined != null) {
            solid.use();
            outline.draw(solidUMvp, mvp, outlined[0], outlined[1], outlined[2], 0.02f, 0.02f, 0.02f);
        }


        if (session != null) {
            solid.use();
            for (RemotePlayers.Player p : session.players().all()) {
                if (p.id == session.localId()) continue;
                playerModels.draw(solidUMvp, mvp, p.x, p.y, p.z, p.yaw, p.id);
            }
        }

        if (debug) {
            solid.use();
            debugWire.draw(solidUMvp, mvp, chunks.loadedCoords(), playerCx, playerCz);
            if (snapshot == null || frame % 60 == 0) snapshot = buildSnapshot();
        }

        float bob = moving ? (float) Math.sin(frame * 0.25) * 0.012f : 0f;
        float hitAmount = target != null ? 1f : 0f;
        hand.draw(projection, bob, swingT, hitAmount, frame);

        // The selected hotbar block, held in the fist.
        int held = eatTimer >= 0f ? eatType : inventory.selectedType();
        if (held >= 0) {
            hand.computeHeldMvp(projection, bob, swingT, hitAmount, frame, heldMvp);
            float[] mvp = heldMvp;
            if (eatTimer >= 0f) {
                // Lift the item toward the mouth and tip it back, then lower it again.
                float lift = (float) Math.sin(Math.PI * eatTimer / EAT_SECONDS);
                Matrix.setIdentityM(eatM, 0);
                Matrix.translateM(eatM, 0, 0.5f, 0.5f, 0.5f);
                Matrix.translateM(eatM, 0, 0f, 0.14f * lift, -0.12f * lift);
                Matrix.rotateM(eatM, 0, -55f * lift, 1f, 0f, 0f);
                Matrix.translateM(eatM, 0, -0.5f, -0.5f, -0.5f);
                Matrix.multiplyMM(eatMvp, 0, heldMvp, 0, eatM, 0);
                mvp = eatMvp;
            }
            program.use();
            GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES30.glUniform3f(uTint, 1f, 1f, 1f);
            atlas.bind();
            if (BlockType.isPlaceable((byte) held)) {
                overlay.draw(uTint, (byte) held, 0, 0, 0, HELD_SCALE, 1f);
            } else if (ItemModels.has((byte) held)) {
                overlay.drawModel(uTint, (byte) held, 0.5f, 0.5f, 0.5f, ItemModels.heldScale((byte) held));
            } else {
                overlay.drawSprite(uTint, (byte) held, 0.5f, 0.5f, 0.5f, HELD_SPRITE, false);
            }
        }

        if (frame++ % STATUS_EVERY_N_FRAMES == 0) {
            String line;
            if (debug) {
                line = "DEBUG\n" + camera.statusText() + "\n" + compassText() + "\n" + debugText();
                if (session != null) {
                    line += "\nLAN \u00B7 " + (session.players().all().size() + 1) + " online";
                }
            } else {
                line = camera.coordsText();
            }
            status.accept(line);
        }
    }

    private static final String[] POINTS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    /** Heading from the look direction: N at yaw 0 (facing -Z), E at a quarter turn. */
    private String compassText() {
        camera.getLook(look);
        double bearing = Math.toDegrees(Math.atan2(look[0], -look[2]));
        int degrees = (int) Math.round((bearing + 360.0) % 360.0);
        String point = POINTS[(int) Math.round(degrees / 45.0) % 8];
        return "Facing " + point + " " + degrees + "\u00B0";
    }

    private void countFps(long now) {
        fpsFrames++;
        long elapsed = now - fpsWindowStart;
        if (elapsed >= FPS_WINDOW_NS) {
            int measured = Math.round(fpsFrames * 1e9f / elapsed);
            latestFps = measured;
            fps.accept(measured);
            if (adaptiveQuality) adjustAdaptiveQuality(measured);
            fpsFrames = 0;
            fpsWindowStart = now;
        }
    }

    /** Sustained FPS windows avoid quality changes caused by a single busy frame. */
    private void adjustAdaptiveQuality(int measuredFps) {
        if (measuredFps < 24) {
            lowFpsWindows++;
            highFpsWindows = 0;
            if (lowFpsWindows >= 3 && renderDistance > 2) {
                renderDistance--;
                chunks.setRenderRadius(renderDistance);
                lowFpsWindows = 0;
            }
        } else if (measuredFps > 45) {
            highFpsWindows++;
            lowFpsWindows = 0;
            if (highFpsWindows >= 6 && renderDistance < 4) {
                renderDistance++;
                chunks.setRenderRadius(renderDistance);
                highFpsWindows = 0;
            }
        } else {
            lowFpsWindows = 0;
            highFpsWindows = 0;
        }
    }

    /**
     * Hold to break. A tap does nothing. After a short hold, the block shrinks and
     * darkens and breaks when the hold completes. Looking around does not stop it,
     * as long as the crosshair stays on the block. Moving the player (walking,
     * flying, jumping or falling) cancels it, so a block is never broken by accident
     * while you move through the world.
     */
    /** How much faster the held item mines this block (1 if it is not a suitable tool). */
    private float toolSpeed(byte block) {
        int held = inventory.selectedType();
        return held < 0 ? 1f : BlockType.toolSpeedFor((byte) held, block);
    }

    private void updateBreaking(int[] hit, float dt, float breakSeconds, boolean playerMoving) {
        boolean holding = actions.isHolding() && !playerMoving;
        boolean breakableHit = hit != null && isBreakable(hit);

        if (target == null) {
            if (holding && breakableHit) {
                pendingHold += dt;
                if (pendingHold >= HOLD_START_SECONDS) {
                    pendingHold = 0f;
                    byte blockType = world.get(hit[0], hit[1], hit[2]);
                    // A full inventory stops the break before it starts.
                    offAimTime = 0f;
                    target = hit;
                    targetType = blockType;
                    progress = 0f;
                    chunks.setHidden(target);
                }
            } else {
                pendingHold = 0f;
            }
            return;
        }

        boolean onTarget = hit != null && sameBlock(target, hit);
        if (holding && onTarget) {
            offAimTime = 0f;
            progress += dt * toolSpeed(targetType) / (breakSeconds * com.noxel3d.mod.ModRegistry.breakFactor(targetType));
            if (progress >= 1f) {
                breakBlock(target);
            }
        } else if (holding) {
            offAimTime += dt;
            if (offAimTime > AIM_GRACE_SECONDS) {
                revertBreak(dt);
            }
        } else {
            revertBreak(dt);
        }
    }

    private void revertBreak(float dt) {
        progress -= dt / REVERT_SECONDS;
        if (progress <= 0f) {
            progress = 0f;
            offAimTime = 0f;
            target = null;
            chunks.setHidden(null);
        }
    }

    /**
     * Highlight the block under the crosshair with a brighter cube, or a shrinking cube
     * while it is being broken. Bushes get no cube (their outline is enough), so they
     * keep their shape.
     */
    /** Draws the water surfaces with blending on, then restores the block shader. */
    private void drawWaterPass(float cx, float cz, float fx, float fz, float sr, float sg, float sb) {
        waterProgram.use();
        GLES30.glUniformMatrix4fv(wMvp, 1, false, mvp, 0);
        GLES30.glUniform3f(wSky, sr, sg, sb);
        float fogStart = renderDistance * World.CHUNK_SIZE * 0.55f;
        float fogEnd = renderDistance * World.CHUNK_SIZE * 0.95f;
        GLES30.glUniform2f(wFogRange, fogStart, fogEnd);
        GLES30.glUniform1f(wTime, waterTime);
        GLES30.glUniform1f(wWaveHeight, WaterSettings.waveHeight());
        GLES30.glUniform1f(wWaveLength, WaterSettings.waveLength());
        GLES30.glUniform1f(wWaveSpeed, WaterSettings.waveSpeed());
        GLES30.glUniform1f(wTopAlpha, WaterSettings.topAlpha());
        GLES30.glUniform1f(wSideAlpha, WaterSettings.sideAlpha());
        GLES30.glUniform1f(wSpecular, WaterSettings.specular());
        float[] light = WaterSettings.light();
        GLES30.glUniform3f(wLight, light[0], light[1], light[2]);
        float[] tint = WaterSettings.tint();
        GLES30.glUniform3f(wWaterTint, tint[0], tint[1], tint[2]);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        GLES30.glDepthMask(false);
        chunks.drawWater(cx, cz, fx, fz);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_BLEND);
        program.use();
    }

    /**
     * The animated water shader, or if that fails to build, the basic one. The reason for each
     * failure is logged. Returns null if neither can be built, and water is then not drawn.
     */
    private ShaderProgram createWaterProgram() {
        try {
            return new ShaderProgram(Shaders.WATER_VERTEX, Shaders.WATER_FRAGMENT);
        } catch (Throwable t) {
            android.util.Log.e("Noxel3D", "Animated water shader failed; using basic water", t);
        }
        try {
            return new ShaderProgram(Shaders.VERTEX, Shaders.WATER_BASIC_FRAGMENT);
        } catch (Throwable t) {
            android.util.Log.e("Noxel3D", "Basic water shader failed too; water is off", t);
            return null;
        }
    }

    /** Rebuilds changed water chunks and every boundary neighbor affected by the flow. */
    private void rebuildFlowChunks(java.util.Set<Long> cells) {
        if (cells.isEmpty()) return;
        java.util.Map<Long, int[]> representatives = new java.util.HashMap<>();
        java.util.Map<Long, java.util.Set<Long>> boundaryCells = new java.util.HashMap<>();
        for (long k : cells) {
            int x = com.noxel3d.world.FluidFlow.keyX(k);
            int z = com.noxel3d.world.FluidFlow.keyZ(k);
            int cx = Math.floorDiv(x, World.CHUNK_SIZE);
            int cz = Math.floorDiv(z, World.CHUNK_SIZE);
            long chunkKey = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
            representatives.putIfAbsent(chunkKey, new int[]{x, z});

            int lx = Math.floorMod(x, World.CHUNK_SIZE);
            int lz = Math.floorMod(z, World.CHUNK_SIZE);
            if (lx == 0 || lx == World.CHUNK_SIZE - 1
                    || lz == 0 || lz == World.CHUNK_SIZE - 1) {
                boundaryCells.computeIfAbsent(chunkKey, ignored -> new java.util.HashSet<>())
                        .add(com.noxel3d.world.FluidFlow.key(x, 0, z));
            }
        }
        for (int[] pos : representatives.values()) {
            chunks.rebuildFor(pos[0], pos[1]);
        }
        // Preserve the actual changed edge coordinates; using only chunk origins
        // misses east/south edges and the diagonal corner invalidation.
        for (java.util.Set<Long> edges : boundaryCells.values()) {
            for (long edge : edges) {
                chunks.rebuildFor(com.noxel3d.world.FluidFlow.keyX(edge),
                        com.noxel3d.world.FluidFlow.keyZ(edge));
            }
        }
    }

    private void drawHighlight(int[] hit) {
        if (target != null) {
            if (BlockType.isCross(targetType)) {
                // A bush shrinks and darkens as it is broken, instead of getting a cube.
                float size = 1f - 0.6f * progress;
                float tint = 1f - 0.6f * progress;
                overlay.drawSprite(uTint, targetType, target[0] + 0.5f, target[1] + 0.5f, target[2] + 0.5f,
                        size, true, tint);
            } else {
                float scale = HIGHLIGHT_SCALE - 0.5f * progress;
                float tint = HIGHLIGHT_TINT - 0.8f * progress;
                overlay.draw(uTint, targetType, target[0], target[1], target[2], scale, tint);
            }
        } else if (hit != null) {
            byte type = world.get(hit[0], hit[1], hit[2]);
            if (!BlockType.isCross(type)) {
                overlay.draw(uTint, type, hit[0], hit[1], hit[2], HIGHLIGHT_SCALE, HIGHLIGHT_TINT);
            }
        }
        // Restore normal brightness for anything drawn after this.
        GLES30.glUniform3f(uTint, 1f, 1f, 1f);
    }

    /** Breaks a block this player aimed at, and tells the session. */
    private void breakBlock(int[] pos) {
        byte broken = world.get(pos[0], pos[1], pos[2]);
        com.noxel3d.audio.SoundPlayer.play(BlockType.soundKind(broken), "break");
        if (journey != null) journey.event("break", BlockType.nameOf(broken));
        world.set(pos[0], pos[1], pos[2], BlockType.AIR);
        BlockType.behaviourOf(broken).onBreak(world, pos[0], pos[1], pos[2]);
        breakUnsupportedAbove(pos);
        if (walk != null && BlockType.toolSpeedFor((byte) inventory.selectedType(), broken) > 1f) {
            inventory.wearSelected();
        }
        if (walk != null) {
            dropped.spawn(BlockType.dropFor(broken), com.noxel3d.mod.ModRegistry.dropCount(broken),
                    pos[0] + 0.5f, pos[1] + 0.5f, pos[2] + 0.5f);
        }
        if (target != null) {
            target = null;
            progress = 0f;
            offAimTime = 0f;
            chunks.setHidden(null);
        }
        chunks.rebuildFor(pos[0], pos[2]);
        swingT = 0f;
        notifyBlockChanged();
        if (session != null) {
            session.sendBreak(pos[0], pos[1], pos[2]);
        }
    }

    /** A plant above a removed block has nothing under it, so it breaks too and drops its item. */
    private void breakUnsupportedAbove(int[] pos) {
        int ax = pos[0], ay = pos[1] + 1, az = pos[2];
        byte above = world.get(ax, ay, az);
        if (!BlockType.needsGround(above) || BlockType.isSolid(world.get(pos[0], pos[1], pos[2]))) return;
        world.set(ax, ay, az, BlockType.AIR);
        if (walk != null) {
            dropped.spawn(BlockType.dropFor(above), com.noxel3d.mod.ModRegistry.dropCount(above),
                    ax + 0.5f, ay + 0.5f, az + 0.5f);
        }
        chunks.rebuildFor(ax, az);
        if (session != null) {
            session.sendBreak(ax, ay, az);
        }
    }

    /** Starts eating: the item is used up now, and food arrives over the bites. */
    private void startEating(byte type, float food) {
        inventory.consumeSelected();
        eatType = type;
        eatFood = food;
        eatTimer = 0f;
        bitesDone = 0;
    }

    private void updateEating(float dt) {
        if (eatTimer < 0f) return;
        eatTimer += dt;
        while (bitesDone < BITE_TIMES.length && eatTimer >= BITE_TIMES[bitesDone]) {
            bitesDone++;
            java.util.function.Consumer<Float> eat = eatCallback;
            if (eat != null) eat.accept(eatFood / BITE_TIMES.length);
        }
        if (eatTimer >= EAT_SECONDS) eatTimer = -1f;
    }

    /** A block change received from the network. */
    private void setBlockFromNetwork(int x, int y, int z, byte type) {
        world.set(x, y, z, type);
        chunks.rebuildFor(x, z);
    }

    /** Host only: another player broke a block. Returns true if it was allowed. */
    private boolean applyBreakFromNetwork(int x, int y, int z) {
        byte t = world.get(x, y, z);
        if (!BlockType.isBreakable(t)) return false;
        world.set(x, y, z, BlockType.AIR);
        if (target != null && target[0] == x && target[1] == y && target[2] == z) {
            target = null;
            progress = 0f;
            offAimTime = 0f;
            chunks.setHidden(null);
        }
        chunks.rebuildFor(x, z);
        return true;
    }

    private boolean isBreakable(int[] pos) {
        byte t = world.get(pos[0], pos[1], pos[2]);
        return BlockType.isBreakable(t);
    }

    private static boolean sameBlock(int[] a, int[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }
}
