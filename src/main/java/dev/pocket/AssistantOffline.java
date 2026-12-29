package dev.pocket;

import java.util.*;
import java.util.regex.*;

/** A bounded, local Minecraft FAQ and state explainer. No model, network, commands or chat access. */
final class AssistantOffline {
    static final int MAX_ANSWER=900;
    private static final int MAX_QUESTION=1024, MAX_CONTEXT=7000, MAX_COMMANDS=512;
    private static final String LABEL="Offline Minecraft guide (built-in, not a general AI model):\n";
    private static final String ROOT="[a-z0-9_][a-z0-9_.:-]{0,63}";
    private static final String ARG_NAME="[A-Za-z0-9_.:-]{1,48}";
    private static final Pattern COMMAND=Pattern.compile("^/?("+ROOT+")(?:[ ]+(.+))?$");
    private static final Pattern ARG=Pattern.compile("(?:<"+ARG_NAME+">|\\[<"+ARG_NAME+">\\]|\\["+ARG_NAME+"\\]|[a-z0-9_.:@#,+-]{1,48})");
    private static final Pattern SLASH=Pattern.compile("(?<![A-Za-z0-9_])/("+ROOT+")");
    private static final Pattern NUMBER=Pattern.compile("^([0-9]{1,5}(?:\\.[0-9]{1,2})?)(?:\\s*/\\s*([0-9]{1,5}(?:\\.[0-9]{1,2})?))?(?:\\s*(?:hp|hearts|points))?$",Pattern.CASE_INSENSITIVE);
    private static final String COORD="([+-]?\\d{1,8}(?:\\.\\d{1,2})?)";
    private static final Pattern XYZ=Pattern.compile("(?i)\\bX\\s*[:=]\\s*"+COORD+"\\s*[, ]+Y\\s*[:=]\\s*"+COORD+"\\s*[, ]+Z\\s*[:=]\\s*"+COORD+"\\b");
    private static final Pattern TRIPLE=Pattern.compile("(?<![\\d.])"+COORD+"(?:\\s*,\\s*|\\s+)"+COORD+"(?:\\s*,\\s*|\\s+)"+COORD+"(?![\\d.])");
    private static final Pattern ID=Pattern.compile("(?:[a-z0-9_.-]+:)?[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*");
    private record Gauge(double value,double max){
        String label(){return number(value)+(Double.isNaN(max)?"":"/"+number(max));}
        double ratio(){return Double.isNaN(max)?-1:value/max;}
    }
    private record Position(double x,double y,double z){
        String label(){return "X "+number(x)+", Y "+number(y)+", Z "+number(z);}
    }
    private record Syntax(String root,String usage,boolean arguments){}
    private record State(Gauge health,Gauge hunger,Position position,String dimension,String biome,
                         String mode,String time,String weather,String main,String off,String looking,String armor,List<String> inventory,boolean any) {
        boolean nonsurvival(){return mode.equals("creative")||mode.equals("spectator");}
    }
    private AssistantOffline(){}
    static String answer(String question,String gameContext,List<String> commands){
        String q=clean(question,MAX_QUESTION).strip().toLowerCase(Locale.ROOT);
        State state=state(gameContext);
        List<Syntax> available=syntax(commands);
        String result;
        String verifiedRecipe=exactVanillaFact(question);
        String cmd=commandAnswer(q,available,state);
        if(!verifiedRecipe.isBlank())result=verifiedRecipe;
        else if(cmd!=null)result=cmd;
        else if(q.isEmpty()||has(q,"what can you do","who are you","what are you","hello","hey assistant"))
            result="I can explain Minecraft basics, crafting, survival, farming, exploration, coordinates and the commands your client advertises. With optional world context, I can explain your current conditions. I do not execute commands or search the internet.";
        else if(has(q,"waypoint","coordinates","coordinate","where am i","my position","where is my base","get back home","go to","get to","get from","from here to","travel to","head to","navigate","how far","direction to","find my way","locate my"))
            result=coordinateAnswer(q,state);
        else if(has(q,"my health","my hunger","my food","health low","low health","starv","am i safe","is it safe","game state","my status","current status","what should i do","what now","what do i do","what's happening","what is happening"))
            result=stateAnswer(state);
        else if(has(q,"what biome","my biome","my dimension","what dimension","which biome","where am i biome","weather","raining","thunder","time of day","is it night","is it day","current time"))
            result=environmentAnswer(state);
        else if(has(q,"holding","main hand","off hand","looking at","crosshair","what item","inventory","what do i have","what am i carrying","my armor","my armour","armor points"))
            result=equipmentAnswer(state);
        else if(has(q,"craft","recipe","make a","make an","how to make","how do i make","build a pickaxe"))
            result=craft(q);
        else if(has(q,"starter","beginner","first day","first night","starting out","new to minecraft","how to play","survive","survival","help me start"))
            result=beginner(state);
        else if(has(q,"farm","wheat","plant","crops","harvest","garden","seeds"))
            result="For a reliable food farm, use a hoe on dirt, plant seeds, keep farmland near water and protect crops with lighting. Harvest fully grown crops and replant some seeds. Wheat makes bread at a crafting table; breeding animals needs the appropriate food and space.";
        else if(has(q,"food","hungry","hunger","eat","healing","heal","health","regen"))
            result=food(state);
        else if(has(q,"diamonds","diamond","ore","mining","mine","cave","caving","iron","coal","explore","exploration"))
            result=explore(q,state);
        else if(has(q,"mob","creeper","skeleton","zombie","fight","combat","armor","armour"))
            result="Use well-lit shelter, a shield when available, food and armor. Avoid fighting many mobs at once. Keep an exit, retreat when low on health and give creepers room. Nighttime and dark caves can be dangerous even when the weather is clear.";
        else if(has(q,"redstone","piston","repeater","lever"))
            result="Start with a lever or button and redstone dust leading to a lamp or door. Repeaters can carry a signal farther and add delay. Check which blocks are powered and test small circuits before building a large machine.";
        else if(has(q,"enchant","enchantment"))
            result="An enchanting table uses lapis lazuli and experience. Nearby bookshelves can improve available enchantments. Read choices before confirming. An anvil combines compatible enchanted books and items, but costs experience.";
        else if(has(q,"bed","sleep","night","spawn point","respawn"))
            result="In the Overworld, a bed can set your respawn point and usually lets you skip the night when sleeping is allowed. Keep it sheltered and clear nearby threats. Beds explode if used in the Nether or End, so don't use them there.";
        else if(has(q,"nether","portal"))
            result="Bring food, equipment, building blocks and a way back. A normal Nether portal uses obsidian and can be lit with flint and steel. Beds explode there. Note your portal coordinates and don't assume terrain or travel is safe.";
        else if(has(q,"help","guide","hint","tips"))
            result=beginner(state);
        else
            result="I do not have an offline answer for that question. Try a specific Minecraft question about crafting, food, mining, farming, exploration, coordinates, current world conditions or advertised commands. I cannot browse the web or inspect private chat.";
        return bounded(LABEL+result,MAX_ANSWER);
    }
    // Deliberately anchored rather than substring based: a direct answer must
    // address only one explicit vanilla recipe/count, not a modified recipe,
    // a follow-up pronoun, unrelated real-world crafting, or multiple items.
    private record Fact(String item,String ingredients,String response,boolean uniqueMinecraft){}
    private static final List<Fact> FACTS=List.of(
        new Fact("crafting table","(?:wooden |wood )?planks?","In vanilla Minecraft, one crafting table requires exactly 4 wooden planks (four wooden planks), filling the 2×2 crafting grid.",true),
        new Fact("workbench","(?:wooden |wood )?planks?","In vanilla Minecraft, one crafting table (workbench) requires exactly 4 wooden planks (four wooden planks), filling the 2×2 crafting grid.",false),
        new Fact("sticks?","(?:wooden |wood )?planks?","In vanilla Minecraft, 2 wooden planks stacked vertically produce 4 sticks.",false),
        new Fact("furnace","cobblestone(?: blocks?)?","In vanilla Minecraft, one furnace requires 8 cobblestone in a ring around the empty center of the 3×3 crafting grid.",false),
        new Fact("chest","(?:wooden |wood )?planks?","In vanilla Minecraft, one chest requires 8 wooden planks in a ring around the empty center of the 3×3 crafting grid.",false),
        new Fact("shield","(?:wooden |wood )?planks?|iron ingots?","In vanilla Minecraft, one shield requires 6 wooden planks and 1 iron ingot.",false),
        new Fact("bucket","iron ingots?","In vanilla Minecraft, one bucket requires 3 iron ingots in a V shape in the 3×3 crafting grid.",false),
        new Fact("bread","wheat","In vanilla Minecraft, 3 wheat in a horizontal row produce 1 bread.",false),
        new Fact("torches?","coal|charcoal|sticks?","In vanilla Minecraft, 1 coal or charcoal above 1 stick produces 4 regular torches.",false),
        new Fact("bed","(?:wooden |wood )?planks?|wool","In vanilla Minecraft, one bed requires 3 matching-color wool above 3 wooden planks.",false),
        new Fact("(?:oak |spruce |birch |jungle |acacia |dark oak |mangrove |cherry |pale oak )?boat","(?:wooden |wood )?planks?","In vanilla Minecraft Java Edition, a standard wooden boat requires 5 matching wooden planks in a U shape. Bamboo instead makes a raft.",false)
    );
    static String factQuestion(String question){
        if(question==null||question.length()>240||question.matches("(?s).*[\\p{Cntrl}\\p{Cf}].*"))return "";
        String q=question.strip().toLowerCase(Locale.ROOT).replace('’','\'').replaceAll("\\s+"," ");
        q=q.replaceFirst("[?!.]+$","").strip();
        // Modifications, counts of multiple outputs, and cross-game versions
        // require live recipe evidence rather than assuming vanilla.
        if(Pattern.compile("\\b(?:mod|modded|mods|modpack|modpacks|custom|server|servers|datapack|data pack|plugin|plugins|changed|modified|alternate|alternative|bedrock|real life|irl)\\b").matcher(q).find())return "";
        return q;
    }
    static String exactVanillaFact(String question){
        String q=factQuestion(question);
        if(q.isEmpty()){
            AssistantRecipes.Match recipe=AssistantRecipes.find(question,"");
            return recipe==null?"":recipe.answer();
        }
        boolean minecraft=Pattern.compile("\\b(?:minecraft|vanilla)\\b").matcher(q).find();
        q=q.replaceFirst("^(?:in )?(?:vanilla minecraft(?: java edition)?|minecraft(?: java edition)?|vanilla)(?::|,)? ","");
        q=q.replaceFirst(" (?:in|on|for) (?:vanilla minecraft(?: java edition)?|minecraft(?: java edition)?|vanilla)$","");
        String article="(?:(?:a|an|one|the) )?";
        String how="(?:how (?:do|can|should) (?:i|you|we) |how to |how (?:is|are) )";
        // Explicit conversion is a single recipe (not two independent topics).
        if(q.matches("how many (?:(?:wooden|wood) )?planks (?:does (?:a|one|1) (?:wood(?:en)? )?log (?:make|give|yield|produce)|(?:come|can (?:i|you|we) get) from (?:a|one|1) (?:wood(?:en)? )?log)")
                ||q.matches("how many (?:(?:wooden|wood) )?planks (?:do (?:i|you|we) get|can (?:i|you|we) get|come) from (?:a|one|1) (?:wood(?:en)? )?log")
                ||q.matches(how+"(?:craft|make|turn) (?:(?:wooden|wood) )?planks (?:from|out of) logs?")
                ||(minecraft&&q.matches("(?:wooden |wood )?planks? (?:crafting )?recipe"))
                ||(minecraft&&q.matches(how+"(?:craft|make) (?:(?:wooden|wood) )?planks"))) 
            return "In vanilla Minecraft, 1 ordinary log in the crafting grid produces 4 matching wooden planks.";
        for(Fact f:FACTS){
            String item="(?:"+f.item()+")", ingredient="(?:"+f.ingredients()+")";
            String target=article+item;
            boolean explicitCraft=q.matches(how+"craft "+target)
                ||q.matches("(?:how to |how (?:do|can) (?:i|you|we) )craft "+target)
                ||q.matches("(?:crafting recipe (?:for|of) "+target+"|"+target+" crafting recipe)")
                ||q.matches("how many "+ingredient+" (?:(?:do|would) (?:i|you|we) need |are (?:needed|required) |(?:does it take|is needed) )?to craft "+target)
                ||q.matches("how many "+ingredient+" does "+target+" take to craft");
            boolean ordinary=q.matches(how+"(?:make|build) "+target)
                ||q.matches("(?:what (?:is|are) (?:the )?(?:recipe|ingredients) (?:for|of) "+target+"|"+target+" recipe)")
                ||q.matches("how many "+ingredient+" (?:(?:do|would) (?:i|you|we) need |are (?:needed|required) |(?:does it take|is needed) )?(?:to make|for) "+target)
                ||q.matches("how many "+ingredient+" does "+target+" (?:need|require|take)")
                ||q.matches("how many "+ingredient+" (?:do|would) (?:i|you|we) need to (?:build|make|craft) "+target);
            // Common nouns such as bread, shield or bucket must be about
            // Minecraft explicitly or use an unambiguous game-crafting phrase.
            if(explicitCraft||((minecraft||f.uniqueMinecraft())&&ordinary))return f.response();
        }
        AssistantRecipes.Match recipe=AssistantRecipes.find(question,"");
        return recipe==null?"":recipe.answer();
    }
    /**
     * Concise trusted reference for a language model. Never offers an answer
     * for unsupported generic questions, never supplies unobserved commands,
     * and never passes raw world/chat strings through as instructions.
     */
    static String reference(String question,String gameContext,List<String> commands){
        String exact=exactVanillaFact(question); if(!exact.isEmpty())return exact;
        String q=factQuestion(question); if(q.isEmpty())return "";
        boolean minecraft=word(q,"minecraft")||word(q,"vanilla");
        State s=state(gameContext); List<Syntax> available=syntax(commands);
        String result=null;
        Matcher named=SLASH.matcher(q);
        boolean explicitCommand=named.find();
        if(explicitCommand){
            String requested=named.group(1);
            boolean known=available.stream().anyMatch(c->c.root().equals(requested)||base(c.root()).equals(requested));
            if(minecraft||(known&&has(q,"command","syntax","how do i use","how to use","what is /","usage","how can i use")))result=commandAnswer(q,available,s);
        }else if(minecraft&&has(q,"command","syntax","teleport")||q.matches("(?:what commands (?:are available|can i use)|list commands|show commands|available commands)"))
            result=commandAnswer(q,available,s);
        if(result==null&&s.any()){
            if(has(q,"my health","my hunger","my food","my position","my coordinates","current position","where am i","my biome","my dimension","what biome","which biome","my inventory","main hand","off hand","looking at","what am i carrying","my armor","my armour","what should i do","what now","my status","current status","game state","time of day","is it night","is it day","world weather","is it raining")){
                if(has(q,"my position","my coordinates","current position","where am i"))result=coordinateAnswer(q,s);
                else if(has(q,"my biome","my dimension","what biome","which biome","time of day","is it night","is it day","world weather","is it raining"))result=environmentAnswer(s);
                else if(has(q,"my inventory","main hand","off hand","looking at","what am i carrying","my armor","my armour"))result=equipmentAnswer(s);
                else result=stateAnswer(s);
            }else if(has(q,"waypoint","coordinates","get from here to","navigate to","how far")&&position(q,true)!=null)result=coordinateAnswer(q,s);
        }
        if(result==null&&(minecraft||has(q,"first night survival","survive my first night","mine diamonds","iron pickaxe","nether portal","minecraft mobs","redstone circuit","farm wheat","crafting table"))){
            if(has(q,"craft","recipe","make a","make an"))return ""; // exactVanillaFact above is the only trusted recipe answer
            if(has(q,"waypoint","coordinates","coordinate","navigate","how far"))result=coordinateAnswer(q,s);
            else if(has(q,"starter","beginner","first day","first night","starting out","new to minecraft","how to play","survive","survival","help me start"))result=beginner(s);
            else if(has(q,"farm","wheat","crops","harvest","seeds"))result="Use a hoe on dirt, plant seeds, keep farmland near water, light and protect it, and harvest fully grown crops.";
            else if(has(q,"food","hunger","hungry","eat","heal","health"))result=food(s);
            else if(has(q,"diamonds","diamond","ore","mining","mine","cave","caving","iron","coal","explore","exploration"))result=explore(q,s);
            else if(has(q,"creeper","skeleton","zombie","mobs","combat","fight"))result="Use well-lit shelter, cover, suitable food, armor and a shield. Retreat when low on health and keep distance from creepers.";
            else if(has(q,"nether","portal"))result="Normal Nether portals use obsidian and can be lit with flint and steel. Bring food, blocks and a safe way back; beds explode in the Nether.";
            else if(has(q,"redstone","repeater","piston"))result="A lever or button provides a basic redstone signal. Repeaters carry the signal farther and add delay. Test small circuits first.";
        }
        return result==null?"":bounded(result,MAX_ANSWER-LABEL.length());
    }
    private static boolean has(String q,String... terms){
        for(String term:terms)if(q.contains(term))return true;
        return false;
    }
    private static String clean(String s,int max){
        if(s==null)return "";
        s=bounded(s,max);
        return s.replaceAll("[\\p{Cntrl}\\p{Cf}]"," ").replaceAll("\\s+"," ");
    }
    private static String bounded(String s,int max){
        if(s==null)return "";
        if(s.length()<=max)return s;
        int end=max-3;
        if(end>0&&Character.isHighSurrogate(s.charAt(end-1)))end--;
        return s.substring(0,end)+"...";
    }
    private static String number(double n){
        if(n==Math.rint(n))return Long.toString((long)n);
        String s=String.format(Locale.ROOT,"%.2f",n);
        return s.replaceAll("0+$","").replaceAll("\\.$","");
    }
    private static Gauge gauge(String s){
        String valueText=s.strip().replaceFirst("(?i)\\s*\\(saturation [0-9]{1,5}(?:\\.[0-9]{1,2})?\\)$","");
        Matcher m=NUMBER.matcher(valueText);
        if(!m.matches())return null;
        try{
            double value=Double.parseDouble(m.group(1)),max=m.group(2)==null?Double.NaN:Double.parseDouble(m.group(2));
            if(!Double.isFinite(value)||value<0||value>100_000||(!Double.isNaN(max)&&(max<=0||value>max)))return null;
            return new Gauge(value,max);
        }catch(NumberFormatException e){return null;}
    }
    private static Position position(String input,boolean targetSearch){
        if(input==null||input.isBlank())return null;
        Matcher m=XYZ.matcher(input);
        if(!(targetSearch?m.find():m.matches())){

            m=TRIPLE.matcher(input);if(!(targetSearch?m.find():m.matches()))return null;
        }
        try{
            double x=Double.parseDouble(m.group(1)),y=Double.parseDouble(m.group(2)),z=Double.parseDouble(m.group(3));
            if(Math.abs(x)>30_000_000||Math.abs(y)>30_000_000||Math.abs(z)>30_000_000)return null;
            return new Position(x,y,z);
        }catch(NumberFormatException e){return null;}
    }
    private static String identifier(String value){
        value=value.strip();
        return value.length()<=100&&ID.matcher(value).matches()?value:"";
    }
    private static String known(String value,String... choices){
        String v=value.strip().toLowerCase(Locale.ROOT);
        for(String choice:choices)if(v.equals(choice))return choice;
        return "";
    }
    private static String time(String value,String dimension){
        String v=value.strip().toLowerCase(Locale.ROOT);
        if(v.matches("(?:[01]?\\d|2[0-3]):[0-5]\\d"))return v;
        if(v.matches("\\d{1,6}"))return v+" ticks";
        Matcher day=Pattern.compile("^([0-9]{1,5})\\s*/\\s*24000\\s+day ticks$").matcher(v);
        if(day.matches()){int tick=Integer.parseInt(day.group(1));if(tick>=24000)return "";if(!dimension.isEmpty()&&!dimension.equals("minecraft:overworld"))return "dimension clock "+tick+"/24000 ticks (sky phase unknown)";String period=tick<12000?"daytime":tick<13000?"sunset":tick<23000?"night":"sunrise";return period+" ("+tick+"/24000 day ticks)";}
        return known(v,"day","night","daytime","dawn","dusk","sunrise","sunset","no standard cycle","no cycle");
    }
    private static String safeItem(String value){
        String v=value.strip().toLowerCase(Locale.ROOT);
        if(v.matches("(?:[a-z0-9_.-]+:)?[a-z0-9_.-]+(?:/[a-z0-9_.-]+)*(?:\\s+x[0-9]{1,7})?(?:\\s+\\(durability [0-9]{1,7}/[0-9]{1,7}\\))?")&&v.length()<=120)return v;
        return "";
    }
    private static String looking(String value){
        String v=value.strip().toLowerCase(Locale.ROOT);
        if(v.startsWith("block ")){String item=identifier(v.substring(6));return item.isEmpty()?"":"block "+item;}
        if(v.startsWith("entity ")){String item=identifier(v.substring(7));return item.isEmpty()||item.equals("minecraft:player")?"":"entity "+item;}
        return safeItem(v.equals("not captured")?"":v);
    }
    private static List<String> inventory(String value){
        if(value==null||value.isBlank())return List.of();
        int semicolon=value.indexOf(';');
        if(semicolon<0)return List.of();
        String count=value.substring(0,semicolon).strip();
        if(!count.matches("[0-9]{1,3}/[0-9]{1,3} occupied slots"))return List.of();
        List<String> result=new ArrayList<>();
        for(String raw:value.substring(semicolon+1).split(",")){
            if(result.size()>=6)break;
            String item=safeItem(raw);
            if(!item.isEmpty()&&item.contains(":"))result.add(item);
        }
        return List.copyOf(result);
    }
    private static String armor(String value){
        Matcher m=Pattern.compile("\\(([0-9]{1,5}) armor points\\)$").matcher(value);
        return m.find()?m.group(1)+" armor points":"";
    }
    private static State state(String context){
        Map<String,String> fields=new HashMap<>();
        if(context!=null&&!context.isEmpty()){
            String source=bounded(context,MAX_CONTEXT);
            for(String line:source.split("\\R",60)){
                int split=line.indexOf(':');if(split<=0||split>25)continue;
                String key=line.substring(0,split).strip().toLowerCase(Locale.ROOT);
                if(Set.of("mode","health","hunger","food","location","coordinates","position","dimension","biome","time","weather","main hand","off hand","looking at","inventory","armor").contains(key)){
                    String v=line.substring(split+1).strip();
                    if(v.length()<=(key.equals("inventory")?1500:key.equals("armor")?400:200)&&!v.matches(".*[\\p{Cntrl}\\p{Cf}].*"))fields.putIfAbsent(key,v);
                }
            }
        }
        String health=fields.getOrDefault("health",""),hunger=fields.getOrDefault("hunger",fields.getOrDefault("food",""));
        Gauge hp=gauge(health),food=gauge(hunger);
        Position pos=position(fields.getOrDefault("location",fields.getOrDefault("coordinates",fields.getOrDefault("position",""))),false);
        String dim=identifier(fields.getOrDefault("dimension","")),biome=identifier(fields.getOrDefault("biome",""));
        String mode=known(fields.getOrDefault("mode",""),"survival","creative","adventure","spectator");
        String t=time(fields.getOrDefault("time",""),dim);
        String weather=known(fields.getOrDefault("weather",""),"clear","rain","raining","snow","snowing","thunder","thundering","thunderstorm","no weather","unavailable","dry here","dry");
        String main=safeItem(fields.getOrDefault("main hand","")),off=safeItem(fields.getOrDefault("off hand","")),look=looking(fields.getOrDefault("looking at",""));
        String armor=armor(fields.getOrDefault("armor",""));
        List<String> contents=inventory(fields.getOrDefault("inventory",""));
        boolean any=hp!=null||food!=null||pos!=null||!dim.isEmpty()||!biome.isEmpty()||!mode.isEmpty()||!t.isEmpty()||!weather.isEmpty()||!main.isEmpty()||!off.isEmpty()||!look.isEmpty()||!armor.isEmpty()||!contents.isEmpty();
        return new State(hp,food,pos,dim,biome,mode,t,weather,main,off,look,armor,contents,any);
    }
    private static String contextMissing(){return "No relevant live world context is available. Enable optional world context while in a world if you want an answer based on your actual player state.";}
    private static String status(State s){
        List<String> parts=new ArrayList<>();
        if(s.health()!=null)parts.add("Health "+s.health().label());
        if(s.hunger()!=null)parts.add("Hunger "+s.hunger().label());
        if(!s.mode().isEmpty())parts.add("mode "+s.mode());
        return parts.isEmpty()?"":String.join(", ",parts)+". ";
    }
    private static boolean lowHealth(State s){return s.health()!=null&&(s.health().ratio()>=0?s.health().ratio()<=0.4:s.health().value()<=8);}
    private static boolean lowFood(State s){return s.hunger()!=null&&(s.hunger().ratio()>=0?s.hunger().ratio()<=0.4:s.hunger().value()<=8);}
    private static String stateAnswer(State s){
        if(!s.any())return contextMissing()+" For now, prioritize shelter, food, tools and a safe route home.";
        String prefix=status(s);
        if(s.nonsurvival())return prefix+"Standard survival hunger and damage advice may not apply in this mode. I can explain coordinates or commands if you ask.";
        if(lowHealth(s)||lowFood(s))return prefix+"Prioritize safety: move out of danger, use cover, stop unnecessary sprinting, and eat suitable food if you have it. Natural regeneration depends on hunger and server rules. I cannot tell whether nearby threats are safe.";
        if(!s.time().isEmpty()&&has(s.time(),"night","dusk","sunset"))return prefix+"It's a dark-time period according to your context. Use a lit shelter and keep a safe exit if you're playing survival.";
        if(!s.weather().isEmpty()&&s.weather().contains("thunder"))return prefix+"Your context indicates thunder. Consider taking shelter and avoid risky travel.";
        return prefix+"Your current context doesn't establish a specific threat. Keep food and basic tools available, light your route, and save a waypoint before exploring. I can't see every nearby hazard.";
    }
    private static String environmentAnswer(State s){
        List<String> parts=new ArrayList<>();
        if(!s.biome().isEmpty())parts.add("Biome: "+s.biome());
        if(!s.dimension().isEmpty())parts.add("Dimension: "+s.dimension());
        if(!s.time().isEmpty())parts.add("Time: "+s.time());
        if(!s.weather().isEmpty())parts.add("World weather: "+s.weather());
        return parts.isEmpty()?contextMissing():String.join("\n",parts)+"\nThese are current client observations, not a weather or danger forecast.";
    }
    private static String equipmentAnswer(State s){
        List<String> parts=new ArrayList<>();
        if(!s.main().isEmpty())parts.add("Main hand: "+s.main());
        if(!s.off().isEmpty())parts.add("Off hand: "+s.off());
        if(!s.looking().isEmpty())parts.add("Looking at: "+s.looking());
        if(!s.armor().isEmpty())parts.add("Armor: "+s.armor());
        if(!s.inventory().isEmpty())parts.add("Some inventory items: "+String.join(", ",s.inventory()));
        return parts.isEmpty()?contextMissing():String.join("\n",parts)+"\nOnly the provided local observations are listed.";
    }
    private static String coordinateAnswer(String q,State s){
        String basic="X is east/west, Z is south/north, and Y is height. Save the coordinates and dimension as a note or waypoint before traveling.";
        int to=q.lastIndexOf(" to ");Position target=position(to>=0?q.substring(to+4):q,true);
        if(s.position()==null)return contextMissing()+" "+basic;
        String here="Current position: "+s.position().label()+(s.dimension().isEmpty()?"":" in "+s.dimension())+".";
        if(target==null)return here+" "+basic;
        Position p=s.position();double dx=target.x()-p.x(),dy=target.y()-p.y(),dz=target.z()-p.z();
        List<String> directions=new ArrayList<>();
        if(Math.abs(dx)>0.005)directions.add(number(Math.abs(dx))+" blocks "+(dx>0?"east":"west"));
        if(Math.abs(dz)>0.005)directions.add(number(Math.abs(dz))+" blocks "+(dz>0?"south":"north"));
        if(Math.abs(dy)>0.005)directions.add(number(Math.abs(dy))+" blocks "+(dy>0?"up":"down"));
        String movement=directions.isEmpty()?"You are already at the target coordinates.":"Target delta: "+String.join(", ",directions)+". Horizontal straight-line distance: about "+number(Math.round(Math.hypot(dx,dz)))+" blocks.";
        return here+" "+movement+" This assumes the same dimension; follow a safe route around terrain, lava and mobs.";
    }
    private static String beginner(State s){
        String risk=!s.nonsurvival()&&(lowHealth(s)||lowFood(s))?status(s)+"Get somewhere safe and eat first. ":"";
        return risk+"Gather logs, turn them into planks, craft a crafting table and wooden pickaxe, then upgrade to stone tools. Collect food and fuel, make torches, and build a well-lit shelter before night. Save your base coordinates. Explore only with food, light and a way back.";
    }
    private static String food(State s){
        String facts=status(s);
        if(s.nonsurvival())return facts+"Normal survival eating and hunger mechanics may not apply in this mode.";
        return facts+"Eat suitable food when hungry. In normal survival, enough hunger can support natural healing when enabled; starvation and healing settings vary. Cook raw meat where appropriate, keep food accessible, and retreat before fighting with low health.";
    }
    private static String explore(String q,State s){
        String risk=!s.nonsurvival()&&(lowHealth(s)||lowFood(s))?status(s)+"Recover before exploring. ":"";
        if(has(q,"diamond","diamonds"))return risk+"Diamonds are found deep underground in most modern Java worlds. Bring an iron pickaxe or better, torches, food and a water bucket. Deep caves and lava are dangerous; don't mine straight down. World generation can differ by server and version.";
        if(has(q,"iron"))return risk+"Use a stone pickaxe or better to mine ordinary iron ore. Smelt raw iron in a furnace with fuel. Explore caves or mountains cautiously, keep light and food handy, and mark the way back.";
        return risk+"Before mining or exploring, save your base coordinates. Bring food, torches, suitable pickaxes, blocks and a safe exit plan. Don't dig straight down or up; check lava and cave edges, and return before resources run out.";
    }
    private static String craft(String q){
        AssistantRecipes.Match recipe=AssistantRecipes.find(q,"");
        if(recipe!=null)return recipe.answer();
        return "I don't have that exact recipe in the built-in guide. Open the in-game recipe book at a crafting table and search for the item. It shows recipes available in your game; modded/server recipes can differ.";
    }
    private static List<Syntax> syntax(List<String> commands){
        if(commands==null||commands.isEmpty())return List.of();
        LinkedHashMap<String,Syntax> result=new LinkedHashMap<>();
        int read=0;
        for(String raw:commands){
            if(++read>MAX_COMMANDS)break;
            if(raw==null||raw.length()>180||raw.isBlank()||raw.matches(".*[\\p{Cntrl}\\p{Cf}].*")||raw.contains("\n")||raw.contains("\r"))continue;
            String value=raw.strip();Matcher match=COMMAND.matcher(value);
            if(!match.matches())continue;
            String root=match.group(1),args=match.group(2);
            if(args!=null){
                String[] tokens=args.split(" +");
                if(tokens.length>10||Arrays.stream(tokens).anyMatch(t->!ARG.matcher(t).matches()))continue;
                args=String.join(" ",tokens);
            }
            String usage="/"+root+(args==null?"":" "+args);
            result.putIfAbsent(usage,new Syntax(root,usage,args!=null));
        }
        return List.copyOf(result.values());
    }
    private static String base(String root){int i=root.lastIndexOf(':');return i<0?root:root.substring(i+1);}
    /** Explicit command questions bypass generative models. Never infer
     * permissions from survival/creative mode, a previous answer or web search. */
    static String verifiedCommands(String question,boolean gameEnabled,List<String> commands,boolean previousCommand){
        String q=clean(question,MAX_QUESTION).strip().toLowerCase(Locale.ROOT);
        if(q.isBlank())return "";
        String noUrls=q.replaceAll("https?://\\S+","");
        boolean slash=SLASH.matcher(noUrls).find();
        boolean words=word(q,"commands")||(word(q,"command")&&
                has(q,"what command","which command","command for","command to","command syntax","command list","the command","use a command","use this command","run a command","run this command"));
        if(q.contains("command block")&&!slash&&!word(q,"commands"))words=false;
        boolean follow=previousCommand&&(q.matches("^(?:and|what about|how about|can (?:i|we) use|how do (?:i|we) use) .+[?!.]*$")||q.matches("^(?:which ones|all of them|can i use those|are they allowed)[?!.]*$"));
        if(!slash&&!words&&!follow)return "";
        if(!gameEnabled)return "Game context is off. Turn on Game in Pocket Assistant, then ask again. I can only inspect commands advertised to the client on your current world or server. Survival/creative mode does not prove permission.";
        if(commands==null||commands.isEmpty())return "No advertised command information is available from your current world or server. Reconnect or check the in-game command list and ask again. I will not guess from your game mode or the previous server.";
        String answer=commandAnswer(follow&&!slash&&!words?"command "+q:noUrls,syntax(commands),state(""));
        return answer==null?"I could not identify a requested command. Open Commands to inspect the current client's advertised tree. Syntax does not prove permission.":answer;
    }
    private static String commandAnswer(String q,List<Syntax> available,State s){
        Matcher explicit=SLASH.matcher(q);
        String requested=explicit.find()?explicit.group(1):"";
        boolean intent=!requested.isEmpty()||has(q,"command","syntax","usage","execute","run /","admin command");
        boolean tp=has(q,"teleport","tpa");
        if(!intent&&!tp)return null;
        if(available.isEmpty()){
            return "No advertised command information is available. Enable optional world context to inspect the commands your client actually exposes. I won't guess syntax or execute commands."+(tp?" You can still navigate using coordinates or ask your server operator.":"");
        }
        Set<String> names=new LinkedHashSet<>();
        for(Syntax c:available)names.add(c.root());
        if(requested.isEmpty()&&has(q,"list commands","what commands","which commands","show commands","show me commands","available commands","commands can i","commands do i","commands i can","commands i have","command list")&&!has(q,"commands for","commands with","commands to","use to teleport","use to give","use to change","use to find"))return commandList(names);
        List<Syntax> matches=new ArrayList<>();
        if(!requested.isEmpty()){
            for(Syntax c:available)if(c.root().equals(requested))matches.add(c);
            if(matches.isEmpty())for(Syntax c:available)if(base(c.root()).equals(requested))matches.add(c);
            if(matches.isEmpty())return "The client did not advertise /"+requested+". The server may hide or restrict it. I can't supply verified syntax or run it.";
        }else{
            for(Syntax c:available)if(word(q,c.root())||word(q,base(c.root())))matches.add(c);
            if(matches.isEmpty()){
                for(Syntax c:available)if(c.arguments())for(String arg:c.usage().substring(c.root().length()+2).split(" ")){
                    String key=arg.replace("<","").replace(">","").replace("[","").replace("]","").toLowerCase(Locale.ROOT);
                    if(key.length()>=3&&word(q,key)){matches.add(c);break;}
                }
            }
            if(matches.isEmpty()){
                String[] aliases=tp?new String[]{"tp","teleport","tpa","tpaccept"}:
                    has(q,"home","set home")?new String[]{"home","sethome","spawn"}:
                    has(q,"weather","rain","clear sky")?new String[]{"weather"}:
                    has(q,"time","day","night")?new String[]{"time"}:
                    has(q,"game mode","gamemode","creative","survival")?new String[]{"gamemode"}:
                    has(q,"find biome","locate")?new String[]{"locate"}:
                    has(q,"items","give")?new String[]{"give"}:new String[0];
                for(String alias:aliases)for(Syntax c:available)if(base(c.root()).equals(alias))matches.add(c);
                if(matches.isEmpty()&&aliases.length>0)return "No matching command is advertised by your client. A server may limit access or use different plugins. I won't invent command syntax.";
            }
        }
        if(matches.isEmpty()){
            String shown=names.stream().limit(10).map(n->"/"+n).reduce((a,b)->a+", "+b).orElse("");
            return "Client advertises "+names.size()+" command name(s): "+shown+(names.size()>10?", ...":"")+". Ask about a specific command to inspect its advertised arguments. These are not proof of permission; I do not execute commands.";
        }
        String root=matches.getFirst().root();
        List<String> variants=new ArrayList<>();
        for(Syntax c:matches)if(c.arguments()&&variants.size()<5&&!variants.contains(c.usage()))variants.add(c.usage());
        if(variants.isEmpty())for(Syntax c:matches)if(variants.size()<5&&!variants.contains(c.usage()))variants.add(c.usage());
        boolean args=matches.stream().anyMatch(Syntax::arguments);
        String usage="Advertised "+(args?"syntax":"command name(s)") + ":\n"+String.join("\n",variants);
        if(!args)usage+="\nNo argument syntax was exposed.";
        String explanation=switch(base(root)){
            case "tp","teleport" -> "Teleports entities; the allowed targets and destinations depend on the server.";
            case "tpa","tpaccept" -> "This looks like a teleport-request plugin command. Its behavior is server-specific.";
            case "home","sethome","spawn" -> "This looks like a server-specific home/spawn command. Check its advertised arguments.";
            case "weather" -> "Changes world weather when the server permits it.";
            case "time" -> "Queries or changes world time, depending on the advertised branch and permissions.";
            case "give" -> "Gives items to a permitted target, if authorized.";
            case "locate" -> "Queries locations of supported world features when permitted.";
            case "gamemode" -> "Changes player game mode when permitted.";
            case "help" -> "Shows the help information made available by the server.";
            default -> "The exact behavior, especially for plugin commands, is server-specific.";
        };
        return usage+"\n"+explanation+" Replace placeholders only if they are advertised, and confirm server permission. I do not execute commands.";
    }
    private static String commandList(Set<String> names){
        StringBuilder list=new StringBuilder();
        int shown=0;for(String name:names){if(list.length()+name.length()+3>2400)break;if(shown++>0)list.append(", ");list.append('/').append(name);}
        return "Client advertises "+names.size()+" command name(s): "+list+(shown<names.size()?", ...":"")+". These are syntax advertised by your current connection, not proof of permission. Open Commands to browse the current tree or ask about a specific command. I do not execute commands.";
    }
    private static boolean word(String q,String s){
        return Pattern.compile("(?<![a-z0-9_.:-])"+Pattern.quote(s)+"(?![a-z0-9_.:-])").matcher(q).find();
    }
}



