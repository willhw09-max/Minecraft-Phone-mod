package dev.pocket;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import java.awt.image.*;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

final class Panel {
    private final String id;
    private DynamicTexture texture;
    private int[] previousArgb,row;
    long changed;
    Panel(String id){this.id=id;}
    /** Contiguous dirty row band; start/end are logical texture rows, end exclusive. */
    record Rows(int start,int end){int count(){return end-start;}}
    static Rows dirtyRows(int[] raw,int[] previous,int width,boolean fresh){
        int h=raw.length/width;
        if(fresh||previous==null||previous.length!=raw.length)return new Rows(0,h);
        int first=Arrays.mismatch(raw,previous);
        if(first<0)return new Rows(0,0);
        int start=first/width,end=h;
        // SIMD-friendly comparisons skip unchanged trailing rows without touching GPU memory.
        while(end>start+1&&Arrays.equals(raw,(end-1)*width,end*width,previous,(end-1)*width,end*width))end--;
        return new Rows(start,end);
    }
    static int abgr(int c){return (c&0xff00ff00)|((c>>>16)&255)|((c&255)<<16);}
    private long address(){return ((dev.pocket.mixin.HudMixin)(Object)texture.getPixels()).pocket$pixels();}
    boolean live(){return texture!=null&&texture.getPixels()!=null&&address()!=0;}
    void upload(Minecraft mc,BufferedImage b){
        int width=b.getWidth(),height=b.getHeight();
        boolean fresh=!live()||texture.getPixels().getWidth()!=width||texture.getPixels().getHeight()!=height;
        if(fresh){
            texture=new DynamicTexture(width,height,false);
            mc.getTextureManager().register(new ResourceLocation("pocket",id),texture);
            previousArgb=new int[width*height];row=new int[width];
        }
        int[] raw=((DataBufferInt)b.getRaster().getDataBuffer()).getData();
        Rows rows=dirtyRows(raw,previousArgb,width,fresh);
        if(rows.count()>0){
            var bytes=org.lwjgl.system.MemoryUtil.memByteBuffer(address(),width*height*4).order(ByteOrder.LITTLE_ENDIAN);
            var pixels=bytes.asIntBuffer();pixels.position(rows.start()*width);
            for(int y=rows.start();y<rows.end();y++){
                int index=y*width;
                for(int x=0;x<width;x++)row[x]=abgr(raw[index+x]);
                pixels.put(row);
            }
            texture.bind();
            texture.getPixels().upload(0,0,rows.start(),0,rows.start(),width,rows.count(),true,true,false,false);
            System.arraycopy(raw,rows.start()*width,previousArgb,rows.start()*width,rows.count()*width);
        }
        changed=System.nanoTime();
    }
    void show(Minecraft mc,Pose p){
        if(!live()){changed=0;return;}
        showTexture(mc,p,texture.getId(),0,0,1,1);
    }
    static void showTexture(Minecraft mc,Pose p,int texture,float u0,float v0,float u1,float v1){
        var old=RenderSystem.getShader();
        int oldTexture=RenderSystem.getShaderTexture(0);
        boolean blend=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
        boolean depth=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
        float[] color=RenderSystem.getShaderColor().clone();
        try{
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();RenderSystem.disableDepthTest();
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0,texture);
            var out=Tesselator.getInstance().getBuilder();
            out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
            int n=segments(p);
            for(int j=0;j<n;j++)for(int i=0;i<n;i++){
                float l=i/(float)n,r=(i+1)/(float)n,t=j/(float)n,b=(j+1)/(float)n;
                float a=u0+(u1-u0)*l,c=u0+(u1-u0)*r,d=v0+(v1-v0)*t,e=v0+(v1-v0)*b;
                out.vertex(p.x(l,t),p.y(l,t),0).uv(a,d).endVertex();
                out.vertex(p.x(l,b),p.y(l,b),0).uv(a,e).endVertex();
                out.vertex(p.x(r,b),p.y(r,b),0).uv(c,e).endVertex();
                out.vertex(p.x(r,t),p.y(r,t),0).uv(c,d).endVertex();
            }
            BufferUploader.drawWithShader(out.end());
        }finally{
            RenderSystem.setShaderColor(color[0],color[1],color[2],color[3]);
            RenderSystem.setShaderTexture(0,oldTexture);
            RenderSystem.setShader(()->old);
            if(!blend)RenderSystem.disableBlend();
            if(depth)RenderSystem.enableDepthTest();
        }
    }
    /** Bilinear-to-triangle mapping error falls by n squared. Affine quads need one patch. */
    static int segments(Pose p){
        double warp=Math.hypot(p.ax()-p.bx()+p.cx()-p.dx(),p.ay()-p.by()+p.cy()-p.dy());
        return Math.clamp((int)Math.ceil(Math.sqrt(warp/1.0)),1,10);
    }
}
