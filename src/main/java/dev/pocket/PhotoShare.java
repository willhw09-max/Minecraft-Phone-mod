package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.Supplier;

import static dev.pocket.Display.*;

/** The share switch belongs to one sheet, never a persistent preference. */
final class PhotoShare {
    Supplier<List<String>> nearby=List::of;
    private boolean include,messages,exporting;
    private String selected="";
    private Object selectedSession;
    private BufferedImage attached;
    private static final int SHEET=0x202024,ROW=0x303035,SUB=0xbfbfc5;

    void capture(Phone p,BufferedImage image){capture(p,image,PhotoDetails.local(p));}
    /** Save the facts supplied with the captured pixels; null means no known capture facts. */
    void capture(Phone p,BufferedImage image,PhotoDetails details){p.album.save(image,false,details);}
    void reset(){include=messages=false;selected="";selectedSession=null;attached=null;}
    void leaving(String page,String next){
        if(page.equals("Photo Share")||page.equals("Nearby Toss")||next.equals("Photo Share"))reset();
    }
    private void header(Phone p){
        p.rect(0,0,p.w,p.h,0,BLACK);
        p.text("‹ Back",13,49,-16,WHITE);p.hit(0,29,82,44,p::back);
        PhotoDetails d=p.album.detailsOf(p.photo);
        if(d!=null){
            p.mid(d.date(),180,45,-15,WHITE);
            p.mid(p.fit(d.subtitle(),156,12),180,62,12,SUB);
        }
        if(p.photo==null)p.mid("Photo unavailable",180,230,16,SUB);
    }
    void view(Phone p){
        header(p);
        BufferedImage b=p.photo;if(b==null)return;
        double scale=Math.min(360.0/b.getWidth(),466.0/b.getHeight());
        int w=Math.max(1,(int)(scale*b.getWidth())),h=Math.max(1,(int)(scale*b.getHeight()));
        p.g.drawImage(b,(360-w)/2,76+(466-h)/2,w,h,null);
        p.button("Share",10,557,98,44,BLUE,()->p.open("Photo Share"));
        p.button("Wallpaper",116,557,128,44,0x525665,()->wallpaper(p));
        if(!p.photoOrigin.isEmpty())p.button("Save",252,557,98,44,GREEN,()->save(p));
        else if(p.album.pathOf(b)!=null){
            p.button("Albums",252,557,98,44,0x525665,()->p.open("Photo Albums"));
            p.button("Delete",259,31,91,37,RED,()->p.photoAlbums.requestDelete(p,false));
        }
    }
    private void wallpaper(Phone p){p.album.save(p.photo,true);p.album.set("wall","Custom");p.home();}
    private void save(Phone p){
        if(p.album.pathOf(p.photo)==null)p.album.save(p.photo,false);
        p.photoOrigin="";p.info("Saved to Library");
    }
    private void export(Phone p){
        if(exporting||p.photo==null)return;
        exporting=true;BufferedImage b=p.photo;
        p.album.io.execute(()->{
            boolean ok=false;
            try{p.album.exportScreenshot(b);ok=true;}catch(Exception ignored){}
            String result=ok?"Copied to Screenshots":"Could not export screenshot";
            p.photoAlbums.done.add(()->{exporting=false;p.info(result);});
        });
    }
    private static void symbol(Phone p,int id,int x,int y){
        final int[] colors={0x30ba58,0x1685ed,0xf89f1e,0x7763df,0x63636c,0xf34a51};
        p.rect(x-14,y-14,28,28,7,colors[id]);
        Graphics2D g=(Graphics2D)p.g.create();g.translate(x,y);g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.8f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(id){
            case 0->{g.fillOval(-9,-7,18,13);g.fillPolygon(new int[]{-6,-7,-1},new int[]{2,8,5},3);}
            case 1->{g.fillPolygon(new int[]{-10,9,2,-2,-4},new int[]{-1,-9,10,3,1},5);g.setColor(new Color(colors[id]));g.drawLine(-4,3,4,-4);}
            case 2->{g.drawRoundRect(-8,-5,16,12,3,3);g.drawLine(-5,-8,5,-8);g.drawLine(0,-2,0,4);g.drawLine(-3,1,3,1);}
            case 3->{g.drawRoundRect(-6,-9,12,18,4,4);g.drawLine(-2,6,2,6);}
            case 4->{g.drawLine(0,-9,0,3);g.drawLine(-4,-1,0,3);g.drawLine(0,3,4,-1);g.drawLine(-7,4,-7,8);g.drawLine(-7,8,7,8);g.drawLine(7,8,7,4);}
            case 5->{g.drawOval(-6,-9,12,12);g.fillOval(-2,-5,4,4);g.drawLine(-5,1,0,9);g.drawLine(5,1,0,9);}
        }
        g.dispose();
    }
    private void row(Phone p,int n,String label,Runnable action){
        int y=247+52*n;
        symbol(p,n,41,y+26);p.text(label,68,y+25,-15,WHITE);
        p.right("›",326,y+24,-22,SUB);
        p.rect(68,y+51,268,1,0,0x45454a);
        p.hit(15,y,330,51,action);
    }
    void draw(Phone p){
        header(p);
        if(p.photo==null){reset();return;}
        if(attached!=p.photo){reset();attached=p.photo;}
        boolean toss=p.page.equals("Nearby Toss");
        if(toss||messages){picker(p,toss);return;}
        p.cover(p.photo,0,78,360,150,0);p.tint(0,78,360,150,0,BLACK,64);
        p.rect(0,184,360,480,25,SHEET);p.rect(159,193,42,5,3,0x75757b);
        p.text("Share",21,221,-21,WHITE);p.right("Done",333,222,-15,0x6badff);p.hit(259,202,88,42,p::back);
        boolean cloud=p.net.cloudMode||!p.net.online;
        p.rect(15,247,330,cloud?260:312,17,ROW);
        row(p,0,"Send in Messages",()->{if(!p.net.online){p.open("Wi-Fi");return;}messages=true;p.scroll=0;});
        row(p,1,cloud?"Send as a Snap":"Toss to someone nearby",()->p.open(p.net.online?"Nearby Toss":"Wi-Fi"));
        row(p,2,p.album.pathOf(p.photo)==null?"Save to Library":"Add to an album",()->{
            if(p.album.pathOf(p.photo)==null)save(p);else p.open("Photo Albums");
        });
        row(p,3,"Use as wallpaper",()->wallpaper(p));
        row(p,4,exporting?"Copying…":"Copy to Screenshots",()->export(p));
        if(cloud){
            include=false;
            p.mid("Pocket Cloud leaves out saved coordinates.",180,540,14,SUB);
            p.mid("Check what’s visible in your photo.",180,563,14,SUB);
            return;
        }
        symbol(p,5,41,533);
        PhotoDetails d=p.album.detailsOf(p.photo);
        boolean has=!p.net.cloudMode&&d!=null&&!d.coordinates().isEmpty();
        p.text("Include capture XYZ",68,532,-15,has?WHITE:SUB);
        p.rect(284,520,45,26,13,include?GREEN:has?0x77777d:0x55555b);p.dot(include?316:297,533,11,has?WHITE:SUB);
        if(has)p.hit(15,507,330,52,()->include=!include);
        String hint=p.net.cloudMode?"Cloud photos exclude coordinates.":!has?"This photo has no saved position.":include?"Messages only  ·  "+d.coordinates():"Messages will leave coordinates out.";
        p.mid(p.fit(hint,323,13),180,577,13,include?0xffcc66:SUB);
        p.mid("Toss and Screenshots exclude location.",180,597,13,SUB);
    }
    List<String> candidates(Phone p,boolean toss){
        if(!p.net.online)return List.of();
        List<String> names=toss&&!p.net.cloudMode?nearby.get():List.copyOf(p.net.contacts);
        return names.stream().filter(name->!name.equals(p.net.me)&&p.net.contacts.contains(name)&&!p.net.blocked.contains(name))
            .filter(name->!p.net.cloudMode||p.net.present.contains(name))
            .filter(name->!toss||(p.net.snapSupported&&Circle.online(p,name))).distinct().sorted().toList();
    }
    private void picker(Phone p,boolean toss){
        List<String> friends=candidates(p,toss);
        if(!friends.contains(selected)||p.net.cloudMode&&(selectedSession==null||selectedSession!=p.net.mediaBinding(selected))){
            selected="";selectedSession=null;
        }
        boolean local=toss&&!p.net.cloudMode;
        p.cover(p.photo,145,84,70,70,13);
        p.mid(local?"Nearby Toss":toss?"Send as a Snap":"Messages",180,179,-22,WHITE);
        p.mid(local?"Online friends within 16 blocks":"Choose a friend",180,207,14,SUB);
        if(!toss)p.hit(0,29,82,44,()->{messages=false;selected="";p.scroll=0;});
        String issue=!p.net.online?"Connect to Pocket Cloud first":toss&&!p.net.snapSupported?"Snap unavailable":
            friends.isEmpty()?local?"No eligible friends nearby":toss?Circle.emptyHint(p):p.net.cloudMode?"No verified friends online":"No accepted contacts":"";
        if(!issue.isEmpty())p.mid(issue,180,344,-15,SUB);
        int top=232,step=51,bottom=479;
        p.limit=Math.max(0,friends.size()*step-(bottom-top));p.scroll=Math.min(p.scroll,p.limit);
        Shape clip=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        int y=top-p.scroll;
        for(String name:friends){
            if(y+step>top&&y<bottom){
                boolean on=name.equals(selected);
                p.rect(15,y,330,46,12,on?0x153e6d:ROW);p.person(name,45,y+23,16);
                p.text(p.fit(p.displayPeer(name),223,-16),73,y+23,-16,WHITE);
                p.dot(317,y+23,10,on?BLUE:SUB);p.dot(317,y+23,on?5:9,on?WHITE:ROW);
                int y0=Math.max(y,top),y1=Math.min(y+46,bottom);
                if(y1>y0)p.hit(15,y0,330,y1-y0,()->{selected=name;selectedSession=p.net.mediaBinding(name);});
            }
            y+=step;
        }
        p.g.setClip(clip);
        PhotoDetails d=p.album.detailsOf(p.photo);
        String coords=!p.net.cloudMode&&!toss&&include&&d!=null?d.coordinates():"";
        p.mid(toss?"One-view Snap  ·  No location":coords.isEmpty()?"Photo only":"Photo + "+coords,180,500,-14,WHITE);
        p.mid(toss?"Expires in 60 seconds. Screenshots are possible.":p.net.cloudMode?"Encrypted for this contact.":"Check the recipient before sending.",180,524,13,SUB);
        String name=selected;
        p.button(name.isEmpty()?"Choose a friend":p.fit((local?"Toss to ":"Send to ")+p.displayPeer(name),270,-14),
            26,552,308,46,name.isEmpty()?0x444449:BLUE,()->{
                if(name.isEmpty())return;
                if(p.photo!=attached||!name.equals(selected)||!candidates(p,toss).contains(name)){
                    selected="";p.info("Friend no longer available");return;
                }
                synchronized(p.net){
                    if(p.net.cloudMode&&(selectedSession==null||selectedSession!=p.net.mediaBinding(name))){
                        selected="";p.info("Choose a connected friend");return;
                    }
                    if(toss){
                        if(!p.net.sendSnap(name,p.photo)){p.info("Snap unavailable");return;}
                    }else p.net.photo(name,p.photo,include?coords:"");
                }
                if(toss){p.back();p.info("Sending Snap to "+p.displayPeer(name));}
                else p.thread(name);
            });
    }
}
