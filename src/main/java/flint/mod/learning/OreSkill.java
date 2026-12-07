package flint.mod.learning;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Loosely models familiarity with an ore family. A companion earns training only
 * from a validated demonstration by its owner, once per physical block.
 * All state here must be used on the host game's simulation thread.
 */
public final class OreSkill {
    public static final int REQUIRED_DEPOSITS = 3;
    public static final int SNAPSHOT_VERSION = 1;
    public static final double MAX_SQUARED_DISTANCE = 64.0;
    public static final int MAX_STUDIES = 6;
    private static final int WORLD_LIMIT = 30_000_000;
    private static final int HEIGHT_LIMIT = 2_048;
    private static final Pattern DIMENSION_KEY = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private static final Comparator<Deposit> ORDER = Comparator.comparing(Deposit::dimension)
            .thenComparingInt(Deposit::x).thenComparingInt(Deposit::y).thenComparingInt(Deposit::z);

    public enum Ore {
        IRON("iron"),
        DIAMOND("diamond");

        private final String token;

        Ore(String token) {
            this.token = token;
        }

        public String token() {
            return token;
        }

        private static Ore fromToken(String token) {
            for (Ore ore : values()) {
                if (ore.token.equals(token)) return ore;
            }
            return null;
        }
    }

    public enum Outcome {
        INVALID,
        DUPLICATE,
        ALREADY_LEARNED,
        ADVANCED,
        LEARNED
    }

    public record Deposit(String dimension, int x, int y, int z) {}

    /**
     * The adapter must derive ore type, distance and lineOfSight from the
     * current server world; ownerDemonstrated is not a client-trusted flag.
     */
    public record Observation(Ore ore, Deposit deposit, double squaredDistance,
                              boolean lineOfSight, boolean ownerDemonstrated) {}

    public record Progress(Outcome outcome, int samples, boolean learned) {}

    /** Can map to one NBT compound with a version int and a list of compounds. */
    public record Snapshot(int version, List<Study> studies) {}

    /** Fields are deliberately only NBT-friendly primitive values. */
    public record Study(String ore, String dimension, int x, int y, int z) {}

    private final EnumMap<Ore, Set<Deposit>> deposits = new EnumMap<>(Ore.class);
    private final Set<Deposit> used = new HashSet<>();

    public OreSkill() {
        for (Ore ore : Ore.values()) deposits.put(ore, new HashSet<>());
    }

    public int samples(Ore ore) {
        return ore == null ? 0 : deposits.get(ore).size();
    }

    public boolean learned(Ore ore) {
        return samples(ore) == REQUIRED_DEPOSITS;
    }

    public Progress observe(Observation observation) {
        Ore ore = observation == null ? null : observation.ore();
        if (!eligible(observation) || !observation.ownerDemonstrated()) {
            return progress(Outcome.INVALID, ore);
        }

        Deposit deposit = observation.deposit();
        if (used.contains(deposit)) return progress(Outcome.DUPLICATE, ore);
        if (learned(ore)) return progress(Outcome.ALREADY_LEARNED, ore);

        remember(ore, deposit);
        return progress(learned(ore) ? Outcome.LEARNED : Outcome.ADVANCED, ore);
    }

    /**
     * A familiar block can be recognized without the owner's prompt, but never
     * when occluded/out of range. Explicit pointing is the teaching path, not
     * an autonomous recognition result.
     */
    public boolean mayRecognizeOnOwn(Observation observation) {
        return eligible(observation) && learned(observation.ore()) && !observation.ownerDemonstrated();
    }

    private static boolean eligible(Observation observation) {
        return observation != null && observation.ore() != null && valid(observation.deposit())
                && observation.lineOfSight() && Double.isFinite(observation.squaredDistance())
                && observation.squaredDistance() >= 0.0
                && observation.squaredDistance() <= MAX_SQUARED_DISTANCE;
    }

    private static boolean valid(Deposit deposit) {
        return deposit != null && deposit.dimension() != null && deposit.dimension().length() <= 160
                && DIMENSION_KEY.matcher(deposit.dimension()).matches()
                && Math.abs((long) deposit.x()) <= WORLD_LIMIT
                && Math.abs((long) deposit.z()) <= WORLD_LIMIT
                && Math.abs((long) deposit.y()) <= HEIGHT_LIMIT;
    }

    private Progress progress(Outcome outcome, Ore ore) {
        return new Progress(outcome, samples(ore), learned(ore));
    }

    private void remember(Ore ore, Deposit deposit) {
        deposits.get(ore).add(deposit);
        used.add(deposit);
    }

    public Snapshot snapshot() {
        List<Study> studies = new ArrayList<>(MAX_STUDIES);
        for (Ore ore : Ore.values()) {
            deposits.get(ore).stream().sorted(ORDER)
                    .map(p -> new Study(ore.token(), p.dimension(), p.x(), p.y(), p.z()))
                    .forEach(studies::add);
        }
        return new Snapshot(SNAPSHOT_VERSION, List.copyOf(studies));
    }

    /**
     * Unknown versions and grossly oversized snapshots reset to empty.
     * Malformed, duplicated, or excess rows in a recognized snapshot grant no credit.
     */
    public static OreSkill fromSnapshot(Snapshot snapshot) {
        OreSkill skill = new OreSkill();
        if (snapshot == null || snapshot.version() != SNAPSHOT_VERSION
                || snapshot.studies() == null || snapshot.studies().size() > MAX_STUDIES) return skill;
        for (Study study : snapshot.studies()) {
            if (study == null) continue;
            Ore ore = Ore.fromToken(study.ore());
            Deposit deposit = new Deposit(study.dimension(), study.x(), study.y(), study.z());
            if (ore == null || skill.learned(ore) || !valid(deposit) || skill.used.contains(deposit)) continue;
            skill.remember(ore, deposit);
        }
        return skill;
    }
}
