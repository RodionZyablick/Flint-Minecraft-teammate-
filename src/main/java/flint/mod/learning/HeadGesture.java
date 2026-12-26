package flint.mod.learning;

/** Reads a nod or a head shake from the view angles the game already sends every tick. */
public final class HeadGesture {
    public enum Answer { NONE, YES, NO }
    private static final int WINDOW=30, SWINGS=3;
    private static final float SWING=6f;
    private final float[] yaw=new float[WINDOW], pitch=new float[WINDOW];
    private int size;

    public void reset(){size=0;}

    public Answer observe(float currentYaw,float currentPitch){
        if(size==WINDOW){
            System.arraycopy(yaw,1,yaw,0,WINDOW-1);
            System.arraycopy(pitch,1,pitch,0,WINDOW-1);
            size--;
        }
        // Unwrapped, so that turning through 180 degrees is not a jump.
        yaw[size]=size==0?currentYaw:yaw[size-1]+wrap(currentYaw-yaw[size-1]);
        pitch[size++]=currentPitch;
        float sideways=range(yaw),vertical=range(pitch);
        if(swings(pitch)>=SWINGS&&sideways<vertical*.5f){reset();return Answer.YES;}
        if(swings(yaw)>=SWINGS&&vertical<sideways*.5f){reset();return Answer.NO;}
        return Answer.NONE;
    }
    private static float wrap(float degrees){
        float a=degrees%360;
        return a>=180?a-360:a<-180?a+360:a;
    }
    private float range(float[] angles){
        float low=angles[0],high=low;
        for(int i=1;i<size;i++){low=Math.min(low,angles[i]);high=Math.max(high,angles[i]);}
        return high-low;
    }
    /** Alternating movements of at least SWING degrees; looking up or down once is a single one. */
    private int swings(float[] angles){
        int count=0,direction=0;
        float low=angles[0],high=low;
        for(int i=1;i<size;i++){
            float a=angles[i];
            low=Math.min(low,a);high=Math.max(high,a);
            if(direction<=0&&a-low>=SWING){count++;direction=1;high=a;low=a;}
            else if(direction>=0&&high-a>=SWING){count++;direction=-1;high=a;low=a;}
            else if(direction>0)low=high;
            else if(direction<0)high=low;
        }
        return count;
    }
}
