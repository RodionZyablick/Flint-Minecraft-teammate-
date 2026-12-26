package flint.mod;

import java.util.Arrays;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;

import static flint.mod.FlintSmoke.*;

/** Measures what Flint's own logic costs the server thread in situations that used to stutter. */
final class FlintStress {
    private static final MinecraftClient MC=MinecraftClient.getInstance();
    private static final long[] SAMPLES=new long[100_000];
    private static int ticks,paths;
    static volatile boolean sabotage;
    private static BlockPos at;
    private FlintStress(){}
    static void tick(long nanos){if(ticks<SAMPLES.length)SAMPLES[ticks++]=nanos;}
    /** CPU time of the calling thread: unlike a wall clock it ignores whatever else the computer is doing. */
    static long now(){return java.lang.management.ManagementFactory.getThreadMXBean().getCurrentThreadCpuTime();}
    static void path(){paths++;}

    private static void measure(String name,int seconds,Runnable each){
        sleep(1500);
        server(()->{ticks=0;paths=0;return null;});
        var sampler=System.getenv("FLINT_PROFILE")==null?null:profile(name);
        long end=System.nanoTime()+seconds*1_000_000_000L;
        while(System.nanoTime()<end){each.run();sleep(100);}
        if(sampler!=null){sampler.interrupt();try{sampler.join();}catch(InterruptedException e){throw new RuntimeException(e);}}
        say("stress "+name+": "+server(()->{
            var s=Arrays.copyOf(SAMPLES,ticks);Arrays.sort(s);
            if(s.length==0)return "Flint did not tick";
            return String.format(java.util.Locale.ROOT,"median %.0f us, mean %.0f us, p99 %.0f us, max %.0f us, %.1f path searches/s over %d ticks",
                s[s.length/2]/1e3,Arrays.stream(s).average().orElse(0)/1e3,s[(int)((s.length-1)*.99)]/1e3,s[s.length-1]/1e3,paths*20.0/s.length,s.length);
        }));
    }
    /** FLINT_PROFILE=1: which lines under Flint's think() the server thread is found in. */
    private static Thread profile(String name){
        var server=MC.getServer().getThread();
        var t=new Thread(()->{
            var seen=new java.util.HashMap<String,Integer>();
            while(!Thread.currentThread().isInterrupted()){
                var trace=server.getStackTrace();
                for(int i=1;i<trace.length;i++)if(trace[i].getMethodName().equals("think")){
                    seen.merge(trace[i].getLineNumber()+" > "+trace[i-1].getClassName().replaceAll(".*\\.","")+":"+trace[i-1].getLineNumber()
                        +(i>1?" > "+trace[i-2].getClassName().replaceAll(".*\\.","")+"."+trace[i-2].getMethodName()+":"+trace[i-2].getLineNumber():""),1,Integer::sum);
                    break;
                }
                java.util.concurrent.locks.LockSupport.parkNanos(200_000);
            }
            seen.entrySet().stream().sorted((a,b)->b.getValue()-a.getValue()).limit(12).forEach(e->say("profile "+name+" "+e.getValue()+" "+e.getKey()));
        });
        t.setDaemon(true);t.start();return t;
    }
    private static void place(double x,double y,double z,float yaw){
        server(()->{
            var p=MC.getServer().getPlayerManager().getPlayerList().get(0);
            p.networkHandler.requestTeleport(at.getX()+x,at.getY()+y,at.getZ()+z,yaw,0);
            return null;
        });
        sleep(500);
    }
    private static void flint(double x,double y,double z){
        server(()->{var f=serverActor();f.getNavigation().stop();f.refreshPositionAndAngles(at.getX()+x,at.getY()+y,at.getZ()+z,0,0);return null;});
    }
    private static void fill(int x1,int y1,int z1,int x2,int y2,int z2,net.minecraft.block.Block block){
        server(()->{for(var p:BlockPos.iterate(at.add(x1,y1,z1),at.add(x2,y2,z2)))world().setBlockState(p,block.getDefaultState());return null;});
    }
    static void run(){
        enter();
        at=client(()->MC.player.getBlockPos());
        measure("warm-up",6,()->{});
        measure("standing together",8,()->{});

        // A dead-end corridor one block wide: Flint cannot step aside for a player who keeps walking at him.
        fill(-1,0,2,1,2,12,Blocks.STONE);fill(0,0,2,0,2,11,Blocks.AIR);
        place(.5,0,3.5,0);flint(.5,0,10.5);
        client(()->{MC.options.forwardKey.setPressed(true);return null;});
        measure("blocked in a corridor",10,()->{
            if(client(()->MC.player.getZ()>at.getZ()+9.2)){place(.5,0,6.5,0);flint(.5,0,10.5);}
        });
        client(()->{MC.options.forwardKey.setPressed(false);return null;});
        fill(-1,0,2,1,2,12,Blocks.AIR);

        // The owner stands on a pillar: every route to them fails.
        fill(4,0,4,4,4,4,Blocks.STONE);
        place(4.5,5,4.5,0);flint(9.5,0,9.5);
        measure("owner out of reach",10,()->{});
        fill(4,0,4,4,4,4,Blocks.AIR);

        // A flock behind a moat, in plain sight but never approachable.
        place(.5,0,.5,0);flint(.5,0,3.5);
        server(()->{
            for(int i=0;i<24;i++){
                var cow=EntityType.COW.create(world());
                cow.refreshPositionAndAngles(at.getX()-3+i%6,at.getY(),at.getZ()+9+i/6*.4,0,0);
                cow.setAiDisabled(true);world().spawnEntity(cow);
            }
            return null;
        });
        fill(-9,-1,5,9,-1,8,Blocks.WATER);
        measure("animals out of reach",12,()->{});
    }
}
