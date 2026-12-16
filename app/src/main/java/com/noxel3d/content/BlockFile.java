package com.noxel3d.content;

import java.util.ArrayList;
import java.util.List;

/**
 * Reads block and item definitions from a text file (see assets/content/blocks.txt).
 * Blank lines and text after '#' are ignored. An error names its line.
 */
public final class BlockFile {

    private BlockFile() {}

    private static final class Section {
        final String name;
        final int line;
        int id = -1;
        int[] tiles;
        BlockDef.Render render = BlockDef.Render.CUBE;
        boolean item, placeable, creative, debug, unbreakable, transparent, passable, needsGround, swim, slow;
        float food;
        float hardness = 1f;
        int color = 0xFFC8C8C8;
        String dropName;
        int dropCount = 1;
        String behaviour;
        int level;
        String sound = "default";
        float density = 1.5f;
        String tool;
        float speed = 1f;
        int durability;
        String mine;

        Section(String name, int line) {
            this.name = name;
            this.line = line;
        }
    }

    public static List<BlockDef> parse(String text) {
        List<BlockDef> out = new ArrayList<>();
        Section cur = null;
        String[] lines = text.split("\n");
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String line = lines[i];
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;

            String[] tok = line.split("\\s+");
            String key = tok[0];
            if (key.equals("block")) {
                if (tok.length != 2) throw error(lineNo, "expected: block <name>");
                if (cur != null) out.add(build(cur));
                cur = new Section(tok[1], lineNo);
                continue;
            }
            if (cur == null) throw error(lineNo, "'" + key + "' must come after a block line");

            switch (key) {
                case "id":
                    cur.id = intArg(tok, lineNo);
                    break;
                case "tiles":
                    cur.tiles = tiles(tok, lineNo);
                    break;
                case "render":
                    cur.render = render(tok, lineNo);
                    break;
                case "item": cur.item = true; break;
                case "placeable": cur.placeable = true; break;
                case "creative": cur.creative = true; break;
                case "debug": cur.debug = true; break;
                case "unbreakable": cur.unbreakable = true; break;
                case "transparent": cur.transparent = true; break;
                case "passable": cur.passable = true; break;
                case "needsground": cur.needsGround = true; break;
                case "interact":
                    if (tok.length != 2) throw error(lineNo, "expected: interact swim|slow");
                    if (tok[1].equals("swim")) cur.swim = true;
                    else if (tok[1].equals("slow")) cur.slow = true;
                    else throw error(lineNo, "unknown interaction '" + tok[1] + "'");
                    break;
                case "food":
                    cur.food = floatArg(tok, lineNo);
                    break;
                case "hardness":
                    cur.hardness = floatArg(tok, lineNo);
                    break;
                case "color":
                    if (tok.length != 2) throw error(lineNo, "expected: color RRGGBB");
                    try {
                        cur.color = 0xFF000000 | Integer.parseInt(tok[1], 16);
                    } catch (NumberFormatException e) {
                        throw error(lineNo, "bad colour: " + tok[1]);
                    }
                    break;
                case "drop":
                    if (tok.length < 2 || tok.length > 3) throw error(lineNo, "expected: drop NAME [COUNT]");
                    cur.dropName = tok[1];
                    cur.dropCount = tok.length == 3 ? intArg(new String[]{"drop", tok[2]}, lineNo) : 1;
                    break;
                case "sound":
                    if (tok.length != 2) throw error(lineNo, "expected: sound <material>");
                    cur.sound = tok[1];
                    break;
                case "tool":
                    if (tok.length != 2) throw error(lineNo, "expected: tool pickaxe|axe|shovel");
                    cur.tool = tok[1];
                    break;
                case "speed":
                    cur.speed = floatArg(tok, lineNo);
                    break;
                case "durability":
                    cur.durability = intArg(tok, lineNo);
                    break;
                case "mine":
                    if (tok.length != 2) throw error(lineNo, "expected: mine pickaxe|axe|shovel");
                    cur.mine = tok[1];
                    break;
                case "density":
                    cur.density = floatArg(tok, lineNo);
                    break;
                case "level":
                    cur.level = intArg(tok, lineNo);
                    break;
                case "behaviour":
                    if (tok.length != 2) throw error(lineNo, "expected: behaviour NAME");
                    cur.behaviour = tok[1];
                    break;
                default:
                    throw error(lineNo, "unknown keyword '" + key + "'");
            }
        }
        if (cur != null) out.add(build(cur));
        return out;
    }

    private static BlockDef build(Section s) {
        if (s.id < 0) throw error(s.line, "block " + s.name + " needs an id");
        if (s.id > 127) throw error(s.line, "block " + s.name + " has an id above 127");
        if (s.tiles == null) throw error(s.line, "block " + s.name + " needs tiles");
        BlockDef d = new BlockDef((byte) s.id, "noxel:" + s.name, s.name, s.item, s.render, s.tiles);
        d.placeable = s.placeable;
        d.breakable = !s.unbreakable;
        d.creativePalette = s.creative;
        d.debugPalette = s.debug;
        d.transparent = s.transparent;
        d.passable = s.passable;
        d.needsGround = s.needsGround;
        d.fluid = s.swim;
        d.slowsWalk = s.slow;
        d.food = s.food;
        d.hardness = s.hardness;
        d.mapColor = s.color;
        d.dropName = s.dropName;
        d.dropCount = s.dropCount;
        d.behaviour = s.behaviour;
        d.fluidLevel = s.level;
        d.soundKind = s.sound;
        d.density = s.density;
        d.toolKind = s.tool;
        d.toolSpeed = s.speed;
        d.durability = s.durability;
        d.mineKind = s.mine;
        return d;
    }

    private static int[] tiles(String[] tok, int lineNo) {
        if (tok.length == 2) return BlockDef.same(intArg(tok, lineNo));
        if (tok.length == 7) {
            int[] out = new int[6];
            for (int f = 0; f < 6; f++) out[f] = intArg(new String[]{"tiles", tok[f + 1]}, lineNo);
            return out;
        }
        throw error(lineNo, "expected: tiles <one number> or six numbers");
    }

    private static BlockDef.Render render(String[] tok, int lineNo) {
        if (tok.length != 2) throw error(lineNo, "expected: render none|cube|cross|sprite");
        switch (tok[1]) {
            case "none": return BlockDef.Render.NONE;
            case "cube": return BlockDef.Render.CUBE;
            case "cross": return BlockDef.Render.CROSS;
            case "sprite": return BlockDef.Render.SPRITE;
            default: throw error(lineNo, "unknown render '" + tok[1] + "'");
        }
    }

    private static int intArg(String[] tok, int lineNo) {
        if (tok.length != 2) throw error(lineNo, "expected one whole number after '" + tok[0] + "'");
        try {
            return Integer.parseInt(tok[1]);
        } catch (NumberFormatException e) {
            throw error(lineNo, "not a whole number: " + tok[1]);
        }
    }

    private static float floatArg(String[] tok, int lineNo) {
        if (tok.length != 2) throw error(lineNo, "expected one number after '" + tok[0] + "'");
        try {
            return Float.parseFloat(tok[1]);
        } catch (NumberFormatException e) {
            throw error(lineNo, "not a number: " + tok[1]);
        }
    }

    private static IllegalArgumentException error(int lineNo, String message) {
        return new IllegalArgumentException("content line " + lineNo + ": " + message);
    }
}
