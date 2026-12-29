package dev.pocket;

import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Read-only, client-thread snapshot for Pocket Assistant, explicitly opted into by its caller.
 * Never executes commands, invokes command requirements/suggestions, fetches remote data,
 * opens containers, reads messages, enumerates other players, or identifies the server.
 */
final class AssistantWorld {
    static final int MAX_CONTEXT=3500,MAX_COMMANDS=320,MAX_ROOTS=160,MAX_NODES=2048,MAX_DEPTH=12,MAX_SYNTAX=160,MAX_RESULTS=80;
    record Snapshot(String context,List<String> commands){
        Snapshot {
            context=context==null?"":context.substring(0,Math.min(context.length(),MAX_CONTEXT));
            commands=commands==null?List.of():List.copyOf(commands.subList(0,Math.min(commands.size(),MAX_COMMANDS)));
        }
    }
    static Snapshot unavailable(){return new Snapshot("No active Minecraft world.",List.of());}
    static Snapshot capture(Minecraft mc){
        if(mc==null||mc.level==null||mc.player==null)return unavailable();
        List<String> commands=List.of();
        try{
            var connection=mc.getConnection();
            if(connection!=null&&connection.getCommands()!=null)commands=advertised(connection.getCommands().getRoot());
        }catch(RuntimeException ignored){}
        try{
            ClientLevel level=mc.level;
            var player=mc.player;var pos=player.blockPosition();
            var food=player.getFoodData();
            String biome=level.hasChunkAt(pos)?level.getBiome(pos).unwrapKey().map(k->id(k.identifier())).orElse("unknown"):"unknown";
            String mode=mc.gameMode==null?"unknown":mc.gameMode.getPlayerMode().getName();
            String weather=level.isThundering()?"thunderstorm":level.isRaining()?"rain":"clear";
            String armor=item(player.getItemBySlot(EquipmentSlot.HEAD))+" head, "+
                         item(player.getItemBySlot(EquipmentSlot.CHEST))+" chest, "+
                         item(player.getItemBySlot(EquipmentSlot.LEGS))+" legs, "+
                         item(player.getItemBySlot(EquipmentSlot.FEET))+" feet ("+player.getArmorValue()+" armor points)";
            String context=String.format(Locale.ROOT,
                "Mode: %s%nHealth: %.1f / %.1f%nHunger: %d / 20 (saturation %.1f)%nLocation: X=%d Y=%d Z=%d%nDimension: %s%nBiome: %s%nTime: %d / 24000 day ticks%nWeather: %s%nMain hand: %s%nOff hand: %s%nArmor: %s%nInventory: %s%nLooking at: %s",
                mode,player.getHealth(),player.getMaxHealth(),food.getFoodLevel(),food.getSaturationLevel(),pos.getX(),pos.getY(),pos.getZ(),
                id(level.dimension().identifier()),biome,Math.floorMod(level.getDefaultClockTime(),24000),weather,
                item(player.getMainHandItem()),item(player.getOffhandItem()),armor,inventory(player.getInventory().getNonEquipmentItems()),lookingAt(mc));
            return new Snapshot(context,commands);
        }catch(RuntimeException transition){
            // The level/player can change during a disconnect; avoid stale personal information.
            return unavailable();
        }
    }
    static String id(Identifier identifier){
        if(identifier==null)return "unknown";
        String value=identifier.toString();return value.length()>96?value.substring(0,96):value;
    }
    static String item(ItemStack stack){
        if(stack==null||stack.isEmpty())return "empty";
        String value=id(BuiltInRegistries.ITEM.getKey(stack.getItem()))+" x"+Math.clamp(stack.getCount(),0,99999);
        if(stack.isDamageableItem())value+=" (durability "+Math.max(0,stack.getMaxDamage()-stack.getDamageValue())+"/"+stack.getMaxDamage()+")";
        return value;
    }
    static String inventory(List<ItemStack> slots){
        int occupied=0;
        LinkedHashMap<String,Long> items=new LinkedHashMap<>();
        for(int i=0;i<Math.min(slots.size(),64);i++){
            ItemStack stack=slots.get(i);if(stack==null||stack.isEmpty())continue;
            occupied++;items.merge(id(BuiltInRegistries.ITEM.getKey(stack.getItem())),(long)Math.clamp(stack.getCount(),0,99999),Long::sum);
        }
        StringJoiner result=new StringJoiner(", ");
        int groups=0;
        for(var e:items.entrySet()){
            if(groups++>=18)break;
            result.add(e.getKey()+" x"+e.getValue());
        }
        return occupied+"/"+slots.size()+" occupied slots; "+(items.isEmpty()?"empty":result.toString()+(items.size()>18?", "+(items.size()-18)+" more item types":""));
    }
    static String lookingAt(Minecraft mc){
        if(mc.hitResult instanceof BlockHitResult hit&&hit.getType()==HitResult.Type.BLOCK&&mc.level.hasChunkAt(hit.getBlockPos()))
            return "block "+id(BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(hit.getBlockPos()).getBlock()));
        if(mc.hitResult instanceof EntityHitResult hit&&!(hit.getEntity() instanceof Player)&&!hit.getEntity().isInvisibleTo(mc.player))
            return "entity "+id(BuiltInRegistries.ENTITY_TYPE.getKey(hit.getEntity().getType()));
        // No other-player information, including name, location or inventory.
        return "not captured";
    }

    record Path<S>(CommandNode<S> node,String syntax,int depth) {}
    static String segment(CommandNode<?> node){
        if(!(node instanceof LiteralCommandNode<?>||node instanceof ArgumentCommandNode<?,?>))return null;
        String name=node.getName();
        // Command trees are server-controlled data. Exclude arbitrary labels/control chars.
        if(name==null||!name.matches("[A-Za-z0-9_.:-]{1,64}"))return null;
        return node instanceof ArgumentCommandNode<?,?>?"<"+name+">":name;
    }
    /** Only walk advertised children; never call requirements, suggestions, command functions or redirects. */
    static <S> List<String> advertised(CommandNode<S> root){
        if(root==null)return List.of();
        LinkedHashSet<String> syntax=new LinkedHashSet<>();
        ArrayDeque<Path<S>> pending=new ArrayDeque<>();
        int visits=0;
        for(CommandNode<S> node:root.getChildren()){
            if(visits++>=MAX_NODES||syntax.size()>=MAX_ROOTS)break;
            if(!(node instanceof LiteralCommandNode<?>))continue;
            String part=segment(node);if(part==null)continue;
            String path="/"+part;
            if(syntax.add(path))pending.addLast(new Path<>(node,path,1));
        }
        // Breadth-first: expose roots first, then compact argument forms, before deep branches.
        while(!pending.isEmpty()&&syntax.size()<MAX_COMMANDS&&visits<MAX_NODES){
            Path<S> p=pending.removeFirst();if(p.depth()>=MAX_DEPTH)continue;
            for(CommandNode<S> child:p.node().getChildren()){
                if(visits++>=MAX_NODES||syntax.size()>=MAX_COMMANDS)break;
                String part=segment(child);if(part==null)continue;
                String path=p.syntax()+" "+part;
                if(path.length()>MAX_SYNTAX)continue;
                if(syntax.add(path))pending.addLast(new Path<>(child,path,p.depth()+1));
            }
        }
        return List.copyOf(syntax);
    }
    static List<String> search(List<String> commands,String query,int limit){
        if(commands==null||limit<=0)return List.of();
        limit=Math.min(limit,MAX_RESULTS);
        String q=query==null?"":query.toLowerCase(Locale.ROOT).strip();
        if(q.length()>128)q=q.substring(0,128);
        if(q.startsWith("/"))q=q.substring(1).strip();
        String term=q;String[] words=q.isBlank()?new String[0]:q.split("\\s+");
        ArrayList<String> matches=new ArrayList<>();
        for(int i=0;i<Math.min(commands.size(),MAX_COMMANDS);i++){
            String syntax=commands.get(i);
            if(syntax==null||!syntax.startsWith("/")||syntax.length()>MAX_SYNTAX)continue;
            String lower=syntax.toLowerCase(Locale.ROOT);
            if(Arrays.stream(words).allMatch(lower::contains))matches.add(syntax);
        }
        if(!term.isEmpty())matches.sort(Comparator.comparingInt((String s)->{
            String rest=s.substring(1).toLowerCase(Locale.ROOT);
            if(rest.equals(term))return 0;
            if(rest.startsWith(term+" "))return 1;
            if(rest.startsWith(term))return 2;
            return 3;
        }).thenComparingInt(String::length));
        return List.copyOf(matches.subList(0,Math.min(matches.size(),limit)));
    }
    static String formatCommands(List<String> commands,String query,int limit){
        List<String> matches=search(commands,query,limit);
        if(matches.isEmpty())return commands==null||commands.isEmpty()?"No commands advertised by the current world/connection.":"No advertised command syntax matches that search.";
        return "Commands advertised to this client (syntax shown; server checks permissions; some paths need more arguments):\n"+String.join("\n",matches);
    }
}
