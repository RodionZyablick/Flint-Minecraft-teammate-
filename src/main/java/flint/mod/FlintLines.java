package flint.mod;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.random.Random;

/** The spoken lines, and which of them have already been heard: nothing repeats until its topic runs out. */
final class FlintLines {
    private static final Map<String,List<String>> TOPICS=load();
    private final Map<String,BitSet> heard=new HashMap<>();
    private final Map<String,Integer> last=new HashMap<>();

    /** Set by the client: Flint only lives in single-player worlds, so the owner's language is this game's language. */
    static java.util.function.Supplier<String> language=()->"en_us";
    static boolean russian(){return String.valueOf(language.get()).startsWith("ru");}

    private static Map<String,List<String>> load(){
        var topics=new HashMap<String,List<String>>();
        try(var in=FlintLines.class.getResourceAsStream("/flint/lines_ru.txt");
            var reader=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
            List<String> topic=null;
            for(String line;(line=reader.readLine())!=null;){
                line=line.strip();
                if(line.isEmpty()||line.startsWith("#"))continue;
                if(line.startsWith("[")&&line.endsWith("]")){
                    topic=topics.computeIfAbsent(line.substring(1,line.length()-1),k->new ArrayList<>());
                }else if(topic!=null)topic.add(line);
            }
        }catch(java.io.IOException|RuntimeException e){
            // Silence is better than a crash in somebody's world.
            System.err.println("[flint] lines are unavailable: "+e);
        }
        return topics;
    }
    static boolean has(String topic){return TOPICS.containsKey(topic);}
    static java.util.Set<String> topics(){return TOPICS.keySet();}
    static int total(){
        int n=0;
        for(var e:TOPICS.entrySet())for(String line:e.getValue())n+=e.getKey().equals("ask")?line.split("\\|").length:1;
        return n;
    }

    String pick(String topic,Random random){
        var lines=TOPICS.get(topic);
        if(lines==null||lines.isEmpty())return null;
        var used=heard.computeIfAbsent(topic,k->new BitSet());
        if(used.cardinality()>=lines.size()){
            used.clear();
            // Do not open the new round with the line that closed the previous one.
            if(lines.size()>1&&last.containsKey(topic))used.set(last.get(topic));
        }
        int skip=random.nextInt(lines.size()-used.cardinality()),i=used.nextClearBit(0);
        while(skip-->0)i=used.nextClearBit(i+1);
        used.set(i);last.put(topic,i);
        return lines.get(i);
    }

    NbtCompound write(){
        var nbt=new NbtCompound();
        heard.forEach((topic,used)->nbt.putLongArray(topic,used.toLongArray()));
        return nbt;
    }
    void read(NbtCompound nbt){
        heard.clear();last.clear();
        for(String topic:nbt.getKeys())if(has(topic)){
            var used=BitSet.valueOf(nbt.getLongArray(topic));
            if(used.length()<=TOPICS.get(topic).size())heard.put(topic,used);
        }
    }
}
