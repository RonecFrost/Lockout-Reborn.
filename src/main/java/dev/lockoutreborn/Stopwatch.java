package dev.lockoutreborn;
import java.util.function.LongSupplier;

/** Monotonic elapsed real time; freezes at completion, independent of TPS. */
public final class Stopwatch {
    private final LongSupplier clock;
    private final long start;
    private int finished=-1;
    public Stopwatch(){this(System::nanoTime);}
    public Stopwatch(LongSupplier clock){this.clock=clock;start=clock.getAsLong();}
    public int seconds(){return finished>=0?finished:(int)Math.min(Integer.MAX_VALUE,Math.max(0L,(clock.getAsLong()-start)/1_000_000_000L));}
    public void finish(){if(finished<0)finished=seconds();}
}
