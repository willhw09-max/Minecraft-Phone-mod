package dev.pocket;

import java.awt.*;
import java.time.*;
import java.util.List;
import static dev.pocket.Display.*;

/** Only user-opened conversations send a read receipt. Dismissals stay local. */
final class Alerts {
    private static final String CENTER="Notification Center";
    private static final int DIM=0xd2d4dd, PANEL=0x171820;
    private static final int[] COLORS={WHITE,0xffe399,0xb8f3ff,0xdacdff,0xffb8c9};
    private static final String[] LEFT={"Phone","Messages","Clock","Contacts","FaceTime"};
    private static final String[] RIGHT={"Camera","Library","Settings","App Store","Messages"};
    private static final String[] FILTERS={"All","Messages","Activity"};
    final AlertFeed feed=new AlertFeed();
    private int filter,collapseAt;
    private AlertFeed.Key selected;
    private long animateUntil;

    /** Immutable identity and consent target for a single painted incoming-call banner. */
    record Incoming(String room,String caller,boolean video,long account,boolean hidden){}
    static Incoming incoming(Phone p){
        var c=p.net;
        if(!c.incoming)return null;
        synchronized(c){
            if(!c.incoming)return null;
            return new Incoming(c.callId,c.caller,c.video,c.accountEpoch,
                    p.shell.guarded(p)||p.album.yes("alerts.anonymous")||c.caller.isEmpty());
        }
    }
    static String incomingTitle(Phone p,Incoming call){
        return call.hidden()?"Incoming call":p.displayPeer(call.caller());
    }
    static void incomingAvatar(Phone p,Incoming call,int x,int y,int radius){
        if(call.hidden())p.icon(call.video()?"FaceTime":"Phone",x,y,radius*2);
        else p.person(call.caller(),x,y,radius);
    }
    /** A painted control can act only on that same incoming room and account. */
    static boolean answer(Phone p,Incoming call,boolean accept){
        synchronized(p.net){
            var c=p.net;
            if(!c.incoming||!call.room().equals(c.callId)||!call.caller().equals(c.caller)||
                    call.video()!=c.video||call.account()!=c.accountEpoch)return false;
            c.answer(accept);
        }
        if(accept)p.open("Call");
        return true;
    }

    static boolean social(Phone p){
        // Relay status banners (e.g. Photo sent) also carry a sender but no deep link.
        return !p.sender.isEmpty()||switch(p.target){case "Thread","Contacts","Invitation","Snap","App Store"->true;default->false;};
    }
    static boolean current(Phone p){
        if(!p.net.online||p.net.blocked.contains(p.sender))return false;
        return switch(p.target){
            case "Thread" -> p.net.contacts.contains(p.sender);
            case "Contacts" -> p.net.requests.contains(p.sender);
            case "Invitation" -> !p.match.isEmpty()&&p.challenger.equals(p.sender)&&p.net.contacts.contains(p.sender);
            case "Snap","App Store" -> p.net.snapOffers().stream().anyMatch(s->s.from().equals(p.sender));
            default -> true;
        };
    }
    static String sender(Phone p,String name){
        return p.album.yes("alerts.anonymous")||!current(p)?"Pocket":name;
    }
    static String preview(Phone p,String body){
        if(!current(p))return "Notification no longer available";
        if(p.album.yes("alerts.anonymous"))return "New notification";
        if(!p.album.yes("alerts.private"))return body;
        return switch(p.target){
            case "Thread" -> "New message";
            case "Contacts" -> "Contact request";
            case "Invitation" -> "Game invitation";
            case "Snap","App Store" -> "New Snap";
            default -> body;
        };
    }
    void leave(Phone p,String next){
        animateUntil=0;filter=0;selected=null;
        if((next.equals(CENTER)||p.page.equals(CENTER)||p.page.equals("Lock"))&&social(p))p.noteUntil=0;
    }
    boolean moving(Phone p,long ms){return p.page.equals(CENTER)&&ms<animateUntil;}
    private static int color(Phone p){return COLORS[Math.floorMod(p.number("lock.tint",0),COLORS.length)];}
    private static int shortcut(Phone p,boolean left){
        return Math.floorMod(p.number(left?"lock.left":"lock.right",0),left?LEFT.length:RIGHT.length);
    }
    private static String shortcutName(Phone p,boolean left){
        return (left?LEFT:RIGHT)[shortcut(p,left)];
    }
    private static void next(Phone p,boolean left){
        String[] names=left?LEFT:RIGHT;int i=shortcut(p,left);
        do{i=(i+1)%names.length;}while(names[i].equals(shortcutName(p,!left)));
        p.album.set(left?"lock.left":"lock.right",i);
    }
    private static void clock(Phone p,int y,int size){
        if(p.album.yes("lock.pixel"))PixelText.center(p,p.clock(),180,y,(int)(size*.77),284);
        else{
            int font=-size;
            while(font< -30&&p.width(p.clock(),font)>302)font++;
            p.mid(p.clock(),180,y+2,font,BLACK);p.mid(p.clock(),180,y,font,color(p));
        }
    }
    void lock(Phone p){
        p.g.setColor(new Color(color(p)));p.g.setStroke(new BasicStroke(3));p.g.drawRoundRect(174,47,12,17,12,12);
        p.rect(170,55,20,15,3,color(p));p.g.setStroke(new BasicStroke(1));
        if(!p.album.yes("lock.noDate"))p.handset.label(p,LocalDate.now().format(Phone.DATE),180,96,298,18);
        clock(p,p.album.yes("lock.noDate")?135:155,80);
        if(!p.album.yes("lock.noShortcuts"))for(int i=0;i<2;i++){
            int x=i==0?51:309;String name=shortcutName(p,i==0);
            p.tint(x-27,541,54,54,27,BLACK,144);p.icon(name,x,568,32);
            p.hit(x-30,538,60,60,()->p.open(name));
        }
        p.mid("Click to unlock",180,608,-13,WHITE);
    }
    static void customize(Phone p){
        p.title("Lock Screen");p.cover(p.wall(),16,89,328,105,20);p.tint(16,89,328,105,20,BLACK,58);
        clock(p,139,64);
        for(int i=0;i<COLORS.length;i++){
            int n=i,x=80+50*i;
            if(color(p)==COLORS[i])p.dot(x,219,17,p.accent);
            p.dot(x,219,14,0x9697a0);p.dot(x,219,13,COLORS[i]);
            p.hit(x-22,198,44,42,()->{p.album.set("lock.tint",n);p.album.set("lock.pixel",false);});
        }
        p.toggle(243,"Pixel clock","lock.pixel");p.toggle(292,"24-hour time","clock24");
        p.toggle(341,"Hide date","lock.noDate");p.toggle(390,"Hide shortcuts","lock.noShortcuts");
        if(!p.album.yes("lock.noShortcuts")){
            for(int i=0;i<2;i++){
                boolean left=i==0;int x=15+168*i;String name=shortcutName(p,left);
                p.rect(x,441,162,42,12,p.tile);p.icon(name,x+23,462,26);
                p.text(left?"Left":"Right",x+47,453,11,p.sub);p.text(name,x+47,470,-14,p.ink);
                p.right("›",x+151,462,-20,p.sub);p.hit(x,441,162,42,()->next(p,left));
            }
        }else p.mid("Shortcut apps are hidden.",180,461,14,p.sub);
        p.row(488,"Notifications","",()->p.open("Notifications"));
        p.button("Show lock screen",50,540,260,42,BLUE,p::lock);
        p.mid("Set a passcode in Settings for a screen lock.",180,602,13,p.sub);
    }
    static void settings(Phone p){
        p.title("Notifications");
        p.row(88,"Notification Center","Open",()->p.open(CENTER));
        p.toggle(145,"Hide message previews","alerts.private");
        p.toggle(198,"Show only a count","alerts.count");
        p.toggle(251,"Hide lock alerts","alerts.none");
        p.toggle(304,"Hide names and previews","alerts.anonymous");
        p.mid("Count and lock settings apply to Lock only.",180,367,13,p.sub);
        p.toggle(382,"Silent messages","alerts.silent");
        p.toggle(437,"Do Not Disturb","quiet");
        p.mid("Incoming calls still show controls.",180,509,14,p.sub);
        p.mid("Tap the bell on Home to review alerts.",180,533,14,p.sub);
        p.mid("Clearing keeps messages unread.",180,557,14,p.sub);
        p.mid("Set a friend’s ringtone in Contacts.",180,581,14,p.sub);
    }
    /** Limit access to non-sensitive entry points. In-call status controls keep priority. */
    static void island(Phone p){
        if(!p.page.equals("Home")&&!p.page.equals("Lock"))return;
        if(p.page.equals("Lock")&&(p.album.yes("alerts.none")||p.quiet()))return;
        int c=p.quiet()?0xc8bfef:WHITE;
        p.rect(157,13,10,8,4,c);p.rect(155,19,14,2,1,c);p.dot(162,22,1,c);p.dot(162,13,1,c);
        if(p.quiet()){
            p.g.setColor(Color.BLACK);p.g.setStroke(new BasicStroke(2));p.g.drawLine(155,11,169,23);
            p.g.setColor(new Color(c));p.g.setStroke(new BasicStroke(1));p.g.drawLine(155,10,169,22);
        }else if(!p.alerts.feed.rows(p).isEmpty())p.dot(171,12,3,0xff5159);
        p.hit(135,1,90,30,()->p.open(CENTER));
    }
    static void stack(Phone p){
        if(p.quiet()||p.album.yes("alerts.none"))return;
        var entries=p.alerts.feed.rows(p);
        if(entries.isEmpty())return;
        if(p.album.yes("alerts.count")){
            int total=entries.stream().mapToInt(AlertFeed.Tile::count).sum();
            p.tint(55,239,250,44,22,PANEL,227);
            p.mid(total+(total==1?" notification":" notifications"),180,260,-16,WHITE);
            p.hit(55,239,250,44,()->p.open(CENTER));return;
        }
        int y=224;
        for(var row:entries.subList(0,Math.min(3,entries.size()))){
            p.alerts.tile(p,row,y,0,640,false);y+=77;
        }
        p.tint(79,y,202,36,18,PANEL,222);
        p.mid(entries.size()>3?"View all notifications":"Notification Center",180,y+18,-14,WHITE);
        p.hit(79,y,202,36,()->p.open(CENTER));
    }
    private void tile(Phone p,AlertFeed.Tile row,int y,int top,int bottom,boolean clear){
        int start=Math.max(y,top),end=Math.min(y+70,bottom);
        if(end<=start)return;
        var key=row.key();
        if(clear&&key.equals(selected))p.rect(10,y-2,340,74,22,0x84c8ff);
        p.tint(12,y,336,70,20,PANEL,232);
        if(p.album.yes("alerts.anonymous"))p.icon(key.kind().icon,46,y+35,38);
        else{
            p.person(key.peer(),45,y+33,20);p.icon(key.kind().icon,60,y+50,19);
        }
        int edge=clear?300:331;
        String detail=row.count()>1?row.count()+" unread":row.time()>0?p.timeStyle().format(
                Instant.ofEpochMilli(row.time()).atZone(ZoneId.systemDefault())):"";
        p.text(p.fit(row.title(),edge-77-p.width(detail,12)-7,-15),77,y+22,-15,WHITE);
        p.right(detail,edge,y+22,12,DIM);
        p.text(p.fit(row.detail(),edge-77,14),77,y+46,14,DIM);
        p.hit(12,start,clear?294:336,end-start,()->feed.open(p,key));
        if(clear){
            p.dot(326,y+35,13,0x424249);p.mid("×",326,y+34,19,WHITE);
            p.hit(306,start,42,end-start,()->{
                dismiss(p,List.of(row));collapseAt=y;animateUntil=System.currentTimeMillis()+185;
            });
        }
    }
    private void dismiss(Phone p,List<AlertFeed.Tile> rows){
        feed.dismiss(p,rows);
        if(rows.stream().anyMatch(row->row.key().equals(selected)))selected=null;
        // Hiding the handset leaves the active page intact. Retire its matching HUD
        // banner as well, without mutating unread state or dismissing the Snap itself.
        if(social(p)&&rows.stream().anyMatch(row->row.key().peer().equals(p.sender)))p.noteUntil=0;
    }
    private List<AlertFeed.Tile> filtered(Phone p){
        return feed.rows(p).stream().filter(t->filter==0||(filter==1)==(t.key().kind()==AlertFeed.Kind.TEXT)).toList();
    }
    /** Navigation follows the notification's identity, even if a new one arrives above it. */
    boolean shortcut(Phone p,String id){
        int step=switch(id){
            case "notification_next" -> 1;
            case "notification_previous" -> -1;
            default -> 0;
        };
        boolean clear=id.equals("notification_dismiss");
        if(step==0&&!clear&&!id.equals("notification_open"))return false;
        synchronized(p.net){
            if(p.net.incoming||p.alarm||p.shell.guarded(p))return false;
            if(step!=0&&!p.page.equals(CENTER)){
                p.open(CENTER);
                if(!p.page.equals(CENTER))return false;
            }
            var rows=filtered(p);
            int at=-1;
            for(int i=0;i<rows.size();i++)if(rows.get(i).key().equals(selected)){at=i;break;}
            if(step!=0){
                if(rows.isEmpty()){selected=null;return true;}
                at=at<0?(step<0?rows.size()-1:0):Math.floorMod(at+step,rows.size());
                selected=rows.get(at).key();
                int top=at*77;
                p.scroll=Math.clamp(p.scroll,Math.max(0,top+70-346),top);
                animateUntil=0;
                return true;
            }
            boolean visibleCenter=p.page.equals(CENTER)&&(p.focused||p.lowering);
            if(clear&&!visibleCenter&&p.now>=p.noteUntil)return false;
            if(!visibleCenter&&p.now<p.noteUntil){
                at=-1; // A tucked selection is unrelated to the visible banner.
                if(social(p)&&!current(p)){p.noteUntil=0;return false;}
                AlertFeed.Kind kind=switch(p.target){
                    case "Thread" -> AlertFeed.Kind.TEXT;
                    case "Contacts" -> AlertFeed.Kind.REQUEST;
                    case "Invitation" -> AlertFeed.Kind.PLAY;
                    case "Snap","App Store" -> AlertFeed.Kind.SNAP;
                    default -> null;
                };
                for(int i=0;i<rows.size();i++){
                    var key=rows.get(i).key();
                    if(key.kind()==kind&&key.peer().equals(p.sender)){at=i;break;}
                }
                if(at<0){
                    if(clear){p.noteUntil=0;return true;}
                    // A shortcut never confirms a retry, redial or other account action.
                    if(!p.target.equals("Wi-Fi"))return false;
                    p.noteUntil=0;p.open("Wi-Fi");return true;
                }
            }
            if(rows.isEmpty()||selected!=null&&at<0)return false;
            if(at<0)at=visibleCenter?(p.scroll+76)/77:0;
            if(at>=rows.size())return false;
            if(visibleCenter&&(at*77<p.scroll||at*77+70>p.scroll+346))return false;
            var tile=rows.get(at);
            if(clear)dismiss(p,List.of(tile));
            else feed.open(p,tile.key());
            return true;
        }
    }
    void center(Phone p){
        p.tint(0,0,360,640,0,0x02030b,52);
        p.tint(14,39,71,30,15,PANEL,200);p.mid("‹ Back",49,54,-14,WHITE);p.hit(10,32,88,44,p::back);
        p.tint(264,39,82,30,15,PANEL,200);p.mid("Settings",305,54,-14,WHITE);
        p.hit(258,32,95,44,()->p.open("Notifications"));
        p.text("Notification Center",18,97,-26,WHITE);
        p.tint(15,125,330,36,18,PANEL,213);
        for(int i=0;i<FILTERS.length;i++){
            int x=15+i*110,index=i;
            if(filter==i)p.tint(x+3,128,104,30,15,WHITE,62);
            p.mid(FILTERS[i],x+55,143,-14,WHITE);
            p.hit(x,125,110,36,()->{p.scroll=0;filter=index;animateUntil=0;selected=null;});
        }
        var rows=filtered(p);
        p.text(p.quiet()?"Do Not Disturb":rows.size()+(rows.size()==1?" alert":" alerts"),21,184,-14,WHITE);
        if(!rows.isEmpty()){
            p.right(filter==0?"Clear all":"Clear list",338,184,-14,WHITE);
            p.hit(231,165,115,37,()->{dismiss(p,rows);p.scroll=0;animateUntil=0;});
        }
        int top=205,bottom=551,step=77;
        p.limit=Math.max(0,rows.size()*step-7-(bottom-top));p.scroll=Math.min(p.limit,p.scroll);
        if(rows.isEmpty()){
            p.tint(24,289,312,120,24,PANEL,205);
            p.mid(p.net.online?"All caught up":"Offline",180,332,-23,WHITE);
            p.mid(p.net.online?"No notifications in this list.":"Connect to Pocket Cloud for alerts.",180,370,15,DIM);
        }
        var old=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        int y=top-p.scroll;
        int shift=(int)Math.round(step*Math.pow(Math.clamp((animateUntil-p.now)/185d,0,1),3));
        for(var tile:rows){
            tile(p,tile,y+(y>=collapseAt?shift:0),top,bottom,true);y+=step;
        }
        p.g.setClip(old);
        if(p.limit>0){
            int height=Math.max(16,(bottom-top)*(bottom-top)/(bottom-top+p.limit));
            p.tint(352,top+(bottom-top-height)*p.scroll/p.limit,3,height,2,WHITE,145);
        }
        p.tint(14,563,332,46,21,PANEL,215);
        if(feed.canUndo(p)){
            p.text("Notifications cleared",30,586,14,WHITE);
            p.right("Undo",323,586,-15,0x80c7ff);
            p.hit(241,560,105,50,()->{feed.undo(p);animateUntil=0;});
        }else p.mid("Clearing keeps messages unread.",180,586,14,DIM);
    }
}
