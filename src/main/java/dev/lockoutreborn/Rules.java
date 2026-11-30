package dev.lockoutreborn;
import java.util.*;

public final class Rules {
    private Rules() {}
    public static List<Goal> board(List<Goal> pool, int size, long seed, String preset) {
        if (size < 3 || size > 9 || size % 2 == 0) throw new IllegalArgumentException("Board must be 3, 5, 7 or 9");
        int n = size * size;
        int easy = preset.equals("easy") ? n : preset.equals("quick") ? (n*7+9)/10 : preset.equals("long") ? n/4 : (n*4+9)/10;
        int hard = (preset.equals("easy")||preset.equals("quick")) ? 0 : preset.equals("long") ? n*4/10 : n/5;
        int[] quota = {easy,n-easy-hard,hard};
        Random random = new Random(seed);
        List<Goal> shuffled = new ArrayList<>(pool); Collections.shuffle(shuffled,random);
        List<Goal> result = new ArrayList<>(); Set<String> used = new HashSet<>(); Set<String> targets = new HashSet<>();
        Map<String,Integer> categories = new HashMap<>();
        for (int d=0; d<3; d++) {
            int left=quota[d];
            for (int pass=0; pass<2 && left>0;pass++) {
                for (Goal g:shuffled) {
                    if(left==0) break;
                    if(g.difficulty()!=d || used.contains(g.id()) || targets.contains(targetKey(g))) continue;
                    if(pass==0 && categories.getOrDefault(g.kind(),0)>=Math.max(3,(n+2)/3)) continue;
                    result.add(g); used.add(g.id()); targets.add(targetKey(g)); categories.merge(g.kind(),1,Integer::sum); left--;
                }
            }
            // An edited preset may exhaust a tier. Fill missing slots after all preferred quotas.
        }
        while(result.size()<n){
            Goal candidate=null;int bestPenalty=Integer.MAX_VALUE;
            for(Goal g:shuffled){
                if(used.contains(g.id())||targets.contains(targetKey(g))||(preset.equals("easy")&&g.difficulty()!=0)||(preset.equals("quick")&&g.difficulty()==2))continue;
                int penalty=(preset.equals("quick")?g.difficulty():preset.equals("long")?2-g.difficulty():Math.abs(g.difficulty()-1))*1000+categories.getOrDefault(g.kind(),0);
                if(penalty<bestPenalty){candidate=g;bestPenalty=penalty;}
            }
            if(candidate==null)throw new IllegalArgumentException("Not enough enabled, eligible unique objectives for this board. Enable more goals, choose a smaller board or change difficulty.");
            result.add(candidate);used.add(candidate.id());targets.add(targetKey(candidate));categories.merge(candidate.kind(),1,Integer::sum);
        }
        Collections.shuffle(result,random); return List.copyOf(result);
    }
    public static boolean miningMatches(String goal,String actual){
        String target=goal.startsWith("minecraft:")?goal.substring(10):goal;
        if(!actual.startsWith("minecraft:"))return false;
        String block=actual.substring(10);
        return target.equals(block)||(!target.startsWith("deepslate_")&&target.endsWith("_ore")&&block.equals("deepslate_"+target));
    }
    private static String targetKey(Goal g){
        return g.kind().equals("mine")&&g.target().startsWith("deepslate_")&&g.target().endsWith("_ore")?g.target().substring(10):g.target();
    }
    public static int majority(int total){return total/2+1;}
    // -1 active, -2 draw, otherwise winning side index.
    public static int winner(int[] scores, int remaining, int total) {
        if(scores.length==1)return scores[0]>=majority(total)?0:-1;
        int best=-1, runner=-1, who=-1; boolean tied=false;
        for(int i=0;i<scores.length;i++) {
            int s=scores[i];
            if(s>best) {runner=best;best=s;who=i;tied=false;}
            else {runner=Math.max(runner,s);if(s==best)tied=true;}
        }
        if(best>total/2 || (!tied && best>runner+remaining)) return who;
        if(remaining==0) return tied ? -2 : who;
        return -1;
    }
}
