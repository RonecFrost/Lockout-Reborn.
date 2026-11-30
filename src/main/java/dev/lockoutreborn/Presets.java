package dev.lockoutreborn;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Server-owned settings; stable goal IDs, not translated names. */
public final class Presets {
    public record Data(int size,String difficulty,Set<String> disabled) {
        public Data {
            if(size<3||size>9||size%2==0)size=5;
            if(!List.of("easy","quick","normal","long").contains(difficulty))difficulty="normal";
            disabled=Collections.unmodifiableSet(new TreeSet<>(disabled));
        }
        public Data size(int n){return new Data(n,difficulty,disabled);}
        public Data difficulty(String p){return new Data(size,p,disabled);}
        public Data toggle(String id,boolean enable){var next=new TreeSet<>(disabled);if(enable)next.remove(id);else next.add(id);return new Data(size,difficulty,next);}
        public Data clear(){return new Data(size,difficulty,Set.of());}
        public List<Goal> enabled(List<Goal> pool){return pool.stream().filter(g->!disabled.contains(g.id())).toList();}
    }
    public static Data defaults(){return new Data(5,"normal",Set.of());}
    public static String export(Data d){
        StringBuilder b=new StringBuilder("# Lockout Reborn preset v1\nsize=").append(d.size()).append("\ndifficulty=").append(d.difficulty()).append("\n");
        for(String id:d.disabled())b.append("disabled=").append(id).append('\n');return b.toString();
    }
    public static Data parse(String text){
        int size=5;String difficulty="normal";Set<String> disabled=new TreeSet<>();
        for(String line:text.split("\\R")){
            if(line.startsWith("size=")){try{size=Integer.parseInt(line.substring(5).trim());}catch(NumberFormatException ignored){}}
            else if(line.startsWith("difficulty="))difficulty=line.substring(11).trim();
            else if(line.startsWith("disabled=")){String id=line.substring(9).trim();if(!id.isEmpty())disabled.add(id);}
        }return new Data(size,difficulty,disabled);
    }
    public static Data load(Path path)throws IOException{return Files.exists(path)?parse(Files.readString(path,StandardCharsets.UTF_8)):defaults();}
    public static void save(Path path,Data data)throws IOException{
        Files.createDirectories(path.toAbsolutePath().getParent());Path tmp=path.resolveSibling(path.getFileName()+".tmp");
        Files.writeString(tmp,export(data),StandardCharsets.UTF_8);
        try{Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}catch(AtomicMoveNotSupportedException ex){Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);}
    }
    private Presets(){}
}
