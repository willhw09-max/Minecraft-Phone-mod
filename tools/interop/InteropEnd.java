package dev.pocket;

import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.*;
import java.nio.*;
import java.nio.charset.*;
import dev.pocket.Wire.P;

/** One disposable peer per isolated class loader, compiled against the current API. */
public final class InteropEnd implements BiFunction<String,Object,Object>{
    final CloudMediaTest.End e;
    final Comms c;
    String peer,session;
    public InteropEnd(String name,String digits)throws Exception{
        c=new Comms(name);
        e=new CloudMediaTest.End(c,digits);
    }
    public Object apply(String command,Object data){
        try{
            switch(command){
                case "id":return new String[]{e.number,e.identity.pin(),e.session};
                case "meet":{
                    String[] other=(String[])data;
                    peer=other[0];session=other[2];
                    e.directory("CONTACT",peer,peer.substring(1));
                    e.directory("PEER",peer,other[1]+session);
                    return null;
                }
                case "push":{
                    for(byte[] b:(byte[][])data){
                        if(!new String(b,0,24,StandardCharsets.US_ASCII).equals(peer+session))throw new AssertionError("Bad sender");
                        e.in.add(b);
                    }
                    return null;
                }
                case "pull":{
                    if(!e.in.isEmpty()){
                        P stop=new P("SENTINEL","","");
                        e.in.add(stop);
                        for(P p;(p=e.cloud.read())!=stop;)e.receive.invoke(c,e.generation,p);
                    }
                    var batch=new ArrayList<byte[]>();
                    for(Object flight;(flight=e.out.poll())!=null;){
                        var buf=((ByteBuffer)CloudMediaTest.field(flight,"data")).duplicate();
                        byte[] b=new byte[buf.remaining()];buf.get(b);
                        if(b.length>106520||b.length<=24||!new String(b,0,24,StandardCharsets.US_ASCII).equals(peer+session))
                            throw new AssertionError("Bad envelope");
                        System.arraycopy((e.number+e.session).getBytes(StandardCharsets.US_ASCII),0,b,0,24);
                        batch.add(b);
                    }
                    return batch.toArray(byte[][]::new);
                }
                case "code":return c.safetyCode(peer);
                case "verify":return c.verifyPeer(peer,(String)data);
                case "call":c.call(peer,true);return null;
                case "ring":return c.incoming;
                case "answer":c.answer(true);return null;
                case "active":return c.active;
                case "show":c.camera(true);return null;
                case "stop":c.camera(false);return null;
                case "frame":c.frame((BufferedImage)data);return null;
                case "view":return c.frames.get(peer);
                case "hang":c.hangup();return null;
                case "edge":return c.getClass().getDeclaredMethod("cameraMaxEdge").invoke(c);
                case "close":c.close();return null;
                default:throw new IllegalArgumentException(command);
            }
        }catch(Exception ex){throw new RuntimeException(ex);}
    }
}
