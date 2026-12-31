package dev.pocket;

import java.util.*;
import static dev.pocket.Display.*;

/** A second view into the accepted opponent's existing direct conversation. */
final class MatchChat {
    private String to="",match="",previousField="";
    private long account;
    private int offset;
    private int reactionPage;
    private static final int[][] quick={{0,1,2,3,6,14},{25,26,27,28,29,30},{73,74,75,78,79,80}};
    String opponent(Phone p){
        if(!p.net.online||p.shell.guarded(p))return "";
        String who="";
        if(p.page.equals("Arcade")&&!(p.arcade.round instanceof Impostor)&&p.arcade.round!=null&&p.arcade.live(p))who=p.arcade.friend;
        else if(p.game()&&p.games.current instanceof Games.Versus v&&v.remote()&&!v.waiting&&v.peer.equals(p.games.friend))who=v.peer;
        return !who.isEmpty()&&p.net.present.contains(who)&&p.net.contacts.contains(who)&&!p.net.blocked.contains(who)?who:"";
    }
    private String token(Phone p){return p.page.equals("Arcade")?p.arcade.token:((Games.Versus)p.games.current).match;}
    boolean active(){return !to.isEmpty();}
    boolean valid(Phone p){return active()&&account==p.net.accountEpoch&&to.equals(opponent(p))&&match.equals(token(p));}
    void sync(Phone p,boolean focus){
        if(active()&&(!focus||p.alarm||p.net.incoming||!valid(p)))close(p);
    }
    void close(Phone p){
        if(!active())return;
        if(p.input.equals("chat."+to))p.input=p.page.equals("Arcade")&&p.arcade.active()?previousField:"";previousField="";
        p.select=false;p.dragging=false;to=match="";offset=0;p.ready=false;
    }
    boolean received(Phone p,String from){
        if(!valid(p)||!to.equals(from))return false;
        offset=0;p.net.read(from);return true;
    }
    void scroll(double n){offset=Math.clamp(offset+(int)Math.signum(n)*2,0,500);}
    void send(Phone p){
        if(!valid(p)){close(p);return;}
        if(!p.input.equals("chat."+to))return;
        p.drafts.send(p,to);offset=0;
    }
    void draw(Phone p){
        if(!p.game()&&!p.page.equals("Arcade"))return;
        String who=opponent(p);
        if(active()&&!valid(p))close(p);
        if(who.isEmpty()||p.net.incoming||p.alarm)return;
        int right=p.w-10,bottom=p.h-23;
        if(!active()){
            int count=p.unread(who);
            if(p.page.equals("Arcade"))bottom=72;
            p.tint(right-64,bottom-30,64,30,14,0x13284b,244);
            p.mid(count>0?"Chat "+Math.min(99,count):"Chat",right-32,bottom-15,-13,count>0?0x6effd0:WHITE);
            p.hit(right-64,bottom-30,64,30,()->{
                if(!who.equals(opponent(p)))return;
                to=who;match=token(p);account=p.net.accountEpoch;offset=0;
                p.dragging=false;p.select=false;previousField=p.input.startsWith("party.")?p.input:"";p.input="chat."+to;p.net.read(to);
                if(p.sender.equals(who))p.noteUntil=0;
            });return;
        }
        int x=right-290,y=bottom-296;
        p.hit(0,0,p.w,p.h,()->close(p));
        p.hit(x,y,290,296,()->{});
        p.tint(x,y,290,296,18,0x101c35,249);
        p.text(p.fit(p.displayPeer(to),205,-17),x+15,y+21,-17,WHITE);
        p.text("Direct chat  ·  Saved in Messages",x+15,y+42,12,0xb5c7df);
        p.mid("×",right-22,y+24,-23,WHITE);p.hit(right-46,y,46,50,()->close(p));
        var ms=p.net.messages(to);
        var lines=new ArrayList<String>();var mine=new ArrayList<Boolean>();
        for(int i=ms.size()-1;i>=0&&lines.size()<offset+8;i--){
            var m=ms.get(i);boolean me=m.from().equals(p.net.me);
            String text=m.photo()!=null?"[Photo]":m.voice()!=null?"[Voice message]":m.text();
            var group=new ArrayList<String>();
            for(int j=0;j<text.length();){
                int end=j;
                while(end<text.length()){
                    int next=EmojiArt.next(text,end);
                    if(end>j&&p.width(text.substring(j,next),14)>208)break;
                    end=next;
                }
                group.add(text.substring(j,end));j=end;
            }
            for(int j=group.size()-1;j>=0;j--){lines.add(group.get(j));mine.add(me);}
        }
        offset=Math.min(offset,Math.max(0,lines.size()-6));
        for(int i=offset;i<Math.min(lines.size(),offset+6);i++){
            int cy=y+187-23*(i-offset);String line=lines.get(i);boolean me=mine.get(i);
            int w=p.width(line,14)+18,left=me?right-13-w:x+13;
            p.rect(left,cy-11,w,22,9,me?0x205ed1:0x334667);
            p.text(line,left+9,cy,14,WHITE);
        }
        if(lines.isEmpty())p.mid("Say hi or send a reaction",x+145,y+126,15,0xc5d5ec);
        if(offset>0)p.mid("↑ Earlier messages",x+145,y+56,11,0x77ffce);
        p.dot(x+264,y+219,16,0x334667);
        p.mid("›",x+264,y+218,-22,WHITE);
        p.hit(x+246,y+201,36,36,()->reactionPage=(reactionPage+1)%quick.length);
        for(int i=0;i<quick[reactionPage].length;i++){
            int idx=quick[reactionPage][i],cx=x+25+40*i;
            EmojiArt.drawBlock(p.g,idx,cx,y+219,31);
            p.hit(cx-18,y+201,36,36,()->{
                if(!valid(p))return;
                String tag=EmojiArt.tag(idx);
                if(p.get(p.input).length()+tag.length()<=480)p.type(tag);
            });
        }
        p.field("chat."+to,"Message",x+10,y+244,199);
        p.button(p.drafts.waiting(to)?"…":"Send",x+214,y+246,66,38,BLUE,()->send(p));
    }
}
