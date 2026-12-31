package dev.pocket;

import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.List;

/** Private, accepted-contact-only temporary photo messaging. No public posting. */
final class SnapUI {
    private enum Mode { INBOX, PICK, CONTACT, CONFIRM, VIEW }
    private Mode mode=Mode.INBOX;
    private BufferedImage selected;
    private String recipient="";
    private Object recipientSession;
    private static final int YELLOW=0xffce33;
    private static final int BLACK=0x1a1921;
    private void route(Phone p,Mode m){mode=m;p.scroll=p.limit=0;}
    void leave(Phone p){p.net.cancelSnapView();selected=null;recipient="";recipientSession=null;route(p,Mode.INBOX);}
    void tick(Phone p,boolean focus){
        if(!p.page.equals("Snap"))return;
        if(!focus||p.alarm||p.net.incoming){leave(p);return;}
        if(mode==Mode.VIEW&&p.net.currentSnap()==null&&!p.net.snapPending())route(p,Mode.INBOX);
    }
    void draw(Phone p){
        p.title("Snap");
        if(mode==Mode.VIEW){view(p);return;}
        switch(mode){
            case PICK -> pick(p);
            case CONTACT -> contacts(p);
            case CONFIRM -> confirm(p);
            default -> inbox(p);
        }
    }
    private void cancel(Phone p){p.button("Cancel",13,574,334,42,0x767786,()->leave(p));}
    private void inbox(Phone p){
        p.rect(15,92,330,120,16,YELLOW);
        p.mid("Private Snaps",180,119,-23,BLACK);
        p.mid("Friends only. Open once.",180,147,14,BLACK);
        p.mid("Expires after 60 seconds unopened.",180,170,13,BLACK);
        p.mid("Screenshots can still be taken.",180,192,13,BLACK);
        if(p.net.online)p.button("Choose a photo",16,224,175,46,BLUE(),()->{selected=null;route(p,Mode.PICK);});
        else p.button("Connect to Cloud",16,224,175,46,BLUE(),()->p.open("Wi-Fi"));
        p.button("Camera",199,224,145,46,BLUE(),()->p.open("Camera"));
        p.text("Incoming",16,290,-17,p.ink);
        List<Comms.SnapOffer> offers=p.net.snapOffers();
        if(!p.net.online){p.mid("Connect to send and receive Snaps.",180,344,15,p.sub);return;}
        if(!p.net.snapSupported){p.mid("Snap is unavailable on this connection.",180,344,15,p.sub);return;}
        if(offers.isEmpty()){p.mid("No unopened Snaps",180,349,15,p.sub);return;}
        int top=310,y=top-p.scroll;
        Shape clip=p.g.getClip();p.g.clipRect(0,top,360,614-top);
        for(Comms.SnapOffer offer:offers){
            if(y+48<=614&&y>=top){
                int yy=y;
                p.rect(12,yy,336,48,10,p.tile);
                p.text(p.fit(p.displayPeer(offer.from()),120,-16),24,yy+16,-16,p.ink);
                long sec=Math.max(0,(offer.expires()-System.nanoTime()+999_999_999L)/1_000_000_000L);
                p.text(sec+"s left",24,yy+36,12,p.sub);
                p.button("Open",170,yy+5,76,38,BLUE(),()->{if(p.net.openSnap(offer.id()))route(p,Mode.VIEW);else p.info("Snap no longer available");});
                p.button("Dismiss",252,yy+5,86,38,0x787a89,()->p.net.dismissSnap(offer.id()));
            }
            y+=55;
        }
        p.g.setClip(clip);p.limit=Math.max(0,y+p.scroll-614);p.scroll=Math.min(p.scroll,p.limit);
    }
    static BufferedImage icon(){
        BufferedImage b=Display.canvas(96,96);java.awt.Graphics2D g=b.createGraphics();
        try{
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new java.awt.GradientPaint(12,0,new java.awt.Color(0xffef72),84,96,new java.awt.Color(0xffbc12)));
            g.fillRoundRect(0,0,96,96,26,26);
            g.setColor(new java.awt.Color(0x20212a));g.fillRoundRect(16,25,64,48,12,12);g.fillRoundRect(30,19,29,10,6,6);
            g.setColor(java.awt.Color.WHITE);g.fillRoundRect(22,30,52,37,8,8);
            g.setColor(new java.awt.Color(0xffb82f));g.fillOval(36,35,25,25);
            g.setColor(new java.awt.Color(0x20212a));g.setStroke(new java.awt.BasicStroke(2.5f,java.awt.BasicStroke.CAP_ROUND,java.awt.BasicStroke.JOIN_ROUND));
            g.drawOval(36,35,25,25);g.drawLine(48,39,48,47);g.drawLine(48,47,55,50);
            g.setColor(new java.awt.Color(0xfff9d7));g.fillOval(66,24,6,6);g.fillOval(71,14,9,9);
        }finally{g.dispose();}
        return b;
    }
    private static int BLUE(){return Display.BLUE;}
    private void pick(Phone p){
        p.mid("Choose a Library photo",180,111,-17,p.ink);
        p.mid("Only photos you explicitly select are sent.",180,134,13,p.sub);
        if(p.album.pics.isEmpty()){p.mid("Library is empty. Capture a photo first.",180,322,14,p.sub);cancel(p);return;}
        int top=153,bottom=561,step=110,size=104;
        int i=0;Shape clip=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        for(BufferedImage image:List.copyOf(p.album.pics)){
            int x=15+i%3*step,y=top+i/3*step-p.scroll;i++;
            if(y+size<=top||y>=bottom)continue;
            p.cover(image,x,y,size,size,7);
            int y0=Math.max(y,top),y1=Math.min(y+size,bottom);
            p.hit(x,y0,size,y1-y0,()->{if(p.album.pics.contains(image)){selected=image;route(p,Mode.CONTACT);}});
        }
        p.g.setClip(clip);p.limit=Math.max(0,((i+2)/3)*step-(bottom-top));p.scroll=Math.min(p.limit,p.scroll);
        cancel(p);
    }
    private void contacts(Phone p){
        p.mid("Send to a friend",180,115,-20,p.ink);
        p.mid("Accepted, currently online contacts only.",180,142,13,p.sub);
        List<String> list=p.net.contacts.stream().filter(n->Circle.online(p,n)).sorted().toList();
        int top=164,bottom=566,y=top-p.scroll;Shape clip=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        if(list.isEmpty()){
            p.mid(p.net.cloudMode?Circle.emptyHint(p):"No online friends",180,242,15,p.sub);
            p.button("Open Contacts",55,280,250,44,BLUE(),()->p.open("Contacts"));
        }
        for(String friend:list){
            if(y>=top&&y+46<=bottom)p.row(y,p.fit(p.displayPeer(friend),205,16),"Select",()->{
                if(!Circle.online(p,friend)){p.info("Contact unavailable");return;}
                recipientSession=p.net.mediaBinding(friend);recipient=friend;route(p,Mode.CONFIRM);
            });
            y+=52;
        }
        p.g.setClip(clip);p.limit=Math.max(0,y+p.scroll-bottom);p.scroll=Math.min(p.scroll,p.limit);cancel(p);
    }
    private void confirm(Phone p){
        if(selected==null||!p.album.pics.contains(selected)){leave(p);return;}
        if(!Circle.online(p,recipient)||recipientSession==null||p.net.mediaBinding(recipient)!=recipientSession){
            route(p,Mode.CONTACT);p.info("Choose a connected friend");return;
        }
        p.mid(p.fit("To "+p.displayPeer(recipient),312,-19),180,116,-19,p.ink);
        p.cover(selected,16,144,328,308,12);
        p.mid("Photo opens once, for up to 10 seconds.",180,480,13,p.sub);
        p.mid("Recipients may still take screenshots.",180,499,13,p.sub);
        p.button("Send Snap",13,522,334,44,BLUE(),()->{
            synchronized(p.net){
                if(selected!=null&&p.album.pics.contains(selected)&&recipientSession!=null&&
                    recipientSession==p.net.mediaBinding(recipient)&&p.net.sendSnap(recipient,selected)){
                    leave(p);p.info("Sending Snap…");
                }else p.info("Contact unavailable");
            }
        });cancel(p);
    }
    private void view(Phone p){
        Comms.SnapView snap=p.net.currentSnap();
        if(snap==null){
            p.mid(p.net.snapPending()?"Opening Snap...":"Snap expired or unavailable",180,317,-17,p.ink);
        }else{
            p.mid(p.fit("From "+p.displayPeer(snap.from()),312,-17),180,113,-17,p.ink);
            BufferedImage image=snap.photo();
            double scale=Math.min(344.0/image.getWidth(),406.0/image.getHeight());
            int w=Math.max(1,(int)(image.getWidth()*scale)),h=Math.max(1,(int)(image.getHeight()*scale));
            p.g.drawImage(image,(360-w)/2,138+(406-h)/2,w,h,null);
            long remaining=Math.max(0,(snap.expires()-System.nanoTime()+999_999_999L)/1_000_000_000L);
            p.mid("Disappears in "+remaining+"s",180,553,-15,p.sub);
        }
        p.button("Close Snap",13,574,334,42,0x767786,()->leave(p));
    }
}
