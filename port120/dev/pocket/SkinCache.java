package dev.pocket;

import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.function.IntBinaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** Copy only an already rendered skin face. Never contacts a skin service or the relay. */
public final class SkinCache {
    private record Head(Object textureId,BufferedImage face){}
    private static final LinkedHashMap<String,Head> heads=new LinkedHashMap<>();
    private static Object connection;
    private SkinCache(){}
    static void update(Minecraft mc){
        Object next=mc.level==null?null:mc.getConnection();
        if(next!=connection){heads.clear();connection=next;}
    }
    static BufferedImage face(String name){
        var h=heads.get(name);return h==null?null:h.face;
    }
    static BufferedImage crop(int scale,IntBinaryOperator pixel){
        int size=8*scale;
        var out=Display.canvas(size,size);
        for(int y=0;y<size;y++)for(int x=0;x<size;x++){
            int color=pixel.applyAsInt(size+x,size+y);
            int hat=pixel.applyAsInt(size*5+x,size+y);
            out.setRGB(x,y,(hat>>>24)>=128?hat:color);
        }
        return out;
    }
    public static void observe(String name,ResourceLocation skin){
        if(connection==null||skin==null||name==null)return;
        try{
            var id=skin;
            var old=heads.get(name);
            if(old!=null&&id.equals(old.textureId))return;
            var texture=Minecraft.getInstance().getTextureManager().getTexture(id);
            BufferedImage face=null;
            if(texture instanceof DynamicTexture dynamic){
                var pixels=dynamic.getPixels();
                if(pixels==null)return;
                int size=pixels.getWidth();
                if(size>=64&&size<=512&&size%64==0&&pixels.getHeight()>=size/4)
                    face=crop(size/64,(x,y)->Panel.abgr(pixels.getPixelRGBA(x,y)));
            }
            heads.put(name,new Head(id,face));
            if(heads.size()>256)heads.pollFirstEntry();
        }catch(RuntimeException | LinkageError unavailable){heads.remove(name);}
    }
}