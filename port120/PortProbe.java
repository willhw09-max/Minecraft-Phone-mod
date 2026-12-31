import net.fabricmc.api.EnvType;
import net.fabricmc.loader.impl.launch.knot.Knot;
import net.fabricmc.loader.api.FabricLoader;
import java.util.*;

/** Transform only. Never starts Minecraft, opens a window or connects to a server. */
public final class PortProbe {
    // The optional key test needs LWJGL's native libraries, but no Minecraft
    // window, player or profile. Fabric registration itself requires live game options.
    static void controls(Object entrypoint)throws Exception{
        var field=entrypoint.getClass().getDeclaredField("bindings");
        field.setAccessible(true);
        Object backend=field.get(null);
        Class<?> klass=backend.getClass();
        var physical=klass.getDeclaredMethod("physical",int.class,int.class);physical.setAccessible(true);
        if(!"key.keyboard.a".equals(physical.invoke(backend,65,0))||!"".equals(physical.invoke(backend,256,0)))
            throw new AssertionError("Keyboard capture mismatch");
        var devices=klass.getDeclaredField("devices");devices.setAccessible(true);
        Set<?> keys=((Map<?,?>)devices.get(backend)).keySet();
        if(!keys.containsAll(List.of("key.mouse.left","key.mouse.right","key.mouse.middle","key.mouse.4",
            "key.mouse.5","key.mouse.6","key.mouse.7","key.mouse.8","key.keyboard.keypad.1",
            "key.keyboard.0","key.keyboard.f12","key.keyboard.f25","key.keyboard.world.1","key.keyboard.world.2"))
            ||keys.contains("key.keyboard.escape")||keys.contains("key.keyboard.unknown"))throw new AssertionError(keys);
        System.out.println("PROBE Keyboard lookup PASS "+keys.size()+" keyboard and mouse keys");
    }
    public static void main(String[] args)throws Exception{
        if(!java.awt.GraphicsEnvironment.isHeadless())throw new IllegalStateException("Headless mode required");
        ClassLoader target=new Knot(EnvType.CLIENT).init(new String[]{"--demo","--gameDir",".","--assetsDir","assets","--username","PocketDemo","--version","1.20.1","--accessToken","0"});
        var fabric=FabricLoader.getInstance();
        for(String id:List.of("minecraft","fabricloader","fabric-api","pocket")){
            var v=fabric.getModContainer(id).orElseThrow().getMetadata().getVersion().getFriendlyString();
            System.out.println("PROBE "+id+" "+v);
            if(id.equals("minecraft")&&!v.equals("1.20.1"))throw new AssertionError(v);
        }
        for(String mapping:args){
            String[] parts=mapping.split("=");
            Class<?> type=Class.forName(parts[0],false,target);
            for(String handler:parts[1].split(",")){
                if(Arrays.stream(type.getDeclaredMethods()).noneMatch(m->m.getName().contains("pocket$"+handler)))throw new AssertionError(mapping);
                System.out.println("PROBE Verified "+parts[0]+" pocket$"+handler);
            }
        }
        for(String n:List.of("PocketClient","PocketClient$PhoneScreen","Phone","Panel","FrameReader","CameraRig","LiveView","CallLens","HeldArm","PocketBindings","PocketActions","KeybindsUI","CallCapture","CameraUI","SelfieGeometry","Comms","PhotoEditor","VideoRecorder")){
            Class.forName("dev.pocket."+n,false,target).getDeclaredMethods();
        }
        var initializer=Class.forName("net.fabricmc.api.ClientModInitializer",false,target);
        var entrypoint=fabric.getEntrypointContainers("client",initializer).stream()
            .filter(e->e.getProvider().getMetadata().getId().equals("pocket")).findFirst().orElseThrow().getEntrypoint();
        if(!entrypoint.getClass().getName().equals("dev.pocket.PocketClient"))throw new AssertionError("Wrong client entrypoint");
        if(Boolean.getBoolean("pocket.probe.controls"))controls(entrypoint);
        for(String item:List.of("art/phone.png","items/handset_0.json","lang/en_us.json"))
            if(target.getResource("assets/pocket/"+item)==null)throw new AssertionError(item);
        System.out.println("PROBE PASS");
    }
}
