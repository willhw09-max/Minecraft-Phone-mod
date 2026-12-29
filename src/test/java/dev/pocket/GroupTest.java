package dev.pocket;

import java.awt.image.BufferedImage;
import java.net.InetAddress;
import java.nio.file.*;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class GroupTest {
    private static int checks;
    private static void check(boolean b,String message){
        if(!b)throw new AssertionError(message);checks++;
    }
    private static void until(BooleanSupplier ok,String reason)throws Exception{
        long until=System.nanoTime()+5_000_000_000L;
        while(!ok.getAsBoolean()&&System.nanoTime()<until)Thread.sleep(10);
        check(ok.getAsBoolean(),reason);
    }
    private static void draw(Phone p){
        p.transition=p.wake=p.noticeStart=p.noteUntil=0;
        p.render();
    }
    private static void tap(Phone p,int x,int y){draw(p);p.click(x,y,0);p.release(x,y);}
    public static void main(String[] args)throws Exception{
        Path base=Files.createTempDirectory(Path.of("build"),"calls-");
        String[] users={"Alex","Ben","Cara","Dean","Eve","Fred"};
        String[] tokens=new String[users.length];
        for(int i=0;i<users.length;i++)tokens[i]=Relay.provision(base,users[i]);
        try(var server=new Relay(base,InetAddress.getByName("127.0.0.1"),0,null);
            var p=new Phone(base.resolve("ui"),users[0]);var b=new Comms(users[1]);var c=new Comms(users[2]);
            var d=new Comms(users[3]);var e=new Comms(users[4]);var f=new Comms(users[5])){
            Thread.startVirtualThread(server::run);
            Comms a=p.net;
            var all=List.of(a,b,c,d,e,f);
            for(int i=0;i<all.size();i++)all.get(i).connect("127.0.0.1",server.port(),tokens[i]);
            until(()->all.stream().allMatch(k->k.online),"connected");
            for(Comms other:all.subList(1,6)){
                a.request(other.me);
                until(()->other.requests.contains(a.me),"request");
                other.accept(a.me);
            }
            until(()->a.contacts.size()==5&&a.present.size()==5,"contacts online");
            p.home();p.openAs("Contact",b.me);p.ring=2;
            tap(p,140,528);
            check(ContactStyle.ring(p,b.me)==0&&ContactStyle.ring(p,c.me)==2,"independent ringtone");
            for(int i=0;i<3;i++)tap(p,140,528);
            check(ContactStyle.ring(p,b.me)==2,"restored default");
            BufferedImage head=SkinCache.crop(1,(x,y)->x==40&&y==8?0xff00ff00:x<16?0xffff0000:0);
            check(head.getRGB(0,0)==0xff00ff00&&head.getRGB(7,7)==0xffff0000,"hat layer composited over face");
            p.home();a.events.clear();a.call(b.me,true);
            until(()->b.incoming,"ring");
            b.answer(true);until(()->a.active&&b.active,"two-way");
            p.open("Call");tap(p,257,554);tap(p,24,164);
            tap(p,24,225);tap(p,24,286);tap(p,24,347);tap(p,24,408);
            check(!c.incoming&&!d.incoming&&!e.incoming&&!f.incoming,"invite requires confirmation");
            tap(p,174,581);
            until(()->c.incoming&&d.incoming&&e.incoming&&a.invited.size()==3,"batch invitation");
            check(!f.incoming&&!a.mic&&!a.camera,"sixth excluded and no automatic media");
            a.invite(f.me);
            until(()->a.events.stream().anyMatch(x->x.text().equals("Call is full")),"server capacity");
            c.answer(true);d.answer(true);e.answer(true);
            until(()->all.subList(0,5).stream().allMatch(k->k.participants.size()==5),"five participants");
            for(var peer:List.of(b,c,d,e)){
                peer.camera(true);
                peer.frame(new BufferedImage(108,144,BufferedImage.TYPE_INT_RGB));
            }
            until(()->a.frames.size()==4,"four distinct remote video feeds");
            draw(p);
            check(f.frames.isEmpty(),"sixth outside media");
            tap(p,103,554);tap(p,315,225);
            check(CallUI.back(p),"unpin");
            tap(p,50,161);draw(p);check(CallUI.back(p),"return from compact");
            tap(p,257,554);check(CallUI.back(p),"cancel sheet");
            check(!CallUI.back(p),"no repeated cancel");
            tap(p,180,550);until(()->a.callId.isEmpty()&&b.participants.size()==4,"owner left, group continues");
            check(a.frames.isEmpty()&&p.page.equals("Home"),"clean teardown");
        }
        System.out.println("Group calls PASS "+checks+" checks");
    }
}