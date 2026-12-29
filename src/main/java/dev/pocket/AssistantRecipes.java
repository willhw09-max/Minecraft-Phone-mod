package dev.pocket;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/**
 * Exact vanilla recipes from our factual Java 26.3 reference. The index is
 * generated from the local game jar (see assistant_recipe_index.py); it is
 * not a claim about a modpack or a server's altered recipe availability.
 */
final class AssistantRecipes {
    record Match(String topic,String answer){}
    private record Recipe(String id,String kind,String text){}
    private static final String ROOT="/assets/pocket/assistant/vanilla-recipes-26.3.tsv";
    private static final Map<String,List<Recipe>> RECIPES=load();
    private static final String TOOL="(?:pickaxe|axe|shovel|hoe|sword|spear)";
    private static final String MATERIAL="(?:wooden|wood|stone|cobblestone|copper|iron|golden|gold|diamond|netherite)";
    private static final String ARTICLE="(?:(?:a|an|one|the) )?";
    private static final String VERB="(?:craft|make|build|create|upgrade|smelt)";
    private static final Pattern REQUEST=Pattern.compile("^(?:(?:how (?:do|can|should|would) (?:i|you|we) |how to )"+VERB+"|"+VERB+"|what (?:do|would|should) (?:i|you|we) need (?:to "+VERB+"|for)|what (?:is|are) (?:the )?(?:crafting )?(?:recipe|ingredients) (?:for|of)|(?:crafting )?recipe (?:for|of)|what materials (?:do (?:i|you|we) need )?(?:to "+VERB+"|for)) "+ARTICLE+"(.+)$");
    private static final Pattern COUNT=Pattern.compile("^how many [a-z ]{1,50} (?:(?:do|would|will) (?:i|you|we) need )?(?:(?:are|is) (?:needed|required) )?(?:to "+VERB+"|for) "+ARTICLE+"(.+)$");
    private static final Pattern SUFFIX=Pattern.compile("^"+ARTICLE+"(.+?) (?:crafting )?recipe$");
    private static final Pattern AMOUNT=Pattern.compile("^how many [a-z ]{1,50} (?:does|will) "+ARTICLE+"(.+?) (?:take|need|require)(?: to "+VERB+")?$");
    private static final Pattern FOLLOW_MATERIAL=Pattern.compile("^(?:and|what about|how about|then) "+ARTICLE+"("+MATERIAL+")(?: (?:one|"+TOOL+"))?$");
    private static final Pattern TOOL_MATERIAL=Pattern.compile("^("+TOOL+") (?:from|with|out of) "+ARTICLE+"("+MATERIAL+")(?: (?:planks?|ingots?|gems?))?$");
    private static final Pattern EXPLICIT_FOLLOW=Pattern.compile("^(?:how many (?:sticks?|planks?|ingots?|materials|diamonds?|cobblestone)(?: do (?:i|we|you) need)?|what (?:materials|ingredients)(?: do (?:i|we|you) need)?|how (?:do|can) (?:i|we|you) (?:craft|make) (?:it|that|that one)|how to (?:craft|make) (?:it|that))$");
    private static final Map<String,String> ALIASES=Map.ofEntries(
        Map.entry("pick axe","pickaxe"),Map.entry("pick axes","pickaxe"),Map.entry("crafting bench","crafting table"),
        Map.entry("workbench","crafting table"),Map.entry("boat","oak boat"),Map.entry("bed","white bed"),
        Map.entry("planks","oak planks"),Map.entry("wooden planks","oak planks"),Map.entry("wood planks","oak planks"),
        Map.entry("wooden plank","oak planks"),Map.entry("wood plank","oak planks"),
        Map.entry("flint and steel","flint and steel"),Map.entry("enchantment table","enchanting table"),Map.entry("redstone repeater","repeater"),Map.entry("redstone comparator","comparator"),Map.entry("redstone dust","redstone"),
        Map.entry("stone bricks","stone bricks"),Map.entry("stairs",""),Map.entry("rails","rail")
    );

    private AssistantRecipes(){}
    private static Map<String,List<Recipe>> load(){
        Map<String,List<Recipe>> index=new HashMap<>();
        try(InputStream in=AssistantRecipes.class.getResourceAsStream(ROOT)){
            if(in==null)return Map.of();
            try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){
                for(int n=0;n<5000;n++){
                    String line=r.readLine();if(line==null)break;
                    if(line.startsWith("#")||line.length()>1500)continue;
                    String[] fields=line.split("\\t",4);
                    if(fields.length!=4||!fields[0].matches("[a-z0-9_]+")||!fields[1].matches("[a-z0-9_]+"))continue;
                    index.computeIfAbsent(fields[0],k->new ArrayList<>()).add(new Recipe(fields[1],fields[2],fields[3].replace("\\n","\n")));
                }
            }
        }catch(IOException|RuntimeException e){return Map.of();}
        index.replaceAll((key,value)->List.copyOf(value));
        return Map.copyOf(index);
    }
    static int count(){return RECIPES.size();}
    private static String clean(String question){
        if(question==null)return "";
        String input=question.strip().replaceFirst("(?i) (?:on|in) (?:my|the|this|a) (?:minecraft )?server([?!.]*)$","$1");
        String q=AssistantOffline.factQuestion(input);
        if(q.isBlank())return "";
        q=q.replaceFirst("^(?:in )?(?:vanilla minecraft(?: java edition)?|minecraft(?: java edition)?|vanilla)(?::|,)? ","");
        q=q.replaceFirst(" (?:in|on|for) (?:vanilla minecraft(?: java edition)?|minecraft(?: java edition)?|vanilla)$","");
        q=q.replaceFirst("^please ","").replaceFirst("(?:,)? please$","").strip();
        q=q.replaceFirst(" (?:in|on) (?:minecraft )?survival(?: mode)?$","").replaceFirst(" (?:at|using) (?:a|the) crafting table$","");
        return q;
    }
    /** Used to avoid sending explicit unsupported recipe requests to a model to guess. */
    static boolean request(String question){
        if(question==null||question.length()>700)return false;
        String q=question.toLowerCase(Locale.ROOT).strip().replaceAll("[?!.]+$","").replaceFirst("^please ","");
        // Generic 'make' is not enough (e.g., make friends or a plan). Reserve
        // unsupported routing for explicit crafting or recipe/materials wording.
        return q.matches("(?s)^(?:how (?:do|can|should|would) (?:i|you|we) |how to )craft .+")
            ||q.matches("(?s)^craft .+")||q.matches("(?s)^.*\\b(?:crafting recipe|recipe for|the recipe|ingredients for|what materials)\\b.*")
            ||q.matches("(?s)^.+ recipe$")
            ||(q.matches("(?s)^(?:how (?:do|can|should|would) (?:i|you|we) |how to )(?:make|build|create|upgrade) .+")&&
                    q.matches("(?s).*\\b(?:minecraft|pickaxe|redstone|netherite|crafting table|modded)\\b.*"));
    }
    private static String material(String value){
        return switch(value){case "wood"->"wooden";case "gold"->"golden";case "cobblestone"->"stone";default->value;};
    }
    private static String toolType(String topic){
        if(topic==null)return "";
        String x=topic.replace('_',' ');
        if(x.matches(TOOL))return x;
        if(x.matches(MATERIAL+" "+TOOL))return x.substring(x.indexOf(' ')+1);
        return "";
    }
    static Match find(String question,String previous){
        String q=clean(question);if(q.isBlank())return null;
        boolean explicit=question.toLowerCase(Locale.ROOT).matches("(?s).*\\b(?:minecraft|vanilla|craft|crafting|recipe)\\b.*");
        if(previous!=null&&!previous.isBlank()){
            Matcher follow=FOLLOW_MATERIAL.matcher(q);
            String tool=toolType(previous);
            if(follow.matches()&&!tool.isEmpty())return resolve(material(follow.group(1))+" "+tool,true,"");
            if(EXPLICIT_FOLLOW.matcher(q).matches())return resolve(previous.replace('_',' '),true,"");
        }
        String target="",manner="";
        Matcher m=REQUEST.matcher(q);
        if(m.matches()){target=m.group(1);if(q.contains("smelt "))manner="smelt";}
        else if((m=COUNT.matcher(q)).matches())target=m.group(1);
        else if((m=AMOUNT.matcher(q)).matches())target=m.group(1);
        else if((m=SUFFIX.matcher(q)).matches())target=m.group(1);
        else return null;
        target=target.replaceFirst(" from scratch$","").strip();
        // Don't reinterpret a general baking/workshop question as Minecraft; an
        // explicit in-game crafting question or recipe name resolves ambiguity.
        if(!explicit&&(target.equals("bread")||target.equals("workbench")||target.equals("cake")||target.equals("paper")))return null;
        return resolve(target,explicit,manner);
    }
    private static Match resolve(String input,boolean explicit,String manner){
        String text=input.strip().replace("pick axe","pickaxe").replaceFirst("^minecraft:","").replace('_',' ');
        if(text.equals("leather armor"))return null;
        if(text.matches(MATERIAL+" "+TOOL+"s"))text=text.substring(0,text.length()-1);
        if(text.matches(TOOL+"s"))text=text.substring(0,text.length()-1);
        Matcher mat=TOOL_MATERIAL.matcher(text);
        if(mat.matches())text=material(mat.group(2))+" "+mat.group(1);
        if(text.matches(MATERIAL+" "+TOOL)){
            int split=text.indexOf(' ');text=material(text.substring(0,split))+text.substring(split);
        }
        if(text.matches(TOOL))return genericTool(text);
        if(ALIASES.containsKey(text))text=ALIASES.get(text);
        if(text.isEmpty())return null;
        String id=text.replace(' ','_');
        if(!id.matches("[a-z0-9_]{1,100}"))return null;
        if(!RECIPES.containsKey(id)&&id.endsWith("s")&&RECIPES.containsKey(id.substring(0,id.length()-1)))id=id.substring(0,id.length()-1);
        List<Recipe> all=RECIPES.get(id);if(all==null||all.isEmpty())return null;
        String item=id;
        Recipe chosen=all.stream().min(Comparator.comparingInt((Recipe r)->rank(r,item,manner)).thenComparingInt(r->r.id().length()).thenComparing(Recipe::id)).orElseThrow();
        String heading="Vanilla Minecraft Java 26.3: ";
        String answer=heading+chosen.text();
        if(input.equals("boat"))answer+=" Other wood types use their matching planks; bamboo makes a raft.";
        if(input.equals("bed"))answer+=" Use matching-color wool for the desired color.";
        if(input.equals("planks")||input.equals("wooden planks")||input.equals("wood planks"))answer+=" Other log types produce their matching planks.";
        answer+=" Server/modded recipes may differ.";
        return new Match(id,answer);
    }
    private static int rank(Recipe r,String item,String manner){
        if(manner.equals("smelt")&&r.kind().equals("smelting"))return -100;
        if(r.kind().equals("smithing_transform"))return -10;
        boolean canonical=r.id().equals(item);
        if(canonical)return 0;
        if(r.kind().startsWith("crafting"))return 1;
        if(r.kind().equals("smelting"))return 2;
        return 3;
    }
    private static Match genericTool(String tool){
        Match wooden=resolve("wooden "+tool,true,"");
        if(wooden==null)return null;
        String more="\nFor a stone "+tool+", use cobblestone, cobbled deepslate or blackstone instead of planks. Copper, iron and gold use their ingots; diamond uses diamonds. Netherite is an upgrade from diamond at a smithing table with an upgrade template and a netherite ingot.";
        if(tool.equals("pickaxe"))more="\nThe same pattern works for stone (cobblestone, blackstone or cobbled deepslate), copper/iron/gold ingots or diamonds. Netherite requires upgrading a diamond pickaxe with a netherite ingot and Netherite Upgrade Smithing Template at a smithing table.";
        return new Match(tool,wooden.answer()+more);
    }
}

