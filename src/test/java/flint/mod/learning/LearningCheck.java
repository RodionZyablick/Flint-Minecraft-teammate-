package flint.mod.learning;

import flint.mod.learning.HeadGesture.Answer;
import flint.mod.learning.PlacementRhythm.Step;

/** Plain-Java checks without Minecraft. See README for the command. */
public final class LearningCheck {
    private static void check(String what,boolean ok){
        if(!ok)throw new AssertionError(what);
        System.out.println("ok "+what);
    }
    private static PlacementRhythm.Found<String> feed(Object[]... steps){
        var r=new PlacementRhythm<String>();
        PlacementRhythm.Found<String> f=null;
        for(var s:steps)f=r.add(new Step<>((int)s[0],(int)s[1],(int)s[2],(String)s[3]));
        return f;
    }
    private static Object[] s(int x,int y,int z,String k){return new Object[]{x,y,z,k};}
    private static Answer head(float[] yaw,float[] pitch){
        var g=new HeadGesture();
        for(int i=0;i<yaw.length;i++){var a=g.observe(yaw[i],pitch[i]);if(a!=Answer.NONE)return a;}
        return Answer.NONE;
    }
    public static void main(String[] args){
        var row=feed(s(0,0,0,"a"),s(1,0,0,"a"),s(2,0,0,"a"),s(3,0,0,"a"));
        check("a row continues",row!=null&&row.next(0).equals(new Step<>(4,0,0,"a"))&&row.next(5).equals(new Step<>(9,0,0,"a")));
        check("three blocks are not enough",feed(s(0,0,0,"a"),s(1,0,0,"a"),s(2,0,0,"a"))==null);
        check("a gap breaks the rhythm",feed(s(0,0,0,"a"),s(1,0,0,"a"),s(3,0,0,"a"),s(4,0,0,"a"))==null);
        check("a pillar is not continued",feed(s(0,0,0,"a"),s(0,1,0,"a"),s(0,2,0,"a"),s(0,3,0,"a"),s(0,4,0,"a"),s(0,5,0,"a"),s(0,6,0,"a"),s(0,7,0,"a"))==null);
        check("torches every five blocks",feed(s(0,0,0,"t"),s(0,0,5,"t"),s(0,0,10,"t"),s(0,0,15,"t")).next(1).equals(new Step<>(0,0,25,"t")));
        check("stairs go up",feed(s(0,0,0,"a"),s(1,1,0,"a"),s(2,2,0,"a"),s(3,3,0,"a")).next(0).equals(new Step<>(4,4,0,"a")));
        var two=feed(s(0,0,0,"a"),s(1,0,0,"b"),s(2,0,0,"a"),s(3,0,0,"b"),s(4,0,0,"a"),s(5,0,0,"b"));
        check("alternating blocks",two!=null&&two.next(0).equals(new Step<>(6,0,0,"a"))&&two.next(1).equals(new Step<>(7,0,0,"b")));
        var wall=feed(s(0,0,0,"a"),s(0,1,0,"a"),s(0,2,0,"b"),s(1,0,0,"a"),s(1,1,0,"a"),s(1,2,0,"b"),s(2,0,0,"a"),s(2,1,0,"a"));
        check("a wall in columns",wall!=null&&wall.next(0).equals(new Step<>(2,2,0,"b"))&&wall.next(1).equals(new Step<>(3,0,0,"a")));
        check("far jumps are ignored",feed(s(0,0,0,"a"),s(9,0,0,"a"),s(18,0,0,"a"),s(27,0,0,"a"))==null);
        float[] still=new float[12],wave={0,8,16,8,0,8,16,8,0,8,16,8};
        check("a nod is yes",head(still,wave)==Answer.YES);
        check("a shake is no",head(wave,still)==Answer.NO);
        check("a shake across 180 degrees",head(new float[]{170,178,-174,178,170,178,-174,178,170},new float[9])==Answer.NO);
        check("one look down is nothing",head(still,new float[]{0,10,20,30,40,40,40,30,20,10,0,0})==Answer.NONE);
        check("looking around is nothing",head(wave,wave)==Answer.NONE);
        check("small trembling is nothing",head(still,new float[]{0,3,0,3,0,3,0,3,0,3,0,3})==Answer.NONE);
    }
}
