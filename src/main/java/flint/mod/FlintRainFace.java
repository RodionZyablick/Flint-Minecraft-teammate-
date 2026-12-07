package flint.mod;

/** Server exposure hysteresis and reusable timing for the approved eye frames. */
final class FlintRainFace {
    enum Beat { DRY, FIRST, WET, RELIEF;
        private static final Beat[] ALL=values();
        static Beat fromByte(int b){return b<0||b>=ALL.length?DRY:ALL[b];}
    }
    enum Paint { OPEN, HALF, SHUT, SQUINT, UNEASY, TENDER }
    private Beat state=Beat.DRY;
    private int age, wet, dry;

    Beat tick(boolean exposed){
        age++;
        if(exposed){wet=Math.min(32,wet+1);dry=0;}
        else {dry=Math.min(32,dry+1);wet=0;}
        if(state==Beat.DRY||state==Beat.RELIEF){
            if(wet>=3)enter(Beat.FIRST);
            else if(state==Beat.RELIEF&&age>=31)enter(Beat.DRY);
        }else if(dry>=5)enter(Beat.RELIEF);
        else if(state==Beat.FIRST&&age>=25)enter(Beat.WET);
        return state;
    }
    private void enter(Beat now){state=now;age=0;}

    static Paint paint(Beat beat,int t,int id){
        t=Math.max(0,t);
        return switch(beat){
            case DRY -> Paint.OPEN;
            case FIRST -> {
                if(t<3)yield Paint.OPEN;
                if(t<5)yield Paint.HALF;
                if(t<8)yield Paint.SHUT;
                if(t<11)yield Paint.HALF;
                if(t<17)yield Paint.SQUINT;
                if(t<19)yield Paint.HALF;
                if(t<21)yield Paint.SHUT;
                if(t<23)yield Paint.HALF;
                yield Paint.SQUINT;
            }
            case WET -> {
                int local=Math.floorMod(t,49+Math.floorMod(id,17));
                if(local==0||local==3||local==4)yield Paint.HALF;
                if(local==1||local==2)yield Paint.SHUT;
                yield local<31?Paint.SQUINT:Paint.UNEASY;
            }
            case RELIEF -> {
                if(t<3)yield Paint.SQUINT;
                if(t<5)yield Paint.HALF;
                if(t<7)yield Paint.SHUT;
                if(t<9)yield Paint.HALF;
                if(t<24)yield Paint.TENDER;
                yield Paint.OPEN;
            }
        };
    }
}
