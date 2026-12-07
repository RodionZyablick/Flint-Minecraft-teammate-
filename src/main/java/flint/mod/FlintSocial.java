package flint.mod;

/** Small social cues; no inventory, path, terrain, or save-data side effects. */
final class FlintSocial {
    enum Cue { NONE, HELLO, REUNION }
    static final int GESTURE_TICKS = 26;
    private long firstDip=-1, awaySince=-1, readyAt;
    private boolean wasCrouched, wasAway;

    Cue tick(long now, boolean normal, double distance, boolean seen,
             boolean playerFacing, boolean handsFree, boolean crouched) {
        boolean rising=crouched&&!wasCrouched;
        wasCrouched=crouched;
        if(!normal) {
            firstDip=-1; awaySince=-1; wasAway=false;
            return Cue.NONE;
        }
        if(distance>81 || !seen) {
            firstDip=-1;
            if(awaySince<0) awaySince=now;
            if(now-awaySince>=140) wasAway=true;
            return Cue.NONE;
        }
        if(!wasAway) awaySince=-1;
        if(firstDip>=0 && now-firstDip>28) firstDip=-1;
        if(!handsFree || !playerFacing || distance<2 || distance>25) firstDip=-1;
        else if(rising) {
            long interval=firstDip<0?0:now-firstDip;
            firstDip=now;
            if(interval>=5 && interval<=28 && now>=readyAt) return finish(now,Cue.HELLO);
        }
        if(wasAway && distance<=20.25) {
            awaySince=-1; wasAway=false;
            if(now>=readyAt) return finish(now,Cue.REUNION);
        }
        return Cue.NONE;
    }

    private Cue finish(long now,Cue cue) {
        firstDip=-1;awaySince=-1;wasAway=false;
        readyAt=now+(cue==Cue.REUNION?1200:360);
        return cue;
    }
}
