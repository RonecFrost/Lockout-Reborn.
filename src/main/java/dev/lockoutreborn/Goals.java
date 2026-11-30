package dev.lockoutreborn;
import java.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public final class Goals {
    public static List<Goal> load() {
        List<Goal> result = new ArrayList<>(); Set<String> ids = new HashSet<>();
        try(var in = Goals.class.getResourceAsStream("/lockout-goals.tsv")) {
            if(in==null) throw new IOException("Missing goal catalog");
            try(var r = new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))) {
                for(String line; (line=r.readLine())!=null;) {
                    if(line.isBlank() || line.startsWith("#")) continue;
                    String[] s=line.split("\t",-1); if(s.length!=7) throw new IOException("Malformed goal: "+line);
                    Goal g=new Goal(s[0],s[1],Integer.parseInt(s[2]),Integer.parseInt(s[3]),s[4],s[5],s[6]);
                    if(!ids.add(g.id())) throw new IOException("Duplicate goal: "+g.id()); result.add(g);
                }
            }
        } catch(IOException e) {throw new IllegalStateException(e);}
        return List.copyOf(result);
    }
}
