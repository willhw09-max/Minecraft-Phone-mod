package dev.pocket;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import java.util.*;
import java.util.stream.Stream;

import static com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM;
import static com.mojang.blaze3d.platform.InputConstants.Type.MOUSE;

/** The phone and Controls share the very same KeyMapping objects. There is no secondary key file. */
final class PocketBindings implements KeybindsUI.Backend {
    private final Map<String,KeyMapping> actions=new LinkedHashMap<>();
    private final Map<KeyMapping,PocketActions.Action> owned=new IdentityHashMap<>();
    private final Map<String,InputConstants.Key> devices=new LinkedHashMap<>();
    private List<KeybindsUI.Key> layout=List.of();
    private Language language;
    private long nextLabels;
    private final Map<String,List<String>> presses=new LinkedHashMap<>();

    void register(String category){
        Stream.concat(ShortcutRouting.DEVICE.stream(),PocketActions.ALL.stream()).forEach(a->{
            int code=switch(a.id()){
                case "open" -> InputConstants.KEY_K;
                case "hold" -> InputConstants.KEY_J;
                default -> InputConstants.UNKNOWN.getValue();
            };
            if(actions.containsKey(a.id()))throw new IllegalArgumentException("Duplicate Pocket key "+a.id());
            KeyMapping mapping=KeyBindingHelper.registerKeyBinding(new KeyMapping("key.pocket."+a.id(),code,category));
            owned.put(mapping,a);
            actions.put(a.id(),mapping);
        });
    }
    KeyMapping get(String id){return actions.get(id);}
    private static String code(InputConstants.Key key){
        return key.equals(InputConstants.UNKNOWN)?"":key.getName();
    }
    private static String code(KeyMapping map){return map.isUnbound()?"":map.saveString();}
    private boolean offer(InputConstants.Key k){
        if(k.getValue()<0||k.equals(InputConstants.UNKNOWN))return false;
        String id=k.getName();
        if(k.getType()==KEYSYM){
            if(k.getValue()==InputConstants.KEY_ESCAPE)return false;
            // getOrCreate also accepts unsupported scancodes and fabricates numeric names.
            // Keep the real digit row, whose names also end in a number.
            int start="key.keyboard.".length();
            if(id.length()>start+1&&id.startsWith("key.keyboard.")&&Character.isDigit(id.charAt(start)))return false;
        }
        if(devices.putIfAbsent(id,k)==null)nextLabels=0;
        return true;
    }
    private static String keyLabel(InputConstants.Key key){
        String label=key.getDisplayName().getString().strip();
        if(!label.isEmpty()&&!label.startsWith("key.keyboard.")&&!label.startsWith("key.mouse."))return label;
        if(key.getType()==MOUSE)return "Mouse "+(key.getValue()+1);
        String words=key.getName().replace("key.keyboard.","").replace('.',' ');
        return words.isBlank()?"Key "+key.getValue():Character.toUpperCase(words.charAt(0))+words.substring(1);
    }
    private void range(int start,int end){for(int i=start;i<=end;i++)offer(KEYSYM.getOrCreate(i));}
    public List<KeybindsUI.Key> keys(){
        if(devices.isEmpty()){
            // GLFW uses sparse key codes. The first mouse button has index zero.
            for(int key:new int[]{32,39,44,45,46,47,59,61,91,92,93,96})offer(KEYSYM.getOrCreate(key));
            range(48,57);range(65,90);range(161,162); // GLFW world keys on international layouts
            range(257,269);range(280,284);range(290,314);
            range(320,336);range(340,348);
            for(int i=0;i<8;i++)offer(MOUSE.getOrCreate(i));
        }
        long now=System.nanoTime();
        if(nextLabels==0||now-nextLabels>=0||language!=Language.getInstance()){
            language=Language.getInstance();
            layout=devices.values().stream().map(k->new KeybindsUI.Key(k.getName(),keyLabel(k))).toList();
            nextLabels=now+500_000_000L;
        }
        return layout;
    }
    public List<KeybindsUI.Binding> bindings(){
        var rows=new ArrayList<KeybindsUI.Binding>();
        var options=Minecraft.getInstance().options;
        for(KeyMapping map:options.keyMappings){
            var action=owned.get(map);
            String key=code(map);
            if(action!=null)rows.add(new KeybindsUI.Binding(action.id(),action.group(),action.title(),key,code(map.getDefaultKey()),true));
            else if(!key.isEmpty()){
                String group=Component.translatable(map.getCategory()).getString();
                rows.add(new KeybindsUI.Binding(map.getName(),group,Component.translatable(map.getName()).getString(),
                        key,code(map.getDefaultKey()),false));
            }
        }
        // KeyboardHandler handles these outside the rebindable options in this version.
        rows.add(new KeybindsUI.Binding("minecraft.hud","Minecraft","Toggle HUD","key.keyboard.f1","key.keyboard.f1",false));
        rows.add(new KeybindsUI.Binding("minecraft.debug","Minecraft","Debug screen","key.keyboard.f3","key.keyboard.f3",false));
        return rows;
    }
    public boolean assign(String id,String key){
        Minecraft mc=Minecraft.getInstance();
        KeyMapping m=get(id);
        if(m==null||key==null||!mc.isSameThread())return false;
        if(devices.isEmpty())keys();
        InputConstants.Key target=key.isEmpty()?InputConstants.UNKNOWN:devices.get(key);
        if(target==null)return false;
        if(code(m).equals(key))return true;
        InputConstants.Key prior=InputConstants.getKey(m.saveString());
        try{
            m.setDown(false);
            while(m.consumeClick()){}
            m.setKey(target);
            KeyMapping.resetMapping();
            mc.options.save();
            return code(m).equals(key);
        }catch(RuntimeException ex){
            m.setKey(prior);
            KeyMapping.resetMapping();
            return false;
        }
    }
    String physical(int key,int scan){
        if(key==InputConstants.KEY_ESCAPE)return "";
        var k=InputConstants.getKey(key,scan);
        if(devices.isEmpty())keys();
        return offer(k)?code(k):"key.keyboard.unknown";
    }
    String hint(String id,String label){
        var key=get(id);
        return key==null||key.isUnbound()?"":key.getTranslatedKeyMessage().getString()+" "+label;
    }
    String incomingHint(){
        String text=Stream.of(hint("open","Open"),hint("answer","Answer"),hint("reject","Decline"))
                .filter(s->!s.isBlank()).collect(java.util.stream.Collectors.joining("   "));
        return text.isBlank()?"Open Pocket to answer":text;
    }
    /** Drain even outside gameplay so a key pressed inside a menu cannot be replayed later. */
    void poll(boolean gameplay){
        presses.clear();
        for(var item:actions.entrySet()){
            KeyMapping map=item.getValue();
            if(!map.consumeClick())continue;
            while(map.consumeClick()){}
            if(gameplay&&!map.isUnbound())presses.computeIfAbsent(map.saveString(),k->new ArrayList<>());
        }
        // Vanilla 1.20.1 can route a shared key to only one mapping. Resolve
        // every Pocket action on the actual key so app-specific bindings can share it.
        if(gameplay&&!presses.isEmpty())for(var entry:actions.entrySet()){
            var ids=presses.get(code(entry.getValue()));
            if(ids!=null)ids.add(entry.getKey());
        }
        if(gameplay)for(var group:presses.values()){
            if(PocketClient.focusing())break;
            PocketClient.shortcut(group);
        }
    }
    List<String> matching(java.util.function.Predicate<KeyMapping> test){
        List<String> ids=new ArrayList<>();
        actions.forEach((id,k)->{if(!k.isUnbound()&&test.test(k))ids.add(id);});
        return ids;
    }
}
