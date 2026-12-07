package flint.mod.build;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Static, loader-neutral designs. Coordinates are relative to the front-left floor origin. */
public final class PrefabPlans {
    private PrefabPlans() {}

    /** A null facing means leave the vanilla state at its default. */
    public record Cell(int x, int y, int z, String block, String facing) {}

    public record Plan(String id, int width, int depth, int height, List<Cell> cells) {
        public Plan {
            cells = List.copyOf(cells);
        }
    }

    private record Pos(int x, int y, int z) {}

    private static final Comparator<Cell> BUILD_ORDER = Comparator.comparingInt(Cell::y)
            .thenComparingInt(Cell::z).thenComparingInt(Cell::x);

    private static final List<Plan> ALL = List.of(forester(), tower(), porch(), trailShelter());

    public static List<Plan> all() {
        return ALL;
    }

    private static Plan forester() {
        var p = new Builder("forester", 9, 10, 10);
        // Walk-in porch over a raised foundation edge. No door blocks.
        for (int z = 0; z <= 2; z++) {
            for (int x = 2; x <= 6; x++) p.put(x, 0, z, "spruce_planks");
        }
        for (int z = 3; z <= 8; z++) {
            for (int x = 1; x <= 7; x++) {
                boolean rim = x == 1 || x == 7 || z == 3 || z == 8;
                p.put(x, 0, z, rim && x != 4 ? "cobblestone" : "spruce_planks");
            }
        }
        for (int x : new int[] {2, 6}) {
            p.put(x, 1, 0, "dark_oak_fence");
            p.put(x, 1, 1, "dark_oak_fence");
            for (int y = 1; y <= 3; y++) p.put(x, y, 2, "stripped_spruce_log");
        }
        for (int x = 2; x <= 6; x++) p.put(x, 4, 2, "stripped_spruce_log");
        // Log posts and inset oak infill/windows.
        for (int y = 1; y <= 4; y++) {
            for (int z = 3; z <= 8; z++) {
                for (int x = 1; x <= 7; x++) {
                    boolean edgeX = x == 1 || x == 7;
                    boolean edgeZ = z == 3 || z == 8;
                    if (!edgeX && !edgeZ || z == 3 && x == 4 && y <= 2) continue;
                    boolean post = edgeX && (edgeZ || z == 6)
                            || edgeZ && x == 4 && (z == 8 || y >= 3);
                    boolean window = y == 2 && (edgeX && (z == 5 || z == 7)
                            || edgeZ && (x == 2 || x == 6));
                    p.put(x, y, z, post ? "stripped_spruce_log"
                            : window ? "glass_pane" : "spruce_planks");
                }
            }
        }
        // Black pitched roof running along Z; dark oak ridge, a stone chimney, and a warm front gable.
        for (int z = 2; z <= 9; z++) {
            for (int x = 0; x <= 8; x++) {
                int r = Math.min(x, 8 - x);
                int y = 5 + r;
                if (x == 7 && z == 7) continue; // Chimney occupies these cells.
                if (x == 4) p.put(x, y, z, "dark_oak_planks");
                else p.stair(x, y, z, "blackstone_stairs", x < 4 ? "east" : "west");
            }
        }
        for (int z : new int[] {3, 8}) {
            for (int x = 1; x <= 7; x++) {
                for (int y = 5; y < 5 + Math.min(x, 8 - x); y++) {
                    boolean smallWindow = x == 4 && y == 6;
                    p.put(x, y, z, smallWindow ? "glass_pane"
                            : x == 4 ? "stripped_spruce_log" : "oak_planks");
                }
            }
        }
        for (int y = 4; y <= 8; y++) {
            if (y == 4) p.replace(7, y, 7, "bricks"); else p.put(7, y, 7, "bricks");
        }
        p.put(7, 9, 7, "polished_andesite");
        return p.freeze();
    }

    private static Plan tower() {
        var p = new Builder("tower", 9, 10, 10);
        // A short path leads through the only open doorway at (4, z=2).
        for (int z = 0; z < 2; z++) p.put(4, 0, z, "cobblestone");
        for (int z = 2; z <= 8; z++) {
            for (int x = 1; x <= 7; x++) {
                p.put(x, 0, z, x == 1 || x == 7 || z == 8
                        ? "cobbled_deepslate" : "stone_bricks");
            }
        }
        for (int y = 1; y <= 6; y++) {
            for (int z = 2; z <= 8; z++) {
                for (int x = 1; x <= 7; x++) {
                    boolean edgeX = x == 1 || x == 7;
                    boolean edgeZ = z == 2 || z == 8;
                    if (!edgeX && !edgeZ || z == 2 && x == 4 && y <= 2) continue;
                    boolean slit = (y == 3 || y == 5) && (edgeX && z == 5 || edgeZ && x == 4);
                    boolean corner = edgeX && edgeZ;
                    p.put(x, y, z, slit ? "glass_pane" : corner ? "cobbled_deepslate"
                            : y == 4 && (edgeX && z == 5 || edgeZ && x == 4)
                                    ? "chiseled_stone_bricks" : "stone_bricks");
                }
            }
        }
        // An interior stair run along the west wall; roof hatch is deliberately open.
        p.stair(2, 1, 3, "stone_brick_stairs", "south");
        p.stair(2, 2, 4, "stone_brick_stairs", "south");
        p.stair(2, 3, 5, "stone_brick_stairs", "south");
        p.stair(2, 4, 6, "stone_brick_stairs", "south");
        p.stair(3, 5, 6, "stone_brick_stairs", "east");
        p.stair(4, 6, 6, "stone_brick_stairs", "east");
        p.stair(5, 7, 6, "stone_brick_stairs", "east");
        for (int z = 1; z <= 9; z++) {
            for (int x = 0; x <= 8; x++) {
                if (z == 6 && x >= 3 && x <= 5) continue;
                boolean rim = x == 0 || x == 8 || z == 1 || z == 9;
                p.put(x, 7, z, rim ? "chiseled_stone_bricks" : "stone_bricks");
                if (rim) {
                    p.put(x, 8, z, "stone_bricks");
                    if (((x + z) & 1) == 1) p.put(x, 9, z, "cobbled_deepslate");
                }
            }
        }
        return p.freeze();
    }

    private static Plan porch() {
        var p = new Builder("porch", 11, 9, 9);
        // Wide pale deck with a recessed entry and an open sitting area.
        for (int z = 0; z <= 7; z++) {
            for (int x = 1; x <= 9; x++) {
                p.put(x, 0, z, (x == 1 || x == 9 || z == 0) && x != 5
                        ? "oak_planks" : "birch_planks");
            }
        }
        for (int x : new int[] {1, 2, 3, 7, 8, 9}) p.put(x, 1, 0, "oak_fence");
        for (int x : new int[] {2, 8}) {
            for (int y = 1; y <= 3; y++) p.put(x, y, 1, "stripped_oak_log");
        }
        for (int y = 1; y <= 3; y++) {
            for (int z = 3; z <= 7; z++) {
                for (int x = 1; x <= 9; x++) {
                    boolean edgeX = x == 1 || x == 9;
                    boolean edgeZ = z == 3 || z == 7;
                    if (!edgeX && !edgeZ || z == 3 && x == 5 && y <= 2) continue;
                    boolean post = edgeX && edgeZ || edgeZ && (x == 3 || x == 7);
                    boolean window = y == 2 && (edgeX && (z == 4 || z == 6)
                            || edgeZ && (x == 2 || x == 8 || (z == 7 && x == 5)));
                    p.put(x, y, z, post ? "stripped_oak_log" : window ? "glass_pane" : "white_terracotta");
                }
            }
        }
        for (int x = 1; x <= 9; x++) {
            p.put(x, 4, 1, "oak_planks");
            p.stair(x, 4, 2, "spruce_stairs", "south");
        }
        for (int z = 3; z <= 8; z++) {
            for (int x = 0; x <= 10; x++) {
                int y = 5 + Math.min(3, Math.min(x, 10 - x));
                if (x >= 3 && x <= 7) p.put(x, y, z, "birch_planks");
                else p.stair(x, y, z, "birch_stairs", x < 5 ? "east" : "west");
            }
        }
        for (int z : new int[] {3, 7}) {
            for (int x = 1; x <= 9; x++) {
                for (int y = 4; y < 5 + Math.min(3, Math.min(x, 10 - x)); y++) {
                    p.put(x, y, z, y == 6 && (x == 4 || x == 6) ? "glass_pane"
                            : x == 3 || x == 7 ? "stripped_oak_log" : "birch_planks");
                }
            }
        }
        return p.freeze();
    }

    private static Plan trailShelter() {
        var p = new Builder("trail_shelter", 5, 5, 6);
        // Cobble footings and a compact wood deck warmed by an open front.
        for (int z = 1; z <= 3; z++) {
            for (int x = 1; x <= 3; x++) {
                p.put(x, 0, z, (x != 2 && z != 2) ? "cobblestone" : "oak_planks");
            }
        }
        p.stair(2, 0, 0, "oak_stairs", "south");
        for (int x : new int[] {1, 3}) {
            for (int z : new int[] {1, 3}) {
                for (int y = 1; y <= 3; y++) p.put(x, y, z, "oak_log");
            }
            p.put(x, 1, 2, "oak_planks");
            p.put(x, 3, 2, "oak_planks");
        }
        // Back windbreak, open side windows and enough headroom to walk in.
        for (int y = 1; y <= 4; y++) p.put(2, y, 3, "oak_planks");
        p.put(2, 3, 1, "oak_planks");
        p.put(2, 4, 1, "oak_planks");
        for (int z = 0; z <= 4; z++) {
            for (int x = 0; x < 5; x++) {
                int y = 3 + Math.min(x, 4 - x);
                if (x == 2) p.put(x, y, z, "oak_planks");
                else p.stair(x, y, z, "oak_stairs", x < 2 ? "east" : "west");
            }
        }
        return p.freeze();
    }

    private static final class Builder {
        private final String id;
        private final int w, d, h;
        private final Map<Pos, Cell> cells = new LinkedHashMap<>();

        Builder(String id, int w, int d, int h) {
            this.id = id;
            this.w = w;
            this.d = d;
            this.h = h;
        }

        void put(int x, int y, int z, String block) { add(x, y, z, block, null, false); }
        void stair(int x, int y, int z, String block, String facing) {
            add(x, y, z, block, facing, false);
        }
        void replace(int x, int y, int z, String block) { add(x, y, z, block, null, true); }

        private void add(int x, int y, int z, String block, String facing, boolean replace) {
            if (x < 0 || x >= w || y < 0 || y >= h || z < 0 || z >= d) {
                throw new IllegalArgumentException("Out of bounds: " + id + " (" + x + "," + y + "," + z + ")");
            }
            var pos = new Pos(x, y, z);
            if (cells.containsKey(pos) != replace) {
                throw new IllegalArgumentException("Unexpected overlap in " + id + " at " + pos);
            }
            cells.put(pos, new Cell(x, y, z, block, facing));
        }

        Plan freeze() {
            List<Cell> sorted = new ArrayList<>(cells.values());
            sorted.sort(BUILD_ORDER);
            if (sorted.size() > 375) throw new IllegalStateException("Too many cells: " + id);
            return new Plan(id, w, d, h, sorted);
        }
    }
}
