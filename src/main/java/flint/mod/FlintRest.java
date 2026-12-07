package flint.mod;

/** Notices a nearby night's rest; never changes the world's clock or the player's sleep. */
final class FlintRest {
    enum Cue { NONE, GOOD_NIGHT, MORNING }
    private static final long DAY=24000;
    private long observed=-1, nightStarted=-1, nightDay, nextNight, sinceSleep;
    private boolean settled;
    private void reset(){nightStarted=-1;settled=false;}
    boolean settling(){return nightStarted>=0&&settled;}
    Cue tick(long now,long worldClock,boolean free,boolean sleeping){
        long daytime=Math.floorMod(worldClock,DAY), day=Math.floorDiv(worldClock,DAY);
        if(!free||(observed>=0&&now-observed>4))reset();
        observed=now;
        if(!free)return Cue.NONE;
        if(nightStarted>=0&&settled&&day==nightDay+1&&daytime<=1500
            &&sinceSleep-nightStarted>=55&&now-sinceSleep<=6){
            if(sleeping)return Cue.NONE;
            reset();return Cue.MORNING;
        }
        if(!sleeping||daytime<12020||daytime>23770){reset();return Cue.NONE;}
        if(nightStarted<0||nightDay!=day){
            nightStarted=now;nightDay=day;sinceSleep=now;settled=false;
        }else sinceSleep=now;
        if(!settled&&now-nightStarted>=12){
            settled=true;
            if(now>=nextNight){nextNight=now+500;return Cue.GOOD_NIGHT;}
        }
        return Cue.NONE;
    }
}
