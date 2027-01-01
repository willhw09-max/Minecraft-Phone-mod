import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.loader.api.FabricLoader;
import java.util.*;

/** Transform only. Never starts Minecraft, opens a window or connects to a server. */
public final class PortProbe {
    public static void main(String[] args)throws Exception{
        if(!java.awt.GraphicsEnvironment.isHeadless())throw new IllegalStateException("Headless mode required");
        ClassLoader target=new Knot(EnvType.CLIENT).init(new String[]{"--demo","--gameDir",".","--assetsDir","assets","--username","PocketDemo","--version","1.21.11","--accessToken","0"});
        var fabric=FabricLoader.getInstance();
        for(String id:List.of("minecraft","fabricloader","fabric-api","pocket")){
            var v=fabric.getModContainer(id).orElseThrow().getMetadata().getVersion().getFriendlyString();
            System.out.println("PROBE "+id+" "+v);
            if(id.equals("pocket")&&!v.equals("1.11.4-allowance.2"))throw new AssertionError(v);
            if(id.equals("minecraft")&&!v.equals("1.21.11"))throw new AssertionError(v);
        }
        for(String mapping:args){
            String[] parts=mapping.split("=");
            Class<?> type=Class.forName(parts[0],false,target);
            for(String handler:parts[1].split(",")){
                if(Arrays.stream(type.getDeclaredMethods()).noneMatch(m->m.getName().contains("pocket$"+handler)))throw new AssertionError(mapping);
                System.out.println("PROBE Verified "+parts[0]+" pocket$"+handler);
            }
        }
        for(String n:List.of("PocketClient","PocketClient$PhoneScreen","Phone","Panel","Panel$Quad","FrameReader","CameraRig","LiveView","CameraUI","SelfieGeometry","HeldArm","GripSkin","CallLens","WorldBuffer","ShaderGuard","CallCapture","CallUI","KeybindsUI","PocketBindings","ContactNames","UserGuide","Comms","PhotoEditor","VideoRecorder")){
            Class.forName("dev.pocket."+n,false,target).getDeclaredMethods();
        }
        var initializer=Class.forName("net.fabricmc.api.ClientModInitializer",false,target);
        var entrypoint=fabric.getEntrypointContainers("client",initializer).stream()
            .filter(e->e.getProvider().getMetadata().getId().equals("pocket")).findFirst().orElseThrow().getEntrypoint();
        if(!entrypoint.getClass().getName().equals("dev.pocket.PocketClient"))throw new AssertionError("Wrong client entrypoint");
        for(String item:List.of("art/phone.png","art/facetime.png","items/handset_0.json","items/handset_1.json","items/handset_2.json","items/handset_3.json","items/handset_4.json","items/handset_5.json","lang/en_us.json","assistant/vanilla-recipes-1.21.11.tsv"))
            if(target.getResource("assets/pocket/"+item)==null)throw new AssertionError(item);
        System.out.println("PROBE PASS");
    }
}