package dev.pocket;

import java.util.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ThreadLocalRandom;
import static dev.pocket.ArcadeHub.*;

/** Seat numbers keep other invitees' contact IDs private. Only the host deals roles and tallies votes. */
final class Impostor extends ArcadeHub.Round {
    static final String[] WORDS={"Anvil","Minecart","Honeycomb","Pumpkin","Lantern","Emerald","Campfire","Compass",
        "Portal","Bucket","Waterfall","Turtle","Backpack","Scaffolding","Diamond","Snowball","Cactus","Ladder",
        "Volcano","Pickaxe","Iceberg","Dungeon","Mushroom","Furnace","Cave","Village","Bridge","Shield","Book","Fishing rod",
        "Crossbow","Saddle","Map","Compass rose","Paintbrush","Axe","Bow","Shovel","Clock","Trident","Boots","Helmet",
        "Shears","Bowl","Spyglass","Wings","Carrot on a stick","Flint and steel",
        "Jungle","Oasis","Nether fortress","Coral reef","Beach","Valley","Taiga","Swamp","Desert","Treehouse","Ravine",
        "Pyramid","Maze","Shipwreck","Stronghold","Island","Ruins","Harbor",
        "Bee","Magma","Thunderstorm","Spider","Parrot","Lava","Frog","Wolf","Amethyst","Bamboo","Panda","Melon",
        "Sugar cane","Snowflake","Glow squid","Rabbit","Coral","Firefly"};
    static final String[] THEMES={"Mixed bag","Gear & tools","Places","Nature"};
    // Keep the first thirty wire IDs stable when pairing with an earlier release.
    static final int[] BASE_THEMES={1,1,3,3,1,3,1,1,2,1,2,3,1,1,3,3,3,1,2,1,2,2,3,1,2,2,2,1,1,1};
    static int themeOf(int id){return id<30?BASE_THEMES[id]:1+(id-30)/18;}
    final Set<String> expanded=new HashSet<>();
    boolean advertised;
    int theme;
    int drawWord(){
        int limit=hosting&&!expanded.containsAll(seats.subList(1,seats.size()))?30:WORDS.length;
        int id;
        do id=ThreadLocalRandom.current().nextInt(limit);while(theme!=0&&themeOf(id)!=theme);
        return id;
    }
    void themeSelector(Phone p,int y,int width){
        int x=22;
        p.rect(x,y,width,40,12,CARD);
        p.mid("Deck  ·  "+THEMES[theme]+"  ›",x+width/2,y+20,-15,MINT);
        p.hit(x,y,width,40,()->{if(!guest&&phase<=LOBBY)theme=(theme+1)%THEMES.length;});
    }
    static final int SETUP=0,LOBBY=1,PASS=2,ROLE=3,CLUE=4,VOTE=5,RESULT=6;
    static final String FIELD="party.clue";
    static final int MINT=0x7bf2d2,PURPLE=0xc8adff;
    final List<String> seats=new ArrayList<>();
    final Map<String,Long> invited=new LinkedHashMap<>();
    final String[] clues=new String[5];
    final int[] votes={-1,-1,-1,-1,-1};
    final List<String> chat=new ArrayList<>();
    final double[] lastChat={-2,-2,-2,-2,-2};
    boolean hosting,guest,ballots,impostorWins,submitted,chatting;
    int phase,players=3,me,spy=-1,word=-1,offset;
    String warning="";
    double lastSent=-2;
    boolean privateRound(){return true;}
    boolean keepResult(){return true;}
    void init(Phone p){
        guest=!p.arcade.friend.isEmpty();
        phase=guest?LOBBY:SETUP;
        if(guest)p.arcade.ready=0;
    }
    String hud(){
        if(phase==LOBBY)return "Private room   •   "+(hosting?seats.size():players)+" seats";
        if(phase==SETUP)return "On one phone   •   3 to 5 players";
        return phase==RESULT?"The reveal":"Seat "+(me+1)+" of "+players+"     •     "+(ballots?"Ballot":"Secret clues");
    }
    String guide(){
        if(chatting)return "Room chat disappears at the end of play";
        return switch(phase){
            case SETUP,LOBBY->"Everyone gets the same word except one";
            case PASS,ROLE->"Keep your role hidden from other players";
            case CLUE->"Give a hint without saying the word";
            case VOTE->"Vote in secret  •  A tie favors the impostor";
            default->"A unique top vote catches the impostor";
        };
    }
    void host(Phone p){
        hosting=true;phase=LOBBY;seats.add("");players=1;
        p.arcade.account=p.net.accountEpoch;
        p.arcade.token=Long.toString(ThreadLocalRandom.current().nextLong(1,Long.MAX_VALUE),36);
    }
    void tell(Phone p,String who,String data){p.net.game(who,"ARCADE:"+p.arcade.token+":"+data);}
    void all(Phone p,String data){for(int i=1;i<seats.size();i++)tell(p,seats.get(i),"D:"+data);}
    boolean validLobby(Phone p){
        if(p.net.accountEpoch!=p.arcade.account||!p.net.online||p.now>=p.arcade.deadline)return false;
        if(phase==RESULT)return true;
        if(phase==LOBBY){
            invited.entrySet().removeIf(e->e.getValue()<p.now||!online(p,e.getKey()));
            if(seats.removeIf(n->!n.isEmpty()&&!online(p,n))){players=seats.size();all(p,"L"+players);}
        }else for(int i=1;i<seats.size();i++)if(!online(p,seats.get(i)))return false;
        return true;
    }
    void invite(Phone p,String name){
        if(!hosting||phase!=LOBBY||!online(p,name)||seats.contains(name)||invited.containsKey(name)||seats.size()+invited.size()>=5)return;
        invited.put(name,p.now+45000);tell(p,name,"I:9");
    }
    void packet(Phone p,String from,String op,String data){
        if(!hosting||done||phase==RESULT)return;
        if(phase==LOBBY){
            if(op.equals("D")&&"T1".equals(data)&&seats.contains(from))expanded.add(from);
            else if(op.equals("A")&&invited.getOrDefault(from,0L)>=p.now&&seats.size()<5&&!seats.contains(from)){
                invited.remove(from);seats.add(from);players=seats.size();all(p,"L"+players);
            }else if(op.equals("X")){expanded.remove(from);invited.remove(from);if(seats.remove(from)){players=seats.size();all(p,"L"+players);}}
            else if(op.equals("A")&&!seats.contains(from))tell(p,from,"X");
            return;
        }
        int seat=seats.indexOf(from);if(seat<1)return;
        if(op.equals("X")){p.arcade.leave(p);p.info("A player left the room");return;}
        if(!op.equals("D")||data.length()<2||data.length()>123)return;
        if(data.startsWith("C"))submit(p,seat,decode(data.substring(1)));
        else if(data.matches("V[0-4]"))vote(p,seat,data.charAt(1)-48);
        else if(data.startsWith("M"))comment(p,seat,decode(data.substring(1)));
    }
    static String encode(String text){return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));}
    static String decode(String value){
        try{
            if(value.length()>120)return "";
            String s=new String(Base64.getUrlDecoder().decode(value),StandardCharsets.UTF_8);
            return CommunityApps.clean(s,36)?s.strip():"";
        }catch(IllegalArgumentException ignored){return "";}
    }
    void receive(Phone p,String data){
        if(!guest||done||phase==RESULT)return;
        if(phase==LOBBY){
            if(data.matches("L[1-5]")){
                players=data.charAt(1)-48;
                if(!advertised){advertised=true;p.arcade.send(p,"D:T1");}
            }else if(data.matches("T[0-3]"))theme=data.charAt(1)-48;
            else if(data.matches("S[1-4][3-5][0-9]{1,2}")){
                int seat=data.charAt(1)-48,n=data.charAt(2)-48,id=Integer.parseInt(data.substring(3))-1;
                if(seat>=n||id>=WORDS.length)return;
                me=seat;players=n;word=id;phase=ROLE;p.ready=false;
            }
            return;
        }
        if(data.matches("[CM][0-4][A-Za-z0-9_-]{1,120}")){
            int seat=data.charAt(1)-48;String text=decode(data.substring(2));
            if(seat>=players||text.isBlank())return;
            if(data.charAt(0)=='C'){
                if(clues[seat]!=null)return;
                clues[seat]=text;if(clueCount()==players)beginVoting(p);
            }else if(ballots)append(seat,text);
        }else if(ballots&&data.matches("R[0-4][0-9]{2}[0-4]{3,5}")&&data.length()==4+players){
            int s=data.charAt(1)-48,w=Integer.parseInt(data.substring(2,4));
            if(s>=players||w>=WORDS.length)return;
            for(int i=0;i<players;i++)if(data.charAt(4+i)-48>=players||data.charAt(4+i)-48==i)return;
            spy=s;word=w;for(int i=0;i<players;i++)votes[i]=data.charAt(4+i)-48;
            reveal(p);
        }
    }
    void stop(Phone p){
        if(hosting&&p.arcade.account==p.net.accountEpoch){
            if(phase!=RESULT&&!done)for(int i=1;i<seats.size();i++)tell(p,seats.get(i),"X");
            for(String n:invited.keySet())tell(p,n,"X");
        }
        clear(p);
    }
    void clear(Phone p){
        p.inputs.remove(FIELD);if(p.input.equals(FIELD))p.input="";
        warning="";if(p.page.equals("Arcade")){p.select=false;p.ready=false;}
    }
    void deal(Phone p){
        if(players<3||players>5||phase>LOBBY||guest)return;
        clear(p);
        // Fresh per-deal randomness, independent of the public match token.
        spy=ThreadLocalRandom.current().nextInt(players);
        word=drawWord();
        if(hosting){
            for(String n:invited.keySet())tell(p,n,"X");invited.clear();
            if(theme!=0)all(p,"T"+theme);
            for(int i=1;i<players;i++)tell(p,seats.get(i),"D:S"+i+players+(i==spy?0:word+1));
        }
        phase=hosting?ROLE:PASS;
    }
    boolean hidden(){return guest?word<0:me==spy;}
    int clueCount(){int n=0;for(String s:clues)if(s!=null)n++;return n;}
    void beginVoting(Phone p){
        clear(p);ballots=true;submitted=false;
        if(!hosting&&!guest){me=0;phase=PASS;}else phase=VOTE;
    }
    void submit(Phone p,int seat,String text){
        if(clues[seat]!=null||text.isBlank()||ballots)return;
        clues[seat]=text;
        if(hosting)all(p,"C"+seat+encode(text));
        if(clueCount()==players)beginVoting(p);
        else if(!hosting&&!guest){me++;phase=PASS;}
    }
    void append(int seat,String text){
        chat.add((seat+1)+"   "+text);if(chat.size()>6)chat.remove(0);
    }
    void comment(Phone p,int seat,String text){
        if(!ballots||phase!=VOTE||text.isBlank()||time-lastChat[seat]<.85)return;
        lastChat[seat]=time;append(seat,text);all(p,"M"+seat+encode(text));
    }
    void enter(Phone p){
        if(!p.arcade.active()||(!chatting&&(phase!=CLUE||submitted)))return;
        String text=p.get(FIELD).strip();
        if(!CommunityApps.clean(text,36)||encode(text).length()>120){warning="Use a short clue (1–36 characters)";return;}
        if(chatting){
            if(time-lastSent<1)return;
            lastSent=time;clear(p);p.input=FIELD;
            if(hosting)comment(p,0,text);else p.arcade.send(p,"D:M"+encode(text));
            return;
        }
        if(!hidden()&&text.toLowerCase(Locale.ROOT).contains(WORDS[word].toLowerCase(Locale.ROOT))){
            warning="Do not give away the secret word";return;
        }
        clear(p);submitted=true;
        if(guest)p.arcade.send(p,"D:C"+encode(text));else submit(p,me,text);
    }
    void key(Phone p,int key){if(key==257)enter(p);}
    void vote(Phone p,int from,int target){
        if(!ballots||votes[from]>=0||target>=players||target<0||from==target)return;
        votes[from]=target;
        for(int i=0;i<players;i++)if(votes[i]<0){
            if(!hosting&&!guest){me++;phase=PASS;p.ready=false;}return;
        }
        if(hosting){
            StringBuilder result=new StringBuilder("R"+spy+(word<10?"0":"")+word);
            for(int i=0;i<players;i++)result.append(votes[i]);
            all(p,result.toString());
        }
        reveal(p);
    }
    int tally(int seat){int n=0;for(int i=0;i<players;i++)if(votes[i]==seat)n++;return n;}
    void reveal(Phone p){
        clear(p);phase=RESULT;chatting=false;impostorWins=false;
        for(int i=0;i<players;i++)if(i!=spy&&tally(i)>=tally(spy))impostorWins=true;
        won=guest||hosting?(spy==me)==impostorWins:!impostorWins;
        score=won?100:0;
    }
    void action(Phone p,String label,int y,Runnable run){
        p.rect(28,y,304,46,15,MINT);p.mid(label,180,y+23,-17,BG);
        p.hit(28,y,304,46,()->{if(p.arcade.active()&&p.arcade.round==this)run.run();});
    }
    void paint(Phone p){
        if(phase==SETUP){
            for(int i=0;i<players;i++)ArcadeArt.mob(p,180-(players-1)*26+i*52,203,i);
            p.mid("How many players?",180,275,-23,WHITE);
            for(int i=3;i<=5;i++){
                int n=i,x=40+(i-3)*96;
                p.rect(x,310,88,65,17,i==players?PURPLE:CARD);p.mid(""+i,x+44,342,-24,i==players?BG:WHITE);
                p.hit(x,310,88,65,()->players=n);
            }
            themeSelector(p,385,316);
            action(p,"Deal secret roles",436,()->deal(p));return;
        }
        if(phase==LOBBY){
            p.mid(hosting?"Invite friends":"Waiting for the host",180,146,-22,WHITE);
            p.mid(players+" of 5 joined   •   3 needed",180,179,15,MINT);
            if(!hosting){ArcadeArt.mob(p,180,304,3);p.mid("Look for your private role here",180,387,16,DIM);return;}
            var people=p.net.contacts.stream().filter(n->online(p,n)).sorted().toList();
            if(offset>=people.size())offset=0;
            for(int i=offset;i<Math.min(people.size(),offset+5);i++){
                int y=204+(i-offset)*46;String name=people.get(i);
                p.rect(22,y,316,42,12,CARD);p.text(p.fit(p.displayPeer(name),188,-15),35,y+21,-15,WHITE);
                p.right(seats.contains(name)?"Joined":invited.containsKey(name)?"Invited":"Invite",323,y+21,14,MINT);
                p.hit(22,y,316,42,()->invite(p,name));
            }
            themeSelector(p,441,people.size()>5?206:316);
            if(people.size()>5)pill(p,"More",236,441,102,DIM,()->offset=(offset+5)%people.size());
            if(players>=3)action(p,"Deal roles",505,()->deal(p));
            else p.mid("Invite at least two online friends",180,524,16,DIM);
            return;
        }
        if(phase==PASS){
            ArcadeArt.mob(p,180,212,me);
            p.mid("Pass to Player "+(me+1),180,284,-23,WHITE);
            p.mid(ballots?"Vote privately":"Only this player should look",180,321,16,DIM);
            action(p,ballots?"See clues":"Reveal my role",407,()->{phase=ballots?VOTE:ROLE;submitted=false;});return;
        }
        if(phase==ROLE){
            p.rect(24,176,312,193,21,CARD);
            p.mid("Deck  ·  "+THEMES[theme],180,147,-16,MINT);
            p.mid(hidden()?"YOU ARE THE":"SECRET WORD",180,222,-14,PURPLE);
            p.mid(hidden()?"Impostor":WORDS[word],180,272,!hidden()&&p.width(WORDS[word],-33)>288?-24:-33,WHITE);
            p.mid(hidden()?"Blend in. Invent a plausible clue.":"Think of a hint only insiders know.",180,319,15,DIM);
            action(p,"Hide role and write",414,()->{phase=CLUE;p.input=FIELD;});return;
        }
        if(phase==CLUE||chatting){
            if(submitted&&!chatting){p.mid("Clue locked",180,267,-26,WHITE);p.mid(clueCount()+" of "+players+" received",180,311,16,MINT);return;}
            if(chatting){
                p.mid("Room chat",180,146,-20,WHITE);
                for(int i=0;i<chat.size();i++)p.text(p.fit(chat.get(i),312,15),26,177+i*24,15,WHITE);
                p.text("Ask",24,329,-14,DIM);
                int step=275/players;
                for(int i=0;i<players;i++){
                    int n=i,x=64+i*step;
                    if(i==me)continue;
                    p.rect(x,310,step-6,36,10,CARD);p.mid("#"+(n+1),x+(step-6)/2,328,-16,MINT);
                    p.hit(x,310,step-6,36,()->{
                        if(chatting&&p.get(FIELD).isBlank()){p.inputs.put(FIELD,"#"+(n+1)+", explain your clue?");p.input=FIELD;}
                    });
                }
            }else{
                p.mid("Give a short clue",180,230,-24,WHITE);
                p.mid("Everyone will see it before voting.",180,272,15,DIM);
            }
            p.field(FIELD,chatting?"Comment to everyone":"Your clue",24,354,312);
            p.mid(warning.isEmpty()?"Up to 36 characters":warning,180,414,14,DIM);
            action(p,chatting?"Send to room":"Lock in clue",438,()->enter(p));
            if(chatting)action(p,"Return to vote",497,()->{clear(p);chatting=false;});return;
        }
        boolean result=phase==RESULT;
        p.mid(result?"Impostor was #"+(spy+1):submitted?"Vote locked":"Find the impostor",180,147,-22,WHITE);
        p.mid(result?"Secret word  •  "+WORDS[word]:submitted?"Waiting for the other votes":"Tap a clue to vote",180,176,14,PURPLE);
        for(int i=0;i<players;i++){
            int seat=i,y=199+i*55;
            p.rect(17,y,326,49,12,result&&i==spy?0x94344b:i==me&&!result?0x274a5a:CARD);
            p.text("#"+(i+1),31,y+24,-16,MINT);var lines=CreativeRound.wrap(p,clues[i],216,15);
            if(lines.size()==1)p.text(clues[i],65,y+24,15,WHITE);
            else if(lines.size()>=2){
                p.text(lines.get(0),65,y+14,15,WHITE);
                p.text(p.fit(clues[i].substring(lines.get(0).length()),216,15),65,y+34,15,WHITE);
            }
            if(result){
                p.dot(314,y+24,17,tally(i)>0?MINT:BG);
                p.mid(""+tally(i),314,y+24,-16,tally(i)>0?BG:DIM);
            }else p.right(i==me?"You":"›",329,y+24,-14,DIM);
            if(!result&&!submitted&&i!=me)p.hit(17,y,326,49,()->{
                if(phase!=VOTE||submitted||!p.arcade.active())return;
                submitted=true;p.ready=false;
                if(guest)p.arcade.send(p,"D:V"+seat);else vote(p,me,seat);
            });
        }
        if(result)p.mid("Votes received  •  Ties favor the impostor",180,482,13,DIM);
        if(result)action(p,impostorWins?"Impostor wins  ›":"Team wins  ›",499,()->finish(won,impostorWins?"Impostor wins":"Team wins"));
        else if(hosting||guest)action(p,"Room chat"+(chat.isEmpty()?"":"  •  "+chat.size()),499,()->{chatting=true;p.input=FIELD;});
    }
}
