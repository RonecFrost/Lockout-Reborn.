import dev.lockoutreborn.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicLong;

public class LockoutTest {
    static void check(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args)throws Exception{
        var pool=Goals.load();int boards=0,filteredBoards=0;
        for(int size:new int[]{3,5,7,9})for(String preset:List.of("quick","normal","long"))for(int seed=0;seed<1000;seed++){
            var b=Rules.board(pool,size,seed,preset);check(b.size()==size*size&&b.stream().map(Goal::target).distinct().count()==b.size());boards++;
        }
        for(int size:new int[]{3,5,7,9}){
            int total=size*size,needed=Rules.majority(total);
            for(int i=0;i<=total;i++)check(Rules.winner(new int[]{i},total-i,total)==(i>=needed?0:-1));
        }
        check(Rules.winner(new int[]{13,0},12,25)==0&&Rules.winner(new int[]{9,8,7},1,25)==-1&&Rules.winner(new int[]{9,8,8},0,25)==0&&Rules.winner(new int[]{10,10,5},0,25)==-2&&Rules.winner(new int[]{11,6,6},2,25)==0);
        AtomicLong clock=new AtomicLong(700);Stopwatch t=new Stopwatch(clock::get);check(t.seconds()==0);clock.addAndGet(1_999_999_999L);check(t.seconds()==1);clock.addAndGet(1);check(t.seconds()==2);t.finish();clock.addAndGet(99_000_000_000L);t.finish();check(t.seconds()==2);
        Presets.Data p=Presets.defaults().size(7).difficulty("quick");
        for(Goal g:pool)if(g.difficulty()==0)p=p.toggle(g.id(),false);
        check(Presets.parse(Presets.export(p)).equals(p));check(!p.disabled().isEmpty());
        Path dir=Files.createTempDirectory("lockout-preset-test");Path file=dir.resolve("preset.txt");
        try{check(Presets.load(file).equals(Presets.defaults()));Presets.save(file,p);check(Presets.load(file).equals(p));Presets.save(file,p.clear());check(Presets.load(file).disabled().isEmpty());}finally{Files.deleteIfExists(file);Files.deleteIfExists(dir);}
        check(Presets.parse("size=4\ndifficulty=wrong\n").equals(Presets.defaults()));
        for(int seed=0;seed<1000;seed++){
            for(String preset:List.of("quick","normal","long")){
                var b=Rules.board(p.enabled(pool),9,seed,preset);check(b.size()==81&&b.stream().map(Goal::target).distinct().count()==81);
                for(Goal g:b){check(!p.disabled().contains(g.id()));if(preset.equals("quick"))check(g.difficulty()!=2);}filteredBoards++;
            }
        }
        try{Rules.board(List.of(),3,1,"quick");throw new AssertionError();}catch(IllegalArgumentException expected){}
        String first=pool.getFirst().id();check(!p.toggle(first,true).disabled().contains(first));
        System.out.println("PASS: "+pool.size()+" goals; "+boards+" ordinary boards, "+filteredBoards+" filtered boards; solo thresholds, stopwatch, multiplayer winners and persistent preset tests.");
    }
}
