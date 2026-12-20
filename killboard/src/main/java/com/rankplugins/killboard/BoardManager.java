package com.rankplugins.killboard;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Physical Top 10 billboards: a big wall built out of real blocks (gold frame, sea-lantern lights,
 * dark panel). The names are drawn on both sides of the panel with huge text displays,
 * so they can be read from far away.
 */
public final class BoardManager {
    public static final class Board {
        final String id;
        String world = "world";
        int ox, oy, oz;                 // centre column of the base row
        BlockFace face = BlockFace.SOUTH; // direction the FRONT of the board points to
        int width = 15;
        int height = 10;
        float scale = 1.0f;             // multiplier on top of the auto-fit text size
        double textDy = 0;              // nudge the text up/down (blocks)
        boolean background = false;
        boolean flip = false;           // rotate the text 180 degrees if it shows mirrored
        UUID front, back;
        List<String> saved = new ArrayList<>(); // original blocks, restored on remove
        final Set<Long> cells = new HashSet<>();  // every block of the structure (for protection)

        Board(String id) { this.id = id; }
    }

    /** gold, silver, bronze, then cyan */
    private static final String[] RANK_HEX = {"FFD24A", "E4E4EE", "E08A3C", "6FC8FF", "6FC8FF", "6FC8FF", "6FC8FF", "6FC8FF", "6FC8FF", "6FC8FF"};

    private static String hex(String rgb) {
        StringBuilder sb = new StringBuilder("\u00a7x");
        for (char c : rgb.toCharArray()) sb.append('\u00a7').append(c);
        return sb.toString();
    }

    private interface CellSink { void put(int u, int v, int n, Material m); }

    private final KillBoard plugin;
    private final Store store;
    private final Map<String, Board> boards = new LinkedHashMap<>();

    BoardManager(KillBoard plugin, Store store) {
        this.plugin = plugin;
        this.store = store;
    }

    // ------------------------------------------------------------------ saving

    void load() {
        ConfigurationSection sec = store.yml.getConfigurationSection("boards");
        if (sec == null) return;
        for (String id : sec.getKeys(false)) {
            ConfigurationSection s = sec.getConfigurationSection(id);
            if (s == null || !s.contains("ox")) continue; // old hologram-style entry, ignore
            Board b = new Board(id);
            b.world = s.getString("world", "world");
            b.ox = s.getInt("ox");
            b.oy = s.getInt("oy");
            b.oz = s.getInt("oz");
            try {
                b.face = BlockFace.valueOf(s.getString("face", "SOUTH"));
            } catch (IllegalArgumentException ex) {
                b.face = BlockFace.SOUTH;
            }
            b.width = s.getInt("width", 15);
            b.height = s.getInt("height", 10);
            b.scale = (float) s.getDouble("scale", 1.0);
            b.textDy = s.getDouble("text-dy", 0);
            b.background = s.getBoolean("background", false);
            b.flip = s.getBoolean("flip", false);
            b.saved = new ArrayList<>(s.getStringList("saved"));
            boards.put(id, b);
            computeCells(b);
        }
    }

    void flush() {
        store.yml.set("boards", null);
        for (Board b : boards.values()) {
            String p = "boards." + b.id + ".";
            store.yml.set(p + "world", b.world);
            store.yml.set(p + "ox", b.ox);
            store.yml.set(p + "oy", b.oy);
            store.yml.set(p + "oz", b.oz);
            store.yml.set(p + "face", b.face.name());
            store.yml.set(p + "width", b.width);
            store.yml.set(p + "height", b.height);
            store.yml.set(p + "scale", b.scale);
            store.yml.set(p + "text-dy", b.textDy);
            store.yml.set(p + "background", b.background);
            store.yml.set(p + "flip", b.flip);
            store.yml.set(p + "saved", b.saved);
        }
    }

    // ------------------------------------------------------------------ edit API (used by commands)

    public List<String> ids() { return new ArrayList<>(boards.keySet()); }

    public Board get(String id) { return boards.get(id.toLowerCase()); }

    /** Builds a new billboard 4 blocks in front of {@code loc}, facing back towards the player. */
    public boolean create(String id, Location loc, int width, int height) {
        id = id.toLowerCase();
        if (boards.containsKey(id)) return false;
        Board b = new Board(id);
        place(b, loc, width, height);
        boards.put(id, b);
        computeCells(b);
        buildBlocks(b, true);
        changed();
        return true;
    }

    public boolean move(String id, Location loc) {
        Board b = get(id);
        if (b == null) return false;
        restoreBlocks(b);
        removeEntities(b);
        place(b, loc, b.width, b.height);
        computeCells(b);
        buildBlocks(b, true);
        changed();
        return true;
    }

    public boolean remove(String id) {
        Board b = boards.remove(id.toLowerCase());
        if (b == null) return false;
        restoreBlocks(b);
        removeEntities(b);
        changed();
        return true;
    }

    public boolean rebuild(String id) {
        Board b = get(id);
        if (b == null) return false;
        restoreBlocks(b);
        computeCells(b);
        buildBlocks(b, true);
        changed();
        return true;
    }

    public boolean setScale(String id, float scale) {
        Board b = get(id);
        if (b == null) return false;
        b.scale = Math.max(0.3f, Math.min(scale, 3f));
        changed();
        return true;
    }

    public boolean setBackground(String id, boolean on) {
        Board b = get(id);
        if (b == null) return false;
        b.background = on;
        changed();
        return true;
    }

    public boolean flip(String id) {
        Board b = get(id);
        if (b == null) return false;
        b.flip = !b.flip;
        changed();
        return true;
    }

    /** Moves only the text up/down (the blocks stay). */
    public boolean raiseText(String id, double blocks) {
        Board b = get(id);
        if (b == null) return false;
        b.textDy += blocks;
        changed();
        return true;
    }

    private void place(Board b, Location loc, int width, int height) {
        BlockFace look = lookFace(loc.getYaw());
        Block o = loc.getBlock().getRelative(look, 4);
        b.world = loc.getWorld().getName();
        b.ox = o.getX();
        b.oy = o.getY();
        b.oz = o.getZ();
        b.face = look.getOppositeFace();
        b.width = width;
        b.height = height;
    }

    private void changed() {
        store.dirty();
        plugin.refreshAll();
    }

    // ------------------------------------------------------------------ geometry

    private static BlockFace lookFace(float yaw) {
        float y = ((yaw % 360f) + 360f) % 360f;
        if (y >= 315f || y < 45f) return BlockFace.SOUTH;
        if (y < 135f) return BlockFace.WEST;
        if (y < 225f) return BlockFace.NORTH;
        return BlockFace.EAST;
    }

    private static float yawOf(BlockFace f) {
        return switch (f) {
            case WEST -> 90f;
            case NORTH -> 180f;
            case EAST -> 270f;
            default -> 0f;
        };
    }

    /** "right" direction (x, z) for someone looking at the FRONT of the board. */
    private static int[] right(BlockFace f) {
        return switch (f) {
            case NORTH -> new int[]{-1, 0};
            case EAST -> new int[]{0, -1};
            case WEST -> new int[]{0, 1};
            default -> new int[]{1, 0};
        };
    }

    /** world coordinates of a local cell: u = right (seen from the front), v = up, n = towards the viewer */
    private int[] coords(Board b, int u, int v, int n) {
        int[] r = right(b.face);
        return new int[]{b.ox + u * r[0] + n * b.face.getModX(), b.oy + v, b.oz + u * r[1] + n * b.face.getModZ()};
    }

    private static long key(int x, int y, int z) {
        return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | ((y + 2048) & 0xFFF);
    }

    private void computeCells(Board b) {
        b.cells.clear();
        layout(b, (u, v, n, m) -> {
            int[] c = coords(b, u, v, n);
            b.cells.add(key(c[0], c[1], c[2]));
        });
    }

    public boolean isProtected(Block bl) {
        long k = key(bl.getX(), bl.getY(), bl.getZ());
        String world = bl.getWorld().getName();
        for (Board b : boards.values()) {
            if (b.world.equals(world) && b.cells.contains(k)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ blocks

    private Material mat(String path, Material def) {
        Material m = Material.matchMaterial(plugin.getConfig().getString(path, def.name()));
        return m == null ? def : m;
    }

    /**
     * The design: a wide stepped base, two 3-deep gold-and-lantern pillars, and between them a thin dark panel
     * with a glowing gold frame (crying obsidian accents drip purple).
     */
    private void layout(Board b, CellSink out) {
        Material base = mat("structure.base", Material.POLISHED_BLACKSTONE_BRICKS);
        Material pillar = mat("structure.pillar", Material.POLISHED_BLACKSTONE_BRICKS);
        Material border = mat("structure.border", Material.GOLD_BLOCK);
        Material light = mat("structure.light", Material.SEA_LANTERN);
        Material accent = mat("structure.accent", Material.CRYING_OBSIDIAN);
        Material panel = mat("structure.panel", Material.BLACK_CONCRETE);
        int half = b.width / 2;
        int h = b.height;

        for (int u = -half - 2; u <= half + 2; u++) {
            for (int n = -1; n <= 1; n++) out.put(u, 0, n, base);
        }
        for (int side = -1; side <= 1; side += 2) {
            int u = side * half;
            for (int v = 1; v < h; v++) {
                for (int n = -1; n <= 1; n++) {
                    Material m;
                    if (v == h - 1) m = n == 0 ? light : border;
                    else if (n == 0) m = (v % 3 == 0) ? light : border;
                    else m = pillar;
                    out.put(u, v, n, m);
                }
            }
        }
        for (int u = -half + 1; u <= half - 1; u++) {
            for (int v = 1; v < h; v++) {
                Material m;
                if (v == 1 || v == h - 1) {
                    int k = Math.floorMod(u + v, 4);
                    m = k == 0 ? light : (k == 2 ? accent : border);
                } else {
                    m = panel;
                }
                out.put(u, v, 0, m);
            }
        }
    }

    private void buildBlocks(Board b, boolean saveOriginal) {
        World w = Bukkit.getWorld(b.world);
        if (w == null) return;
        if (saveOriginal) b.saved.clear();
        layout(b, (u, v, n, m) -> {
            int[] c = coords(b, u, v, n);
            Block bl = w.getBlockAt(c[0], c[1], c[2]);
            if (saveOriginal) b.saved.add(c[0] + "," + c[1] + "," + c[2] + "|" + bl.getBlockData().getAsString());
            bl.setType(m, false);
        });
    }

    private void restoreBlocks(Board b) {
        World w = Bukkit.getWorld(b.world);
        if (w == null) return;
        for (String s : b.saved) {
            try {
                String[] parts = s.split("\\|", 2);
                String[] c = parts[0].split(",");
                Block bl = w.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                try {
                    bl.setBlockData(Bukkit.createBlockData(parts[1]), false);
                } catch (IllegalArgumentException ex) {
                    bl.setType(Material.AIR, false);
                }
            } catch (RuntimeException ignored) {
                // corrupt line, skip
            }
        }
        b.saved.clear();
    }

    // ------------------------------------------------------------------ text entities

    void tick() {
        for (Board b : boards.values()) ensure(b);
    }

    void removeAll() {
        for (Board b : boards.values()) removeEntities(b);
    }

    private void removeEntities(Board b) {
        for (UUID id : new UUID[]{b.front, b.back}) {
            if (id == null) continue;
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        b.front = null;
        b.back = null;
        World w = Bukkit.getWorld(b.world);
        if (w != null) {
            Location c = new Location(w, b.ox + 0.5, b.oy + b.height / 2.0, b.oz + 0.5);
            purge(w, c, "killboard_" + b.id + "_f", Math.max(b.width, b.height));
            purge(w, c, "killboard_" + b.id + "_b", Math.max(b.width, b.height));
        }
    }

    private void purge(World w, Location c, String tag, double radius) {
        for (Entity e : w.getNearbyEntities(c, radius, radius, radius)) {
            if (e.getScoreboardTags().contains(tag)) e.remove();
        }
    }

    private void ensure(Board b) {
        World w = Bukkit.getWorld(b.world);
        if (w == null) return;
        double cx = b.ox + 0.5;
        double cz = b.oz + 0.5;
        if (!w.isChunkLoaded(((int) Math.floor(cx)) >> 4, ((int) Math.floor(cz)) >> 4)) return;

        double y = b.oy + (b.height + 1) / 2.0 + b.textDy;
        double nx = b.face.getModX() * 0.52;
        double nz = b.face.getModZ() * 0.52;
        float yaw = yawOf(b.face) + (b.flip ? 180f : 0f);
        String text = KillBoard.color(buildText(b));
        float s = autoScale(b) * b.scale;

        b.front = display(w, b.front, "killboard_" + b.id + "_f",
                new Location(w, cx + nx, y, cz + nz, yaw, 0f), text, s, b, Math.max(b.width, b.height));
        b.back = display(w, b.back, "killboard_" + b.id + "_b",
                new Location(w, cx - nx, y, cz - nz, yaw + 180f, 0f), text, s, b, Math.max(b.width, b.height));
    }

    private UUID display(World w, UUID id, String tag, Location loc, String text, float scale, Board b, double radius) {
        TextDisplay td = null;
        if (id != null && Bukkit.getEntity(id) instanceof TextDisplay existing && existing.isValid()) {
            td = existing;
        }
        if (td == null) {
            purge(w, loc, tag, radius);
            td = w.spawn(loc, TextDisplay.class);
            td.setPersistent(false); // re-created on every start, never duplicates
            td.addScoreboardTag(tag);
        } else {
            Location cur = td.getLocation();
            float dyaw = Math.abs((((cur.getYaw() - loc.getYaw()) % 360f) + 540f) % 360f - 180f);
            if (cur.distanceSquared(loc) > 0.0025 || dyaw > 1f) td.teleport(loc);
        }
        td.setText(text);
        td.setBillboard(Display.Billboard.FIXED);
        td.setLineWidth(1000);
        td.setShadowed(true);
        td.setSeeThrough(false);
        td.setBackgroundColor(b.background ? Color.fromARGB(150, 0, 0, 0) : Color.fromARGB(0, 0, 0, 0));
        td.setBrightness(new Display.Brightness(15, 15));
        td.setViewRange(3.0f); // 3x = readable from far away (server tracking range still applies)
        td.setTransformation(new Transformation(
                new Vector3f(0f, 0f, 0f),
                new AxisAngle4f(),
                new Vector3f(scale, scale, scale),
                new AxisAngle4f()));
        return td.getUniqueId();
    }

    /** Text size that fills the dark panel. */
    private float autoScale(Board b) {
        boolean roomy = b.height >= 12;
        int lines = 11 + (roomy ? 2 : 0);
        double rows = b.height - 3;            // dark rows between the gold frame
        double innerW = b.width - 2;
        float byHeight = (float) (rows / (lines * 0.25));
        float byWidth = (float) (innerW / 4.6);
        return Math.max(0.5f, Math.min(byHeight, byWidth));
    }

    // ------------------------------------------------------------------ look

    String buildText(Board b) {
        RankManager rm = plugin.ranks();
        boolean roomy = b.height >= 12;
        StringBuilder sb = new StringBuilder();
        sb.append(plugin.getConfig().getString("title", "&6&l\u2694 &e&lTOP 10 WARRIORS &6&l\u2694")).append('\n');
        if (roomy) sb.append("&8&m                                    &r\n");
        for (int r = 1; r <= RankManager.MAX; r++) {
            RankManager.Entry e = rm.entry(r);
            String c = hex(RANK_HEX[r - 1]);
            String sym = r <= 3 ? "\u2605" : "\u2726";
            if (e == null) {
                sb.append("&8").append(sym).append(" #").append(r).append("  - empty -\n");
                continue;
            }
            sb.append(c).append("&l").append(sym).append(" #").append(r).append("  ")
                    .append(e.name().replace("&", ""))
                    .append(e.bot() ? " &b&l[BOT]" : "")
                    .append('\n');
        }
        if (roomy) {
            sb.append("&8&m                                    &r\n");
            sb.append(plugin.getConfig().getString("footer", "&7Kill a ranked player to steal their rank!"));
        }
        return sb.toString().stripTrailing();
    }

    // ------------------------------------------------------------------ sparkle

    /** Little end-rod sparks floating up from the top of both pillars. */
    void effects() {
        if (!plugin.getConfig().getBoolean("effects", true)) return;
        for (Board b : boards.values()) {
            World w = Bukkit.getWorld(b.world);
            if (w == null) continue;
            int half = b.width / 2;
            for (int side = -1; side <= 1; side += 2) {
                int[] c = coords(b, side * half, b.height, 0);
                if (!w.isChunkLoaded(c[0] >> 4, c[2] >> 4)) continue;
                w.spawnParticle(Particle.END_ROD, c[0] + 0.5, c[1] + 0.2, c[2] + 0.5, 2, 0.15, 0.3, 0.15, 0.02);
            }
        }
    }
}
