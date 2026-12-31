import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.awt.image.*;

public class InteropRun {
    private static final class Peer implements AutoCloseable{
        final URLClassLoader loader;
        final BiFunction<String,Object,Object> endpoint;
        @SuppressWarnings("unchecked")
        Peer(String name,String digits,String adapter,String classes)throws Exception{
            var urls=new URL[]{Path.of(adapter).toUri().toURL(),Path.of(classes).toUri().toURL()};
            loader=new URLClassLoader(urls,ClassLoader.getPlatformClassLoader());
            endpoint=(BiFunction<String,Object,Object>)Class.forName("dev.pocket.InteropEnd",true,loader)
                .getConstructor(String.class,String.class).newInstance(name,digits);
        }
        Object get(String op){return endpoint.apply(op,null);}
        boolean on(String op){return Boolean.TRUE.equals(get(op));}
        BufferedImage view(){return (BufferedImage)get("view");}
        void deliver(Peer target){target.endpoint.apply("push",get("pull"));}
        public void close()throws Exception{try{get("close");}finally{loader.close();}}
    }
    static void until(Peer a,Peer b,BooleanSupplier ready,String message)throws Exception{
        for(int i=0;i<300;i++){
            a.deliver(b);b.deliver(a);
            if(ready.getAsBoolean())return;
            Thread.sleep(10);
        }
        throw new AssertionError(message);
    }
    static void call(Peer a,Peer b)throws Exception{
        a.get("call");
        until(a,b,()->b.on("ring"),"ring");
        b.get("answer");
        until(a,b,()->a.on("active")&&b.on("active"),"answer");
        until(a,b,()->a.get("edge").equals(1920)&&b.get("edge").equals(1920),"HD negotiation");
        a.get("show");b.get("show");
        a.endpoint.apply("frame",new BufferedImage(1920,1080,BufferedImage.TYPE_INT_RGB));
        b.endpoint.apply("frame",new BufferedImage(1080,1920,BufferedImage.TYPE_INT_ARGB));
        until(a,b,()->a.view()!=null&&b.view()!=null,"delivery");
        if(a.view().getWidth()!=1080||a.view().getHeight()!=1920||b.view().getWidth()!=1920||b.view().getHeight()!=1080)
            throw new AssertionError("wrong size");
        a.get("stop");b.get("stop");until(a,b,()->a.view()==null&&b.view()==null,"stop");
        if(!a.on("active")||!b.on("active"))throw new AssertionError("stop ended call");
        a.get("hang");until(a,b,()->!a.on("active")&&!b.on("active"),"hang");
    }
    public static void main(String[] args)throws Exception{
        try(Peer old=new Peer("Alex","1111111",args[0],args[1]);Peer modern=new Peer("Steve","2222222",args[0],args[2])){
            old.endpoint.apply("meet",modern.get("id"));modern.endpoint.apply("meet",old.get("id"));
            until(old,modern,()->!old.get("code").equals("")&&!modern.get("code").equals(""),"peer codes");
            if(!old.get("code").equals(modern.get("code")))throw new AssertionError("different codes");
            if(!Boolean.TRUE.equals(old.endpoint.apply("verify",modern.get("code")))||
                    !Boolean.TRUE.equals(modern.endpoint.apply("verify",old.get("code"))))throw new AssertionError("verify");
            for(int i=0;i<20;i++){old.deliver(modern);modern.deliver(old);}
            call(old,modern);call(modern,old);
            System.out.println("PASS "+args[1]+" and "+args[2]+" both directions, authenticated test packets, 1920x1080 and 1080x1920, Stop and End.");
        }
    }
}
