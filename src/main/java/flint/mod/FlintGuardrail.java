package flint.mod;

import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A mistake in Flint, or a clash with another mod, is written to the log instead of taking the whole game down. */
final class FlintGuardrail {
    private static final Logger LOG=LoggerFactory.getLogger("Flint");
    private static final int MAX_REPORTS=8;
    private static int reports;
    private FlintGuardrail(){}

    static void report(String where,Throwable problem){
        if(reports++<MAX_REPORTS)LOG.error("Flint had a problem in {} and skipped it. Please attach this log to a bug report.",where,problem);
    }
    static void run(String where,Runnable action){
        try{action.run();}catch(RuntimeException|LinkageError problem){report(where,problem);}
    }
    static <T> T get(String where,T fallback,Supplier<T> action){
        try{return action.get();}catch(RuntimeException|LinkageError problem){report(where,problem);return fallback;}
    }
}
