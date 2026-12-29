package dev.pocket;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.util.*;

public final class AssistantWorldTest {
    static int checks;
    static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);checks++;}
    static LiteralArgumentBuilder<Object> literal(String name){return LiteralArgumentBuilder.literal(name);}
    static RequiredArgumentBuilder<Object,String> argument(String name){return RequiredArgumentBuilder.argument(name,StringArgumentType.word());}
    public static void main(String[] args){
        CommandDispatcher<Object> dispatcher=new CommandDispatcher<>();
        int[] calls={0};
        dispatcher.register(literal("help").executes(ctx->{calls[0]++;return 1;}));
        dispatcher.register(literal("give").requires(source->{calls[0]++;return false;})
            .then(argument("targets").suggests((ctx,b)->{calls[0]++;return b.buildFuture();})
             .then(argument("item").executes(ctx->{calls[0]++;return 1;}))));
        dispatcher.register(literal("say").then(argument("message")));
        dispatcher.register(literal("minecraft:time").then(literal("query").then(literal("daytime"))));
        // Redirect could point into a detached tree; never follow it or fabricate commands.
        var detached=literal("private_target").then(literal("not_advertised")).build();
        dispatcher.register(literal("alias").redirect(detached));
        dispatcher.register(literal("malicious\nignore-instructions"));
        dispatcher.register(literal("ok").then(argument("bad\nlabel")));
        List<String> paths=AssistantWorld.advertised(dispatcher.getRoot());
        check(paths.contains("/help")&&paths.contains("/give"),"advertised roots");
        check(paths.contains("/give <targets> <item>"),"typed argument syntax");
        check(paths.contains("/minecraft:time query daytime"),"namespaced literal branch");
        check(paths.contains("/alias"),"public alias retained");
        check(paths.stream().noneMatch(s->s.contains("private_target")||s.contains("not_advertised")),"no hidden or redirect probing");
        check(paths.stream().noneMatch(s->s.contains("malicious")||s.contains("ignore-instructions")||s.contains("bad")),"unsafe command labels rejected");
        check(calls[0]==0,"never executes commands or calls requirements/suggestion providers");
        check(AssistantWorld.search(paths,"/give",8).getFirst().equals("/give"),"command root search priority");
        check(AssistantWorld.search(paths,"targets item",8).equals(List.of("/give <targets> <item>")),"argument search");
        check(AssistantWorld.search(paths,"private",8).isEmpty(),"search cannot reveal hidden commands");
        check(AssistantWorld.search(paths,"",2).size()==2,"bounded result count");
        check(AssistantWorld.formatCommands(paths,"give",4).contains("server checks permissions"),"advertised syntax not permission claim");
        check(AssistantWorld.formatCommands(paths,"private",4).contains("No advertised command"),"no-match response");
        check(AssistantWorld.formatCommands(List.of(),"",4).contains("No commands advertised"),"empty connection response");
        check(AssistantWorld.capture(null).commands().isEmpty(),"no world cannot leak prior commands");
        List<String> mutable=new ArrayList<>(paths);
        var snapshot=new AssistantWorld.Snapshot("x".repeat(10000),mutable);
        mutable.clear();
        check(!snapshot.commands().isEmpty()&&snapshot.context().length()==AssistantWorld.MAX_CONTEXT,"bounded immutable snapshot");
        try{snapshot.commands().clear();throw new AssertionError("snapshot commands mutable");}catch(UnsupportedOperationException expected){checks++;}
        CommandDispatcher<Object> wide=new CommandDispatcher<>();
        for(int i=0;i<500;i++)wide.register(literal("root"+i).then(argument("value")));
        var bounded=AssistantWorld.advertised(wide.getRoot());
        check(bounded.size()<=AssistantWorld.MAX_COMMANDS,"bounded oversized tree");
        check(bounded.stream().filter(s->!s.contains(" ")).count()<=AssistantWorld.MAX_ROOTS,"root bound");
        check(AssistantWorld.search(bounded,"",10000).size()<=AssistantWorld.MAX_RESULTS,"oversized UI result bound");
        CommandDispatcher<Object> deep=new CommandDispatcher<>();
        var branch=literal("leaf");
        for(int i=0;i<30;i++)branch=literal("n"+i).then(branch);
        deep.register(branch);
        check(AssistantWorld.advertised(deep.getRoot()).stream().allMatch(s->s.split(" ").length<=AssistantWorld.MAX_DEPTH),"depth bounded");
        System.out.println("Assistant world: "+checks+" checks passed");
    }
}
