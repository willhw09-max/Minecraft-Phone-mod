package dev.pocket;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.LevelResource;

/** Reads only the current client's already-loaded chunks; never requests chunks or server positions. */
final class MapsWorld {
    static String digest(String world){
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(world.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    static String scope(Minecraft mc,ClientLevel level){
        String world;
        if(mc.getSingleplayerServer()!=null)world="local:"+mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        else if(mc.getCurrentServer()!=null)world="server:"+mc.getCurrentServer().ip;
        // LAN / temporary worlds without an identifiable server are session-scoped.
        else world="session:"+System.identityHashCode(level);
        return digest(world+"|"+level.dimension().identifier());
    }
    static void update(Minecraft mc,MapsUI ui){
        ClientLevel level=mc.level;
        if(level==null||mc.player==null){ui.suspend();return;}
        long now=System.nanoTime();
        try{
            double x=mc.player.getX(),y=mc.player.getY(),z=mc.player.getZ();
            String world=scope(mc,level);
            int step=ui.step(),west=MapsUI.floor(x)-MapsUI.CELLS*step/2,north=MapsUI.floor(z)-MapsUI.CELLS*step/2;
            MapsUI.Snapshot last=ui.view;
            boolean reuse=last!=null&&now<ui.nextUpdate&&last.worldKey().equals(world)&&last.step()==step&&
                    Math.abs(west-last.west())<MapsUI.CELLS*step/4&&Math.abs(north-last.north())<MapsUI.CELLS*step/4;
            BufferedImage surface;
            if(reuse){surface=last.surface();west=last.west();north=last.north();}
            else{
            ui.nextUpdate=now+500_000_000L;
            surface=new BufferedImage(MapsUI.CELLS,MapsUI.CELLS,BufferedImage.TYPE_INT_RGB);
            BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
            for(int row=0;row<MapsUI.CELLS;row++)for(int col=0;col<MapsUI.CELLS;col++){
                int bx=west+col*step+step/2,bz=north+row*step+step/2;
                // create=false strictly prevents loading missing chunks.
                LevelChunk chunk=level.getChunkSource().getChunk(bx>>4,bz>>4,ChunkStatus.FULL,false);
                int color=0xaaa9a2;
                if(chunk!=null&&chunk.hasPrimedHeightmap(Heightmap.Types.WORLD_SURFACE)){
                    int by=chunk.getHeight(Heightmap.Types.WORLD_SURFACE,bx&15,bz&15);
                    if(by>=chunk.getMinY()){
                        pos.set(bx,by,bz);
                        MapColor map=chunk.getBlockState(pos).getMapColor(level,pos);
                        if(map!=MapColor.NONE)color=map.col;
                    }
                }else if((row+col)%2==0)color=0xb7b7ad;
                surface.setRGB(col,row,color);
            }
            }
            ArrayList<MapsUI.Player> players=new ArrayList<>();
            for(var other:level.players()){
                if(other==mc.player||other.isInvisibleTo(mc.player)||other.isSpectator())continue;
                if(other.getX()<west||other.getZ()<north||other.getX()>=west+MapsUI.CELLS*step||other.getZ()>=north+MapsUI.CELLS*step)continue;
                players.add(new MapsUI.Player(other.getName().getString(),other.getX(),other.getZ()));
            }
            String dim=level.dimension().identifier().getPath().replace('_',' ');
            ui.set(new MapsUI.Snapshot(world,dim,x,y,z,mc.player.getYRot(),west,north,step,surface,java.util.List.copyOf(players)));
        }catch(RuntimeException e){
            // A dimension/chunk transition can invalidate data during a tick. Retry normally.
            ui.view=null;
        }
    }
}



