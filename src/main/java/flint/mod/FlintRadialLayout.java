package flint.mod;

/** A single logical-pixel geometry for artwork, input and keyboard/icon navigation. */
record FlintRadialLayout(int cx,int cy,int radius) {
    static FlintRadialLayout in(int width,int height){
        int radius=Math.min(104,Math.min(height/2-28,width/2-20));
        return new FlintRadialLayout(width/2,height/2,Math.max(0,radius));
    }
    double angle(int index,int count){return -Math.PI/2+2*Math.PI*index/count;}
    double distance(double x,double y){return Math.hypot(x-cx,y-cy);}
    int hit(double x,double y,int count){
        double length=distance(x,y);
        if(radius<38||length<radius*.30||length>=radius)return -1;
        double half=Math.PI/count, a=Math.atan2(y-cy,x-cx)+Math.PI/2;
        int index=Math.floorMod((int)Math.floor((a+half)/(2*half)),count);
        double delta=a-index*2*half;
        return Math.abs(Math.atan2(Math.sin(delta),Math.cos(delta)))<half*.91?index:-1;
    }
}
