import java.nio.file.Path;
import java.util.Map;
import net.fabricmc.mappingio.*;
import net.fabricmc.mappingio.adapter.*;
import net.fabricmc.mappingio.tree.*;
import net.fabricmc.mappingio.format.*;
public class Merge {
    public static void main(String[] args)throws Exception{
        var m=new MemoryMappingTree();
        MappingReader.read(Path.of("intermediary.tiny"),m);
        var names=MappingReader.getNamespaces(Path.of("official.txt"));
        MappingReader.read(Path.of("official.txt"),new MappingNsRenamer(new MappingSourceNsSwitch(m,"official"),Map.of(names.get(0),"named",names.get(1),"official")));
        try(var w=MappingWriter.create(Path.of("merged.tiny"),MappingFormat.TINY_2_FILE)){m.accept(w);}
    }
}