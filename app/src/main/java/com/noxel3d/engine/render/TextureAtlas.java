package com.noxel3d.engine.render;

import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLUtils;

import com.noxel3d.world.BlockType;

import java.util.Random;

/**
 * Procedurally generated 16x16 tiles packed in one 64x16 atlas.
 * Tile order is given by BlockType.TILE_*. Must be uploaded on the GL thread.
 */
public final class TextureAtlas {

    public static final int TILE = 16;
    public static final int TILE_COUNT = BlockType.ATLAS_TILES;
    public static final int WIDTH = TILE * TILE_COUNT;
    public static final int HEIGHT = TILE;

    /** Width of one tile in atlas UV space. */
    public static final float TILE_U = 1f / TILE_COUNT;

    private int textureId;

    public void upload() {
        int[] pixels = generatePixels(1337L);
        Bitmap bitmap = Bitmap.createBitmap(pixels, WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        int[] ids = new int[1];
        try {
            GLES30.glGenTextures(1, ids, 0);
            if (ids[0] == 0) throw new IllegalStateException("Unable to create atlas texture");
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);

            // Replace an earlier upload only when it belongs to this live context.
            if (textureId != 0) GLES30.glDeleteTextures(1, new int[]{textureId}, 0);
            textureId = ids[0];
            ids[0] = 0;
        } finally {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
            if (ids[0] != 0) GLES30.glDeleteTextures(1, ids, 0);
            if (!bitmap.isRecycled()) bitmap.recycle();
        }
    }

    /** Call when EGL has replaced/lost the context; old texture names are already invalid. */
    public void onContextLost() {
        textureId = 0;
    }

    /** Deletes the atlas texture while its owning GL context is current. */
    public void release() {
        if (textureId == 0) return;
        GLES30.glDeleteTextures(1, new int[]{textureId}, 0);
        textureId = 0;
    }

    public void bind() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textureId);
    }

    /** Same pixels as the GL atlas, for building item icons on the UI side. */
    public static int[] pixelsForIcons() {
        return generatePixels(1337L);
    }

    private static int[] generatePixels(long seed) {
        int[] px = new int[WIDTH * HEIGHT];
        Random rnd = new Random(seed);
        fillGrassTop(px, BlockType.TILE_GRASS_TOP * TILE, rnd);
        // The dirt is made first, because the grass side and the ores copy pixels from it and from stone.
        fillDirt(px, BlockType.TILE_DIRT * TILE, rnd);
        fillGrassSide(px, BlockType.TILE_GRASS_SIDE * TILE, rnd);
        copyRows(px, BlockType.TILE_GRASS_SIDE * TILE, BlockType.TILE_DIRT * TILE, 4);
        fillStone(px, BlockType.TILE_STONE * TILE, rnd);
        fillUnbreakable(px, BlockType.TILE_UNBREAKABLE * TILE, rnd);
        fillLogSide(px, BlockType.TILE_LOG_SIDE * TILE, rnd);
        fillLogTop(px, BlockType.TILE_LOG_TOP * TILE, rnd);
        fillLeaves(px, BlockType.TILE_LEAVES * TILE, rnd);
        fillBush(px, BlockType.TILE_BUSH * TILE, rnd);
        fillBlueberry(px, BlockType.TILE_BLUEBERRY * TILE, rnd);
        fillPlanks(px, BlockType.TILE_PLANKS * TILE, rnd);
        fillStick(px, BlockType.TILE_STICK * TILE, rnd);
        fillWater(px, BlockType.TILE_WATER * TILE, rnd);
        fillDeepslate(px, BlockType.TILE_DEEPSLATE * TILE, rnd);
        // Ores keep the exact pixels of the stone around them and add only the copper flecks.
        fillOreFrom(px, BlockType.TILE_DEEP_COPPER * TILE, BlockType.TILE_DEEPSLATE * TILE, rnd, 40, 185, 115, 60);
        fillOreFrom(px, BlockType.TILE_STONE_COPPER * TILE, BlockType.TILE_STONE * TILE, rnd, 30, 190, 120, 70);
        fillRawCopper(px, BlockType.TILE_RAW_COPPER * TILE, rnd);
        fillCobblestone(px, BlockType.TILE_COBBLESTONE * TILE, rnd);
        fillBricks(px, BlockType.TILE_STONE_BRICKS * TILE, rnd, 124, 124, 128);
        fillBricks(px, BlockType.TILE_DEEP_BRICKS * TILE, rnd, 60, 62, 70);
        fillCopperBlock(px, BlockType.TILE_COPPER_BLOCK * TILE, rnd);
        fillOreFrom(px, BlockType.TILE_COAL_ORE * TILE, BlockType.TILE_STONE * TILE, rnd, 25, 28, 28, 28);
        fillCoalLump(px, BlockType.TILE_COAL * TILE, rnd);
        for (com.noxel3d.mod.ModRegistry.Entry e : com.noxel3d.mod.ModRegistry.entries()) {
            if (e.pixels != null) copyTile(px, e.tile * TILE, e.pixels);
            else fillFlat(px, e.tile * TILE, e.r, e.g, e.b, rnd);
        }
        return px;
    }

    private static void fillGrassTop(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                writeGrass(px, y * WIDTH + ox + x, rnd);
            }
        }
    }

    private static void fillGrassSide(int[] px, int ox, Random rnd) {
        for (int x = 0; x < TILE; x++) {
            // Grass covers roughly 30% of the side: 4 or 5 of 16 rows.
            int depth = rnd.nextInt(3) == 0 ? 4 : 5;
            for (int y = 0; y < TILE; y++) {
                int idx = y * WIDTH + ox + x;
                if (y < depth) {
                    writeGrass(px, idx, rnd);
                } else {
                    writeDirt(px, idx, rnd);
                }
            }
        }
    }

    private static void fillDirt(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                writeDirt(px, y * WIDTH + ox + x, rnd);
            }
        }
    }

    private static void fillStone(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                writeStone(px, y * WIDTH + ox + x, rnd);
            }
        }
    }

    private static void writeGrass(int[] px, int idx, Random rnd) {
        int n = rnd.nextInt(33) - 16;
        int r = 92 + n, g = 156 + n, b = 56 + n / 2;
        int roll = rnd.nextInt(12);
        if (roll == 0) { r -= 22; g -= 26; b -= 14; }    // dark blade
        else if (roll == 1) { r += 12; g += 14; b += 6; } // light blade
        put(px, idx, r, g, b);
    }

    private static void writeDirt(int[] px, int idx, Random rnd) {
        int n = rnd.nextInt(37) - 18;
        int r = 130 + n, g = 94 + n, b = 58 + n / 2;
        int roll = rnd.nextInt(30);
        if (roll < 6) { r -= 30; g -= 24; b -= 16; }      // dark specks
        else if (roll == 6) { r = 150; g = 148; b = 140; } // pebble
        put(px, idx, r, g, b);
    }

    private static void writeStone(int[] px, int idx, Random rnd) {
        int n = rnd.nextInt(29) - 14;
        int r = 126 + n, g = 126 + n, b = 128 + n;
        int roll = rnd.nextInt(16);
        if (roll < 3) { r -= 20; g -= 20; b -= 20; }       // shadowed patch
        else if (roll == 3) { r += 25; g += 25; b += 25; }  // light fleck
        put(px, idx, r, g, b);
    }

    private static void fillUnbreakable(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                writeUnbreakable(px, y * WIDTH + ox + x, rnd);
            }
        }
    }

    /** Blackish gray bedrock with dark cracks. */
    private static void writeUnbreakable(int[] px, int idx, Random rnd) {
        int n = rnd.nextInt(17) - 8;
        int r = 46 + n, g = 46 + n, b = 49 + n;
        int roll = rnd.nextInt(14);
        if (roll < 3) { r -= 20; g -= 20; b -= 20; }
        else if (roll == 3) { r += 14; g += 14; b += 14; }
        put(px, idx, r, g, b);
    }

    /** Bark: vertical streaks with a few knots. */
    private static void fillLogSide(int[] px, int ox, Random rnd) {
        int[] columnShade = new int[TILE];
        for (int x = 0; x < TILE; x++) columnShade[x] = rnd.nextInt(29) - 14;
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int idx = y * WIDTH + ox + x;
                int n = rnd.nextInt(13) - 6;
                int r = 112 + n + columnShade[x];
                int g = 82 + n + columnShade[x] * 3 / 4;
                int b = 48 + n + columnShade[x] / 2;
                if (rnd.nextInt(60) == 0) { r = 70; g = 50; b = 30; }   // knot
                put(px, idx, r, g, b);
            }
        }
    }

    /** Cut end: light wood with darker growth rings around the center. */
    private static void fillLogTop(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                double dx = x - 7.5;
                double dy = y - 7.5;
                double d = Math.sqrt(dx * dx + dy * dy);
                boolean darkRing = ((int) (d * 1.2)) % 2 == 1;
                int base = darkRing ? 150 : 196;
                int n = rnd.nextInt(17) - 8;
                int r = base + n;
                int g = base - 40 + n;
                int b = base - 90 + n;
                if (d < 1.2) { r -= 30; g -= 30; b -= 30; }             // pith
                put(px, y * WIDTH + ox + x, r, g, b);
            }
        }
    }

    /** Leaves: green with dark and light specks. */
    private static void fillLeaves(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(37) - 18;
                int r = 52 + n, g = 124 + n, b = 44 + n / 2;
                int roll = rnd.nextInt(16);
                if (roll < 3) { r = 30; g = 84; b = 28; }        // shadowed leaf
                else if (roll == 3) { r = 88; g = 160; b = 64; } // sunlit leaf
                put(px, y * WIDTH + ox + x, r, g, b);
            }
        }
    }

    /**
     * Bush: several overlapping leaf clumps with a jagged outline. Leaves are lighter
     * on top and darker underneath, with a darker rim and a few blueberries.
     */
    private static void fillBush(int[] px, int ox, Random rnd) {
        // Leaf clumps: centre x, centre y, radius
        double[][] clumps = {
                {5.5, 6.0, 4.0}, {10.5, 5.5, 3.8}, {8.0, 9.5, 4.6},
                {4.2, 10.4, 3.2}, {11.8, 10.2, 3.2}, {8.0, 4.2, 2.8}
        };
        // Blueberry clusters: top-left pixel of each 2x2 berry
        int[][] berries = {{6, 7}, {10, 8}, {8, 11}, {4, 12}, {12, 11}};

        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int idx = y * WIDTH + ox + x;

                // Distance to the nearest clump; negative means inside a clump.
                double best = 1e9;
                for (double[] c : clumps) {
                    double dx = x + 0.5 - c[0];
                    double dy = y + 0.5 - c[1];
                    best = Math.min(best, Math.sqrt(dx * dx + dy * dy) - c[2]);
                }
                // A little roughness on the outline so it isn't a perfect circle.
                double edge = best + (rnd.nextDouble() - 0.5) * 0.7;
                if (edge > 0.0) {
                    putA(px, idx, 0, 0, 0, 0);
                    continue;
                }

                if (isBerry(x, y, berries)) {
                    boolean highlight = isBerryHighlight(x, y, berries);
                    if (highlight) {
                        putA(px, idx, 130, 158, 245, 255);
                    } else {
                        int n = rnd.nextInt(17) - 8;
                        putA(px, idx, 58 + n, 88 + n, 206 + n / 2, 255);
                    }
                    continue;
                }

                // Leaves: lighter at the top, darker at the bottom.
                double t = (double) y / TILE;
                int r = (int) (38 + (1.0 - t) * 26);
                int g = (int) (104 + (1.0 - t) * 48);
                int b = (int) (34 + (1.0 - t) * 14);

                // Shade near the outline, so each clump reads as a rounded shape.
                if (edge > -1.1) {
                    r -= 18;
                    g -= 26;
                    b -= 10;
                }

                int n = rnd.nextInt(25) - 12;
                if (rnd.nextInt(12) == 0) {       // light leaf tip
                    r += 22;
                    g += 30;
                    b += 8;
                } else if (rnd.nextInt(12) == 0) { // dark gap between leaves
                    r -= 20;
                    g -= 30;
                    b -= 10;
                }
                putA(px, idx, r + n, g + n, b + n / 2, 255);
            }
        }
    }

    private static boolean isBerry(int x, int y, int[][] berries) {
        for (int[] b : berries) {
            if (x >= b[0] && x <= b[0] + 1 && y >= b[1] && y <= b[1] + 1) return true;
        }
        return false;
    }

    /** The top-left pixel of each berry is brighter, which gives it a shine. */
    private static boolean isBerryHighlight(int x, int y, int[][] berries) {
        for (int[] b : berries) {
            if (x == b[0] && y == b[1]) return true;
        }
        return false;
    }

    /** A cluster of four blueberries on a transparent background. */
    /**
     * Blueberry: an opaque berry skin with dusty bloom highlights and a dark crown at the
     * top. It is opaque so that a 3D berry shows the texture on every part of its surface.
     */
    private static void fillBlueberry(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int idx = y * WIDTH + ox + x;
                double dx = x + 0.5 - 8, dy = y + 0.5 - 8;
                double r = Math.sqrt(dx * dx + dy * dy);
                int n = rnd.nextInt(15) - 7;
                if (r < 2.2) {
                    // The crown: a dark dip where the stem was.
                    putA(px, idx, 26 + n, 30 + n, 74 + n / 2, 255);
                } else if (rnd.nextInt(100) < 12) {
                    // Bloom: the pale dusting on the skin.
                    putA(px, idx, 128 + n, 146 + n, 226 + n / 2, 255);
                } else {
                    // Skin: deep blue with a slight shade towards the edge.
                    int shade = (int) Math.round(r * 3.0);
                    putA(px, idx, 44 + n - shade, 58 + n - shade, 150 + n / 2 - shade, 255);
                }
            }
        }
    }

    /** Planks: four boards with seams, joints and a little grain. */
    private static void fillPlanks(int[] px, int ox, Random rnd) {
        int[] boardTone = new int[4];
        for (int b = 0; b < 4; b++) boardTone[b] = rnd.nextInt(19) - 9;
        for (int y = 0; y < TILE; y++) {
            int board = y / 4;
            for (int x = 0; x < TILE; x++) {
                int tone = boardTone[board];
                int n = rnd.nextInt(13) - 6;
                int r = 176 + tone + n;
                int g = 134 + tone + n;
                int b = 80 + tone / 2 + n / 2;
                if (y % 4 == 0) { r -= 40; g -= 34; b -= 22; }          // seam between boards
                if ((x + board * 5) % 8 == 0) { r -= 28; g -= 22; b -= 16; } // joint
                if (rnd.nextInt(70) == 0) { r += 20; g += 18; b += 12; }   // grain
                put(px, y * WIDTH + ox + x, r, g, b);
            }
        }
    }

    /** A stick: a diagonal wooden rod on a transparent background. */
    /**
     * Stick: opaque wood with long grain running along the stick and a darker bark edge.
     * Opaque, so every face of the 3D stick shows wood.
     */
    private static void fillStick(int[] px, int ox, Random rnd) {
        int[] streak = new int[TILE];
        for (int x = 0; x < TILE; x++) streak[x] = rnd.nextInt(13) - 6;
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int idx = y * WIDTH + ox + x;
                int n = rnd.nextInt(9) - 4;
                if (x == 0 || x == TILE - 1) {
                    putA(px, idx, 92 + n, 60 + n, 32 + n / 2, 255);
                } else {
                    putA(px, idx, 158 + streak[x] + n, 110 + streak[x] + n, 62 + n / 2, 255);
                }
            }
        }
    }

    /** Deepslate: dense grey-blue stone with fine cracks. Harder and darker than stone. */
    private static void fillDeepslate(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(13) - 6;
                int crack = (x * 7 + y * 3) % 11 == 0 ? -25 : 0;
                putA(px, y * WIDTH + ox + x, 64 + n + crack, 66 + n + crack, 74 + n + crack, 255);
            }
        }
    }

    /** Copies the pixels of rows fromRow to the bottom of the tile from one tile to another. */
    private static void copyRows(int[] px, int dstOx, int srcOx, int fromRow) {
        for (int y = fromRow; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                px[y * WIDTH + dstOx + x] = px[y * WIDTH + srcOx + x];
            }
        }
    }

    /** Copper ore: the same pixels as the stone around it, with copper-coloured flecks. */
    private static void fillOreFrom(int[] px, int dstOx, int srcOx, Random rnd, int chance,
                                    int cr, int cg, int cb) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int idx = y * WIDTH + dstOx + x;
                if (rnd.nextInt(100) < chance) {
                    int n = rnd.nextInt(11) - 5;
                    putA(px, idx, cr + n, cg + n, cb + n, 255);
                } else {
                    px[idx] = px[y * WIDTH + srcOx + x];
                }
            }
        }
    }

    /** Copper ore: the stone or deepslate around it, with copper-coloured flecks. */
    private static void fillOre(int[] px, int ox, Random rnd, int br, int bg, int bb,
                                int cr, int cg, int cb, int chance) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(11) - 5;
                if (rnd.nextInt(100) < chance) {
                    putA(px, y * WIDTH + ox + x, cr + n, cg + n, cb + n, 255);
                } else {
                    putA(px, y * WIDTH + ox + x, br + n, bg + n, bb + n, 255);
                }
            }
        }
    }

    /** Raw copper: a rough copper lump on a dark background. */
    private static void fillRawCopper(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                double dx = x - 7.5, dy = y - 7.5;
                boolean lump = dx * dx + dy * dy < 40 + rnd.nextInt(8);
                int n = rnd.nextInt(15) - 7;
                if (lump) putA(px, y * WIDTH + ox + x, 200 + n, 120 + n, 70 + n, 255);
                else putA(px, y * WIDTH + ox + x, 60, 50, 44, 255);
            }
        }
    }

    /** Cobblestone: rounded grey stones with dark seams between them. */
    private static void fillCobblestone(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                double cx = x % 6 - 2.5, cy = y % 6 - 2.5;
                boolean seam = cx * cx + cy * cy > 5.5;
                int n = rnd.nextInt(13) - 6;
                if (seam) putA(px, y * WIDTH + ox + x, 70 + n, 70 + n, 72 + n, 255);
                else putA(px, y * WIDTH + ox + x, 128 + n, 128 + n, 132 + n, 255);
            }
        }
    }

    /** Brick: rows of blocks with mortar lines between them. */
    private static void fillBricks(int[] px, int ox, Random rnd, int r, int g, int b) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int row = y / 4;
                int shift = (row % 2) * 4;
                boolean mortar = y % 4 == 0 || (x + shift) % 8 == 0;
                int n = rnd.nextInt(9) - 4;
                if (mortar) putA(px, y * WIDTH + ox + x, r - 40 + n, g - 40 + n, b - 40 + n, 255);
                else putA(px, y * WIDTH + ox + x, r + n, g + n, b + n, 255);
            }
        }
    }

    /** Copper block: a polished copper surface with a bevelled border. */
    private static void fillCopperBlock(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(9) - 4;
                boolean edge = x == 0 || y == 0 || x == TILE - 1 || y == TILE - 1;
                if (edge) putA(px, y * WIDTH + ox + x, 240 + n, 150 + n, 100 + n, 255);
                else putA(px, y * WIDTH + ox + x, 190 + n, 110 + n, 62 + n, 255);
            }
        }
    }

    /** Coal: a black lump on the dark background, like raw copper. */
    private static void fillCoalLump(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                double dx = x - 7.5, dy = y - 7.5;
                boolean lump = dx * dx + dy * dy < 36 + rnd.nextInt(8);
                int n = rnd.nextInt(9) - 4;
                if (lump) putA(px, y * WIDTH + ox + x, 22 + n, 22 + n, 24 + n, 255);
                else putA(px, y * WIDTH + ox + x, 60, 50, 44, 255);
            }
        }
    }

    /** Water: deep blue with soft ripples. Opaque here; the shader makes it translucent. */
    private static void fillWater(int[] px, int ox, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(11) - 5;
                int ripple = (int) Math.round(6 * Math.sin(x * 0.9 + y * 0.4));
                putA(px, y * WIDTH + ox + x, 36 + n, 96 + n + ripple, 180 + n / 2 + ripple, 255);
            }
        }
    }

    /** A mod block or item: its colour with a little noise, so it looks like the built-in blocks. */
    private static void fillFlat(int[] px, int ox, int r, int g, int b, Random rnd) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                int n = rnd.nextInt(17) - 8;
                put(px, y * WIDTH + ox + x, r + n, g + n, b + n);
            }
        }
    }

    /** A mod texture: a 16x16 image copied into its tile. */
    private static void copyTile(int[] px, int ox, int[] src) {
        for (int y = 0; y < TILE; y++) {
            for (int x = 0; x < TILE; x++) {
                px[y * WIDTH + ox + x] = src[y * TILE + x];
            }
        }
    }

    private static void putA(int[] px, int idx, int r, int g, int b, int a) {
        px[idx] = (clamp(a) << 24) | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static void put(int[] px, int idx, int r, int g, int b) {
        px[idx] = 0xFF000000 | (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}
