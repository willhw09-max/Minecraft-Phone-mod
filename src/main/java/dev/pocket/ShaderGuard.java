package dev.pocket;

import net.fabricmc.loader.api.FabricLoader;
import java.lang.reflect.Method;

/** Optional Iris API: do not assume an installed Iris mod means a shader pack is active.
 * The borrowed renderer cannot preserve active shader temporal state or its live-camera hand
 * pass. If its status is unavailable, fail closed rather than change graphics settings.
 */
final class ShaderGuard {
    private static Method instance,inUse;
    private ShaderGuard(){}
    static boolean selfieAvailable(){
        try{
            if(!FabricLoader.getInstance().isModLoaded("iris"))return true;
            if(instance==null||inUse==null){
                Class<?> api=Class.forName("net.irisshaders.iris.api.v0.IrisApi",false,
                        ShaderGuard.class.getClassLoader());
                instance=api.getMethod("getInstance");
                inUse=api.getMethod("isShaderPackInUse");
            }
            Object current=instance.invoke(null);
            return Boolean.FALSE.equals(inUse.invoke(current));
        }catch(ReflectiveOperationException|RuntimeException|LinkageError unsupported){
            return false;
        }
    }
}
