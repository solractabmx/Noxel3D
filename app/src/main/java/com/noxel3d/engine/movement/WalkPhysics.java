package com.noxel3d.engine.movement;

import com.noxel3d.engine.camera.Camera;
import com.noxel3d.world.BlockType;
import com.noxel3d.world.World;

/**
 * Ground walking with gravity, jumping, auto-jump, fall damage, and slow walking
 * through bushes. Bushes do not block the player. Feet position is owned here; the
 * camera eye is placed above it.
 */
public final class WalkPhysics {

    private static final float WALK_SPEED = 0.07f;
    private static final float SPRINT_MULTIPLIER = 1.6f;
    private static final float BUSH_SLOW = 0.5f;
    private static final float GRAVITY = 0.02f;
    /** Swimming: slower, gentler gravity, a capped sink speed, and a stroke upward while jump is held. */
    private static final float SWIM_SLOW = 0.55f;
    private static final float SWIM_GRAVITY = 0.3f;
    private static final float SWIM_SINK = 0.06f;
    private static final float SWIM_STROKE = 0.09f;
    private static final float JUMP_VELOCITY = 0.36f;
    private static final float STEP_VELOCITY = 0.24f;
    private static final float MAX_FALL = 0.6f;
    private static final float EYE_HEIGHT = 1.6f;
    private static final float HALF_WIDTH = 0.3f;
    private static final float PLAYER_HEIGHT = 1.8f;
    private static final float RESET_BELOW_Y = -70f;
    private static final float EPS = 1e-4f;
    /** Falls up to this many blocks are safe. */
    private static final float SAFE_FALL = 5f;

    private final float spawnX, spawnY, spawnZ;
    private float x, y, z;
    private float velY;
    private boolean onGround;
    private volatile boolean sprint;
    /** Highest point since the player last stood on the ground. */
    private float peakY;
    private int pendingDamage;

    public WalkPhysics(float spawnX, float spawnY, float spawnZ) {
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.spawnZ = spawnZ;
        reset();
    }

    public void setSprint(boolean on) {
        sprint = on;
    }

    /** Damage from landings since the last call. Resets to zero. */
    public int takeFallDamage() {
        int d = pendingDamage;
        pendingDamage = 0;
        return d;
    }

    /** Moves the player somewhere without fall damage (used for respawning). */
    public float footX() { return x; }

    public float footY() { return y; }

    public float footZ() { return z; }

    public boolean isOnGround() {
        return onGround;
    }

    public void teleport(float nx, float ny, float nz) {
        x = nx;
        y = ny;
        z = nz;
        velY = 0f;
        onGround = false;
        peakY = ny;
        pendingDamage = 0;
    }

    /** Largest distance moved in one collision step. Shorter steps cannot pass through a block. */
    private static final float MAX_STEP = 0.2f;

    public void step(Camera camera, World world, float forward, float strafe, boolean jump) {
        // A player who starts inside a block (spawn, teleport) is lifted out of it first.
        // Otherwise collision is off for that move and the player falls through the ground.
        float[] q = {x, y, z};
        if (embeddedInSolid(world, q)) {
            for (int i = 0; i < 64 && embeddedInSolid(world, q); i++) q[1] += 0.25f;
            x = q[0];
            y = q[1];
            z = q[2];
            velY = 0f;
        }

        boolean swimming = inWater(world);
        float speed = sprint ? WALK_SPEED * SPRINT_MULTIPLIER : WALK_SPEED;
        if (inBush(world)) speed *= BUSH_SLOW;
        if (swimming) speed *= SWIM_SLOW;

        float yaw = camera.getYaw();
        float fx = (float) Math.sin(yaw), fz = (float) -Math.cos(yaw);
        float rx = (float) Math.cos(yaw), rz = (float) Math.sin(yaw);
        float dx = fx * forward + rx * strafe;
        float dz = fz * forward + rz * strafe;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        if (len > 1e-4f) {
            dx = dx / len * speed;
            dz = dz / len * speed;
        } else {
            dx = 0f;
            dz = 0f;
        }

        if (swimming) {
            if (jump) velY = Math.max(velY, SWIM_STROKE);
            velY = Math.max(velY - GRAVITY * SWIM_GRAVITY, -SWIM_SINK);
            peakY = y;     // no fall damage from inside water
        } else {
            if (jump && onGround) {
                velY = JUMP_VELOCITY;
                onGround = false;
            }
            velY = Math.max(velY - GRAVITY, -MAX_FALL);
        }

        boolean wasOnGround = onGround;
        float[] p = {x, y, z};
        boolean[] hit = new boolean[1];

        // Horizontal: each axis on its own, so a wall stops that axis and the player slides along it.
        float wantX = x + dx, wantZ = z + dz;
        sweep(world, p, 0, dx, hit);
        boolean hitX = hit[0];
        sweep(world, p, 2, dz, hit);
        boolean hitZ = hit[0];
        if ((hitX || hitZ) && onGround) tryAutoJump(world, wantX, wantZ);

        // Vertical: landing stops the fall; a ceiling stops the jump.
        sweep(world, p, 1, velY, hit);
        if (hit[0]) {
            if (velY < 0f) onGround = true;
            velY = 0f;
        } else {
            onGround = false;
        }
        x = p[0];
        y = p[1];
        z = p[2];

        // Landing after a long fall hurts: 1 point per block beyond the safe height, rising.
        if (onGround && !wasOnGround) {
            float fall = peakY - y;
            if (fall > SAFE_FALL) pendingDamage += (int) Math.ceil(fall - SAFE_FALL + 1f);
        }
        if (onGround) peakY = y;
        else if (y > peakY) peakY = y;

        if (y < RESET_BELOW_Y) reset();

        camera.setPosition(x, y + EYE_HEIGHT, z);
    }

    /**
     * Moves p along one axis (0 = x, 1 = y, 2 = z) by delta. The move is cut into steps, and
     * when a step would overlap a solid block the exact contact point is found by bisection,
     * so the player stops flush with the surface. hit[0] reports whether the move was stopped.
     * A player who starts inside a block (after a teleport, say) is allowed to move out.
     */
    private static void sweep(World w, float[] p, int axis, float delta, boolean[] hit) {
        hit[0] = false;
        if (delta == 0f) return;
        boolean embedded = embeddedInSolid(w, p);
        int steps = Math.max(1, (int) Math.ceil(Math.abs(delta) / MAX_STEP));
        float d = delta / steps;
        for (int i = 0; i < steps; i++) {
            float from = p[axis];
            p[axis] = from + d;
            if (!embedded && blocked(w, p)) {
                float free = from, stopAt = from + d;
                for (int k = 0; k < 12; k++) {
                    float mid = (free + stopAt) * 0.5f;
                    p[axis] = mid;
                    if (blocked(w, p)) stopAt = mid;
                    else free = mid;
                }
                p[axis] = free;
                hit[0] = true;
                return;
            }
        }
    }

    /** True only when loaded solid blocks overlap the player; unloaded chunks are not embedded terrain. */
    private static boolean embeddedInSolid(World w, float[] p) {
        int x0 = (int) Math.floor(p[0] - HALF_WIDTH + EPS);
        int x1 = (int) Math.floor(p[0] + HALF_WIDTH - EPS);
        int y0 = (int) Math.floor(p[1] + EPS);
        int y1 = (int) Math.floor(p[1] + PLAYER_HEIGHT - EPS);
        int z0 = (int) Math.floor(p[2] - HALF_WIDTH + EPS);
        int z1 = (int) Math.floor(p[2] + HALF_WIDTH - EPS);
        for (int ix = x0; ix <= x1; ix++) {
            for (int iy = y0; iy <= y1; iy++) {
                if (iy < World.MIN_Y || iy > World.MAX_Y) continue;
                for (int iz = z0; iz <= z1; iz++) {
                    if (w.isLoaded(ix, iz) && solid(w.getLoaded(ix, iy, iz))) return true;
                }
            }
        }
        return false;
    }

    /** Whether the player's box, with its feet at p[1], overlaps any solid block. */
    private static boolean blocked(World w, float[] p) {
        int x0 = (int) Math.floor(p[0] - HALF_WIDTH + EPS);
        int x1 = (int) Math.floor(p[0] + HALF_WIDTH - EPS);
        int y0 = (int) Math.floor(p[1] + EPS);
        int y1 = (int) Math.floor(p[1] + PLAYER_HEIGHT - EPS);
        int z0 = (int) Math.floor(p[2] - HALF_WIDTH + EPS);
        int z1 = (int) Math.floor(p[2] + HALF_WIDTH - EPS);
        for (int ix = x0; ix <= x1; ix++) {
            for (int iy = y0; iy <= y1; iy++) {
                for (int iz = z0; iz <= z1; iz++) {
                    if (iy < World.MIN_Y || iy > World.MAX_Y) continue;
                    // Do not generate terrain synchronously during collision checks. An unloaded
                    // chunk is a temporary solid boundary until the streaming worker publishes it.
                    if (!w.isLoaded(ix, iz) || solid(w.getLoaded(ix, iy, iz))) return true;
                }
            }
        }
        return false;
    }

    private void reset() {
        teleport(spawnX, spawnY, spawnZ);
    }

    /** The player's body (about 0.9 blocks up from the feet) is in water. */
    private boolean inWater(World world) {
        int fx = (int) Math.floor(x);
        int fz = (int) Math.floor(z);
        int by = (int) Math.floor(y + 0.9f);
        return BlockType.isFluid(world.getLoaded(fx, by, fz));
    }

    private boolean inBush(World world) {
        int fx = (int) Math.floor(x);
        int fy = (int) Math.floor(y);
        int fz = (int) Math.floor(z);
        return BlockType.slowsWalk(world.getLoaded(fx, fy, fz)) || BlockType.slowsWalk(world.getLoaded(fx, fy + 1, fz));
    }

    /** Bushes and water are walked through; only solid cubes stop the player. */
    private static boolean solid(byte t) {
        return BlockType.isSolid(t);
    }

    /**
     * Auto-jump: walking into a block one step high makes the player hop onto it, if the
     * player is on the ground and there is room above. Two-block walls still stop.
     */
    private void tryAutoJump(World world, float wantX, float wantZ) {
        float[] above = {wantX, y + 1.05f, wantZ};
        if (!blocked(world, above)) {
            velY = STEP_VELOCITY;
            onGround = false;
        }
    }
}
