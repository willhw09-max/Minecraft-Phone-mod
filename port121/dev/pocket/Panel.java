package dev.pocket;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.textures.FilterMode;
import java.awt.image.*;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

final class Panel {
    private final String id;
    private DynamicTexture texture;
    private TextureSetup setup;
    private int[] previousArgb,row;
    private boolean partial=true;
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
    boolean live(){
        try{return texture!=null&&texture.getPixels()!=null&&texture.getPixels().getPointer()!=0&&!texture.getTextureView().isClosed();}catch(IllegalStateException released){return false;}
    }
    void upload(Minecraft mc,BufferedImage b){
        int width=b.getWidth(),height=b.getHeight();
        boolean fresh=!live()||texture.getPixels().getWidth()!=width||texture.getPixels().getHeight()!=height;
        if(fresh){
            texture=new DynamicTexture("Pocket "+id,width,height,false);
            mc.getTextureManager().register(Identifier.fromNamespaceAndPath("pocket",id),texture);
            previousArgb=new int[width*height];row=new int[width];partial=true;
            setup=TextureSetup.singleTexture(texture.getTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        }
        int[] raw=((DataBufferInt)b.getRaster().getDataBuffer()).getData();
        Rows rows=dirtyRows(raw,previousArgb,width,fresh);
        if(rows.count()>0){
            var bytes=org.lwjgl.system.MemoryUtil.memByteBuffer(texture.getPixels().getPointer(),width*height*4).order(ByteOrder.LITTLE_ENDIAN);
            var pixels=bytes.asIntBuffer();pixels.position(rows.start()*width);
            for(int y=rows.start();y<rows.end();y++){
                int index=y*width;
                for(int x=0;x<width;x++)row[x]=abgr(raw[index+x]);
                pixels.put(row);
            }
            // Every unchanged row stays in our persistent NativeImage. Upload only a
            // compact changed row band when possible; broad changes use vanilla upload.
            if(partial&&!fresh&&rows.count()*3<height*2){
                try{
                    bytes.position(rows.start()*width*4).limit(rows.end()*width*4);
                    RenderSystem.getDevice().createCommandEncoder().writeToTexture(texture.getTexture(),bytes.slice(),com.mojang.blaze3d.platform.NativeImage.Format.RGBA,
                            0,0,0,rows.start(),width,rows.count());
                }catch(RuntimeException|LinkageError unsupported){
                    partial=false;texture.upload();
                }
            }else texture.upload();
            System.arraycopy(raw,rows.start()*width,previousArgb,rows.start()*width,rows.count()*width);
        }
        // A no-change render still establishes that hit boxes and this panel are current.
        changed=System.nanoTime();
    }
    void show(Minecraft mc,Pose p){
        if(!live()){changed=0;return;}
        if(setup==null)setup=TextureSetup.singleTexture(texture.getTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        showTexture(mc,p,setup,0,0,1,1);
    }
    static void showTexture(Minecraft mc,Pose p,TextureSetup setup,float u0,float v0,float u1,float v1){
        int x=(int)Math.floor(Math.min(Math.min(p.ax(),p.dx()),Math.min(p.bx(),p.cx()))),y=(int)Math.floor(Math.min(Math.min(p.ay(),p.dy()),Math.min(p.by(),p.cy())));
        int w=(int)Math.ceil(Math.max(Math.max(p.bx(),p.cx()),Math.max(p.ax(),p.dx())))-x,h=(int)Math.ceil(Math.max(Math.max(p.cy(),p.dy()),Math.max(p.ay(),p.by())))-y;
        var gui=((dev.pocket.mixin.HudMixin)(Object)mc.gameRenderer).pocket$gui();
        gui.nextStratum();
        gui.submitGuiElement(new Quad(p,setup,new ScreenRectangle(x,y,w,h),u0,v0,u1,v1));
    }
    /** Bilinear-to-triangle mapping error falls by n squared. Affine quads need one patch. */
    static int segments(Pose p){
        double warp=Math.hypot(p.ax()-p.bx()+p.cx()-p.dx(),p.ay()-p.by()+p.cy()-p.dy());
        return Math.clamp((int)Math.ceil(Math.sqrt(warp/1.0)),1,10);
    }
    record Quad(Pose p,TextureSetup textureSetup,ScreenRectangle bounds,float u0,float v0,float u1,float v1) implements GuiElementRenderState {
        public RenderPipeline pipeline(){return RenderPipelines.GUI_TEXTURED;}
        public ScreenRectangle scissorArea(){return null;}
        public void buildVertices(VertexConsumer out){
            Matrix3x2f pose=new Matrix3x2f();
            int n=segments(p);
            for(int j=0;j<n;j++)for(int i=0;i<n;i++){
                float l=i/(float)n,r=(i+1)/(float)n,t=j/(float)n,b=(j+1)/(float)n;
                vertex(out,pose,l,t);vertex(out,pose,l,b);vertex(out,pose,r,b);vertex(out,pose,r,t);
            }
        }
        void vertex(VertexConsumer out,Matrix3x2f matrix,float u,float v){
            out.addVertexWith2DPose(matrix,p.x(u,v),p.y(u,v)).setUv(u0+(u1-u0)*u,v0+(v1-v0)*v).setColor(-1);
        }
    }
}

