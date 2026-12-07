package flint.mod.learning;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Persistent data model only. This class cannot move a companion, modify a world,
 * evaluate permissions, or turn a client/user assertion into trusted evidence.
 * An adapter must call it on the host simulation thread after validating the owner,
 * mode/permissions and actual vanilla progression or committed action.
 */
public final class FlintSkillTree {
    public static final int SCHEMA = 1;
    public static final int MAX_XP = 12;
    public static final int MAX_CLAIMS = 3 * MAX_XP;
    private static final int WORLD_LIMIT = 30_000_000;
    private static final int HEIGHT_LIMIT = 2_048;
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public enum Track {
        NONE("none"), FARMER("farmer"), MINER("miner"), BUILDER("builder");

        private final String key;
        Track(String key) { this.key = key; }
        public String key() { return key; }

        static Track fromKey(String key) {
            for (Track track : values()) if (track.key.equals(key)) return track;
            return NONE;
        }
    }

    public enum Rank {
        UNTRAINED(0), APPRENTICE(3), PRACTICED(7), SPECIALIST(12);
        private final int threshold;
        Rank(int threshold) { this.threshold = threshold; }
        public int threshold() { return threshold; }
        static Rank forXp(int xp) {
            if (xp >= SPECIALIST.threshold) return SPECIALIST;
            if (xp >= PRACTICED.threshold) return PRACTICED;
            return xp >= APPRENTICE.threshold ? APPRENTICE : UNTRAINED;
        }
    }

    /** Future adapter inputs; being declared here does not implement or enable the named skill. */
    public enum Fact {
        MATURE_CROP("mature_crop", Track.FARMER, 2),
        HARVEST_AND_REPLANT("harvest_and_replant", Track.FARMER, 3),
        ORE_STUDY("ore_study", Track.MINER, 2),
        ORE_HARVEST("ore_harvest", Track.MINER, 3),
        SMALL_BUILD("small_build", Track.BUILDER, 3),
        TEMPLATE_COMPLETE("template_complete", Track.BUILDER, 4);

        private final String key;
        private final Track track;
        private final int xp;

        Fact(String key, Track track, int xp) {
            this.key = key;
            this.track = track;
            this.xp = xp;
        }
        public String key() { return key; }
        public Track track() { return track; }
        public int xp() { return xp; }

        static Fact fromKey(String key) {
            for (Fact fact : values()) if (fact.key.equals(key)) return fact;
            return null;
        }
    }

    public enum Outcome { INVALID, WRONG_TRACK, DUPLICATE, AT_CAP, ADVANCED }
    public record Anchor(String dimension, int x, int y, int z) {}
    public record Evidence(Fact fact, Anchor anchor, boolean verifiedOwnerOrder,
                           boolean verifiedVanillaCompletion) {}
    public record Progress(Track track, int xp, Rank rank) {}
    public record Result(Outcome outcome, Progress progress, int gained) {}

    /** Only primitive strings/integers in each row, ready for a versioned NBT adapter. */
    public record Claim(String fact, String dimension, int x, int y, int z) {}
    public record Snapshot(int version, String selection, List<Claim> claims) {}

    private final EnumMap<Track, Integer> xp = new EnumMap<>(Track.class);
    private final EnumMap<Track, Set<Anchor>> seen = new EnumMap<>(Track.class);
    private final ArrayList<Claim> claims = new ArrayList<>();
    private Track selected = Track.NONE;

    public FlintSkillTree() {
        for (Track track : Track.values()) {
            xp.put(track, 0);
            seen.put(track, new HashSet<>());
        }
    }

    public Track selected() {
        return selected;
    }

    /** A changed role never starts a job. NONE pauses credit without resetting training. */
    public boolean select(Track track, boolean verifiedOwnerExplicitlySelected) {
        if (track == null || !verifiedOwnerExplicitlySelected) return false;
        selected = track;
        return true;
    }

    public Progress progress(Track track) {
        Track actual = track == null ? Track.NONE : track;
        int points = xp.get(actual);
        return new Progress(actual, points, Rank.forXp(points));
    }

    public Result credit(Evidence evidence) {
        Fact fact = evidence == null ? null : evidence.fact();
        Track track = fact == null ? Track.NONE : fact.track;
        if (fact == null || !valid(evidence.anchor()) || !evidence.verifiedOwnerOrder()
                || !evidence.verifiedVanillaCompletion()) return result(Outcome.INVALID, track, 0);
        if (selected != track) return result(Outcome.WRONG_TRACK, track, 0);
        return accept(fact, evidence.anchor());
    }

    private Result accept(Fact fact, Anchor anchor) {
        Track track = fact.track;
        if (seen.get(track).contains(anchor)) return result(Outcome.DUPLICATE, track, 0);
        int before = xp.get(track);
        if (before >= MAX_XP) return result(Outcome.AT_CAP, track, 0);

        int earned = Math.min(MAX_XP - before, fact.xp);
        seen.get(track).add(anchor);
        xp.put(track, before + earned);
        claims.add(new Claim(fact.key, anchor.dimension(), anchor.x(), anchor.y(), anchor.z()));
        return result(Outcome.ADVANCED, track, earned);
    }

    private Result result(Outcome outcome, Track track, int earned) {
        return new Result(outcome, progress(track), earned);
    }

    private static boolean valid(Anchor anchor) {
        return anchor != null && anchor.dimension() != null && anchor.dimension().length() <= 160
                && DIMENSION.matcher(anchor.dimension()).matches()
                && Math.abs((long) anchor.x()) <= WORLD_LIMIT && Math.abs((long) anchor.z()) <= WORLD_LIMIT
                && Math.abs((long) anchor.y()) <= HEIGHT_LIMIT;
    }

    public Snapshot snapshot() {
        return new Snapshot(SCHEMA, selected.key, List.copyOf(claims));
    }

    /**
     * Reload validated evidence in its original order. Stored counters aren't trusted.
     * Unknown schemas or grossly oversized lists reset to a blank, unselected model.
     */
    public static FlintSkillTree fromSnapshot(Snapshot snapshot) {
        FlintSkillTree tree = new FlintSkillTree();
        if (snapshot == null || snapshot.version() != SCHEMA || snapshot.claims() == null
                || snapshot.claims().size() > MAX_CLAIMS) return tree;

        tree.selected = Track.fromKey(snapshot.selection());
        for (Claim claim : snapshot.claims()) {
            if (claim == null) continue;
            Fact fact = Fact.fromKey(claim.fact());
            Anchor anchor = new Anchor(claim.dimension(), claim.x(), claim.y(), claim.z());
            if (fact != null && valid(anchor)) tree.accept(fact, anchor);
        }
        return tree;
    }
}
