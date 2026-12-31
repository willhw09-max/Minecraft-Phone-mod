package dev.pocket;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import static dev.pocket.GameRelayTest.*;

/** Exercise the actual phone screens against two local Cloud endpoints and synthetic media. */
public final class CloudAppsTest {
    static final String A="P1111111",B="P2222222";
    private static void cycle(CloudMediaTest.Pair link,Phone a,Phone b)throws Exception{
        link.pump();a.tick(0,true);b.tick(0,true);
    }
    private static void await(CloudMediaTest.Pair link,Phone a,Phone b,String why,BooleanSupplier ready)throws Exception{
        long until=System.nanoTime()+12_000_000_000L;
        do{
            cycle(link,a,b);
            if(ready.getAsBoolean()){check(true,why);return;}
            Thread.sleep(20);
        }while(System.nanoTime()<until);
        throw new AssertionError(why+" / "+a.drop.status()+" / "+b.drop.status()+" / "+a.note+" / "+b.note);
    }
    private static void open(Phone p,String app){
        p.home();p.open(app);p.tick(0,true);
        check(p.page.equals(app),app);
    }
    public static void main(String[] args)throws Exception{
        var dir=Files.createTempDirectory(java.nio.file.Path.of("build"),"pocket-apps-");
        try(Phone a=new Phone(dir.resolve("a"),"Alex");Phone b=new Phone(dir.resolve("b"),"Taylor");
            var link=new CloudMediaTest.Pair(a.net,b.net)){
            // Same display name as a Pocket number must never authorize a stranger.
            a.photoShare.nearby=()->List.of("P3333333");
            b.photoShare.nearby=List::of;
            cycle(link,a,b);
            check(!Circle.eligible(a,"P3333333")&&Circle.eligible(a,B),"verified contacts only");
            check(a.photoShare.candidates(a,true).equals(List.of(B)),"snap list is independent of usernames");
            open(a,"Circle");open(b,"Circle");
            tap(a,180,109);tap(a,100,189);
            a.inputs.put(Circle.EDIT,"Meet at the bridge?");
            tap(a,180,370);
            await(link,a,b,"Circle post",()->!b.circle.posts.isEmpty());
            check(b.circle.posts.get(0).peer.equals(A),"sender from verified tunnel");
            tap(b,65,386);
            await(link,a,b,"Like returned",()->a.circle.posts.get(0).liked);
            tap(b,223,386);b.inputs.put(Circle.EDIT,"On my way");tap(b,180,370);
            await(link,a,b,"Reply",()->a.circle.posts.get(0).comments.size()==1);

            open(a,"Find My");open(b,"Find My");
            a.location=()->"XYZ -14, 72, 456";
            tap(a,106,189);cycle(link,a,b);
            check(a.circle.share.isEmpty()&&b.circle.incoming==null,"selecting a contact sends no invitation");
            tap(a,180,414);
            await(link,a,b,"Find My request",()->b.circle.incoming!=null);
            check(b.circle.fix.isEmpty()&&a.circle.share.isEmpty(),"no coordinates before acceptance");
            tap(b,256,414);
            await(link,a,b,"Shared XYZ",()->b.circle.fix.equals(a.location.get()));
            b.tick(0,false);
            check(b.circle.fix.isEmpty(),"unfocused viewer clears coordinates");
            await(link,a,b,"Viewer withdrew",()->a.circle.share.isEmpty());

            open(a,"AirDrop");open(b,"AirDrop");
            tap(a,107,188);tap(a,132,352);
            await(link,a,b,"Card offer",()->b.circle.incoming!=null);
            check(b.circle.card.isEmpty(),"no automatic card approval");
            tap(b,252,414);
            await(link,a,b,"Contact number",()->b.circle.card.equals(a.net.number));
            var image=VideoRecorderTest.frame(1,320,240);
            a.album.save(image,false);
            a.circle.offer(a,B,"PHOTO",image,null);
            await(link,a,b,"Photo offer",()->b.circle.incoming!=null);
            check(b.net.messages(A).isEmpty(),"photo held until accepted");
            tap(b,255,414);
            await(link,a,b,"AirDrop to Messages",()->b.net.messages(A).stream().anyMatch(m->m.photo()!=null));
            check(b.net.messages(A).get(0).text().isEmpty(),"no captured coordinates attached");
            var file=AirPipeTest.clip(a);
            a.circle.offer(a,B,"VIDEO",null,file);
            await(link,a,b,"Clip offer",()->b.circle.incoming!=null);
            check(!b.drop.active()&&b.recorder.clips().isEmpty(),"clip not saved before acceptance");
            tap(b,255,414);
            check(b.drop.active(),"receiver started clip");
            await(link,a,b,"sender started clip",()->a.drop.active()||!b.drop.active());
            check(a.drop.active(),"clip consent reached sender, "+a.drop.status()+" / "+b.drop.status());
            await(link,a,b,"AirDrop clip transfer",()->!b.recorder.clips().isEmpty()&&!a.drop.active()&&!b.drop.active());
            check(Files.mismatch(file,b.recorder.clips().get(0))==-1,"clip bytes match");

            a.album.set("hide.Snap",false);b.album.set("hide.Snap",false);
            open(a,"Snap");open(b,"Snap");
            tap(a,75,244);tap(a,45,188);tap(a,180,188);
            cycle(link,a,b);check(b.net.snapOffers().isEmpty(),"Snap needs send confirmation");
            tap(a,180,544);
            await(link,a,b,"Snap offer",()->b.net.snapOffers().size()==1);
            tap(b,209,332);
            await(link,a,b,"Snap opened",()->b.net.currentSnap()!=null);
            tap(b,181,588);check(b.net.currentSnap()==null&&b.album.pics.isEmpty(),"Snap discarded without saving");
            open(a,"Library");a.photo=image;a.open("Photo");tap(a,42,578);tap(a,95,327);tap(a,92,257);
            cycle(link,a,b);check(b.net.snapOffers().isEmpty(),"photo sheet awaits confirmation");
            tap(a,175,581);
            await(link,a,b,"Photo share via Snap",()->b.net.snapOffers().size()==1);
            tap(b,278,334);

            byte[] pcm=new byte[96000];
            for(int i=0;i<pcm.length;i++)pcm[i]=(byte)(i%31);
            a.tools.save(a,pcm);
            open(a,"Voice Memos");
            await(link,a,b,"Memo available",()->!((List<?>)Pocket19Test.value(a.tools,"memos")).isEmpty());
            tap(a,97,186);
            await(link,a,b,"Memo preview",()->Pocket19Test.value(a.tools,"sample")!=null);
            tap(a,97,376);cycle(link,a,b);
            check(b.net.messages(A).stream().noneMatch(m->m.voice()!=null),"voice sharing needs confirmation");
            tap(a,181,452);
            await(link,a,b,"Voice sent to Messages",()->b.net.messages(A).stream().anyMatch(m->Arrays.equals(pcm,m.voice())));
            open(a,"Find My");open(b,"Find My");
            tap(a,106,189);tap(a,180,414);
            await(link,a,b,"New invite",()->b.circle.incoming!=null);
            var offer=b.circle.incoming;
            b.net.disconnect();b.circle.accept(b,offer);
            check(b.circle.watch==null&&!b.circle.valid(b,offer),"old consent rejected on disconnect");
        }
        System.out.println("Cloud apps PASS "+checks+" checks");
    }
}
