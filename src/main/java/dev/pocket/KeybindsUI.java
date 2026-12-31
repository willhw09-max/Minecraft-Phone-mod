package dev.pocket;

import java.awt.Shape;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A view of the client's current controls. The screen never owns a second set of shortcuts. */
final class KeybindsUI {
    record Binding(String id,String group,String title,String key,String defaultKey,boolean pocket) {}
    record Key(String id,String label) {}
    interface Backend {
        List<Binding> bindings();
        List<Key> keys();
        boolean assign(String actionId,String keyId);
    }

    private static final String SEARCH="keybinds.search",KB="key.keyboard.";
    private static final int BOTTOM=610,TOP=178,ROW=46;
    private static final String[] TABS={"Actions","Keyboard","Unused"};
    private enum Use { FREE,POCKET,OTHER,CONFLICT }
    private static final class Controls {
        final Map<String,Key> keys=new LinkedHashMap<>();
        final Map<String,Binding> actions=new LinkedHashMap<>();
        private final Map<String,List<Binding>> used=new HashMap<>();
        Controls(Backend backend){
            for(Key key:backend.keys())if(valid(key.id))keys.put(key.id,key);
            for(Binding b:backend.bindings()){
                if(b.pocket)actions.put(b.id,b);
                if(valid(b.key))used.computeIfAbsent(b.key,k->new ArrayList<>()).add(b);
            }
        }
        private static boolean valid(String key){
            return key!=null&&!key.isEmpty()&&!key.equals(KB+"unknown")&&!key.equals(KB+"escape");
        }
        List<Binding> uses(String key){return used.getOrDefault(key,List.of());}
        Use state(String key){
            var owners=uses(key);
            if(owners.isEmpty())return Use.FREE;
            // Vanilla deliberately shares some defaults (e.g. F3 and modified debug
            // controls). Show their owners, just as Controls does, without a false alarm.
            if(owners.size()>1&&owners.stream().anyMatch(b->b.pocket||!b.key.equals(b.defaultKey)))return Use.CONFLICT;
            return owners.getFirst().pocket?Use.POCKET:Use.OTHER;
        }
        String label(String id){
            if(id.isEmpty())return "Unbound";
            Key key=keys.get(id);
            return key==null?id.replace(KB,"").replace('.',' '):key.label;
        }
    }

    private Backend backend;
    private int tab,layout,returnScroll,actionScroll;
    private String inspect="",action="",candidate,lastQuery="";
    private boolean pickingAction;

    void attach(Backend backend){this.backend=backend;}
    boolean listening(){return !action.isEmpty()&&candidate==null;}
    private static boolean interactive(Phone p){
        return p.page.equals("Keybinds")&&!p.net.incoming&&!p.alarm&&!p.shell.guarded(p)&&!p.links.visible();
    }
    private void unfocus(Phone p){
        if(p.input.equals(SEARCH)){p.input="";p.select=false;}
        p.scroll=p.limit=0;p.ready=false;
    }
    void leave(Phone p){
        unfocus(p);inspect=action="";candidate=null;pickingAction=false;
        tab=layout=returnScroll=actionScroll=0;lastQuery="";p.inputs.remove(SEARCH);
    }
    boolean back(Phone p){
        if(candidate!=null&&!pickingAction){candidate=null;unfocus(p);return true;}
        if(!action.isEmpty()){
            action="";candidate=null;unfocus(p);p.scroll=actionScroll;return true;
        }
        if(pickingAction){pickingAction=false;unfocus(p);p.inputs.remove(SEARCH);return true;}
        if(!inspect.isEmpty()){inspect="";unfocus(p);p.scroll=returnScroll;return true;}
        return false;
    }
    /** Called before Minecraft's normal phone hotkeys. Escape cancels instead of binding itself. */
    boolean capture(Phone p,String keyId){
        if(action.isEmpty()||!interactive(p))return false;
        if(keyId==null||keyId.isEmpty()||keyId.equals(KB+"escape")){back(p);return true;}
        // Key repeat while reviewing a proposal must not change it or close Pocket.
        if(candidate!=null)return true;
        if(!Controls.valid(keyId)){p.info("Try a different key.");return true;}
        review(p,keyId);
        return true;
    }
    private void review(Phone p,String key){unfocus(p);candidate=key;}
    private void edit(Phone p,Binding b){
        actionScroll=p.scroll;unfocus(p);action=b.id;
        candidate=pickingAction?inspect:null;
    }
    private void inspect(Phone p,String key){
        returnScroll=p.scroll;unfocus(p);inspect=key;
    }
    private void assign(Phone p,Binding shown,String key,List<Binding> owners,String label){
        if(!interactive(p)||!action.equals(shown.id)||!key.equals(candidate))return;
        // An options reload or a mod registering a new control can invalidate a warning.
        Controls live=new Controls(backend);
        if(!shown.equals(live.actions.get(action))||!owners.equals(live.uses(key))||!label.equals(live.label(key))){
            p.info("Controls changed. Check the key again.");return;
        }
        if(!key.equals(shown.key)&&!backend.assign(action,key)){
            p.info("Couldn’t save this key. Try another.");return;
        }
        boolean fromKey=!inspect.isEmpty();
        action=inspect="";candidate=null;unfocus(p);
        if(pickingAction)p.inputs.remove(SEARCH);
        pickingAction=false;p.scroll=fromKey?returnScroll:actionScroll;
    }

    void draw(Phone p){
        if(backend==null){
            p.title("Keybinds");
            AppPanel.empty(p,"Keybinds",205,"Controls unavailable","Open Pocket in Minecraft to edit keys.","");
            return;
        }
        var live=new Controls(backend);
        if(!action.isEmpty()){
            Binding b=live.actions.get(action);
            if(b!=null){
                if(candidate==null)editor(p,live,b);else confirmation(p,live,b);
                return;
            }
            action="";candidate=null;unfocus(p);
        }
        if(pickingAction){
            p.title("Choose an action");
            p.mid(p.fit("Assign "+live.label(inspect)+" to",320,16),180,99,16,p.sub);
            actions(p,live);return;
        }
        if(!inspect.isEmpty()){details(p,live);return;}
        p.title("Keybinds");
        AppPanel.tabs(p,77,TABS,tab,n->{unfocus(p);tab=n;});
        switch(tab){
            case 0 -> actions(p,live);
            case 1 -> {
                p.mid("Tap a key to see what it does.",180,151,16,p.ink);
                keyboard(p,live);
                int count=(int)live.keys.keySet().stream().filter(k->live.state(k)==Use.FREE).count();
                p.mid(count+(count==1?" unused key":" unused keys"),180,532,-18,p.ink);
                p.mid("Based on Minecraft’s registered controls.",180,559,14,p.sub);
            }
            case 2 -> unused(p,live);
        }
    }

    private void actions(Phone p,Controls live){
        String query=p.get(SEARCH).strip().toLowerCase(Locale.ROOT);
        if(!query.equals(lastQuery)){p.scroll=0;lastQuery=query;}
        p.field(SEARCH,"Search actions or apps",16,127,query.isEmpty()?328:282);
        if(!query.isEmpty()){
            p.dot(323,148,11,p.sub);p.mid("×",323,147,-18,p.paper);
            p.hit(300,126,44,44,()->{p.inputs.remove(SEARCH);p.input=SEARCH;p.select=false;});
        }
        Map<String,List<Binding>> groups=new LinkedHashMap<>();
        int total=0;
        for(var b:live.actions.values()){
            String status=live.state(b.key)==Use.CONFLICT?" conflict":"";
            if(!query.isEmpty()&&!(b.group+" "+b.title+" "+live.label(b.key)+status).toLowerCase(Locale.ROOT).contains(query))continue;
            groups.computeIfAbsent(b.group,g->new ArrayList<>()).add(b);total+=ROW;
        }
        if(groups.isEmpty()){
            p.scroll=p.limit=0;
            p.mid("No matching actions",180,286,-19,p.ink);
            p.mid("Try an app name or “unbound”.",180,314,15,p.sub);return;
        }
        total+=groups.size()*37;
        p.limit=Math.max(0,total-(BOTTOM-TOP));p.scroll=Math.clamp(p.scroll,0,p.limit);
        Shape clip=p.g.getClip();p.g.clipRect(0,TOP,360,BOTTOM-TOP);
        int y=TOP-p.scroll;
        for(var group:groups.entrySet()){
            if(y>=BOTTOM)break;
            int height=ROW*group.getValue().size();
            if(y+height+27>TOP){
                p.text(p.fit(group.getKey().toUpperCase(Locale.ROOT),308,-12),26,y+12,-12,p.sub);
                p.rect(16,y+27,328,height,14,p.tile);
                int yy=y+27;
                for(var b:group.getValue()){
                    if(yy>=BOTTOM)break;
                    if(yy+ROW>TOP){
                        if(yy>y+27)p.rect(30,yy,314,1,0,p.line);
                        boolean clash=live.state(b.key)==Use.CONFLICT;
                        String label=p.fit((clash?"!  ":"")+live.label(b.key),94,-14);
                        int width=Math.max(34,p.width(label,-14)+18);
                        int color=clash?tone(p,Use.CONFLICT):p.accent;
                        if(!b.key.isEmpty())p.tint(315-width,yy+9,width,28,8,color,32);
                        p.mid(label,315-width/2,yy+23,b.key.isEmpty()?14:-14,b.key.isEmpty()?p.sub:color);
                        p.text(p.fit(b.title,276-width,16),30,yy+23,16,p.ink);
                        AppPanel.chevron(p,329,yy+23);
                        AppPanel.tap(p,16,yy,328,ROW,TOP,BOTTOM,()->edit(p,b));
                    }
                    yy+=ROW;
                }
            }
            y+=height+37;
        }
        p.g.setClip(clip);
        if(p.limit>0){
            int h=Math.max(18,(BOTTOM-TOP)*(BOTTOM-TOP)/total);
            p.tint(351,TOP+(BOTTOM-TOP-h)*p.scroll/p.limit,3,h,2,p.sub,100);
        }
    }
    private void unused(Phone p,Controls live){
        List<Key> free=live.keys.values().stream().filter(k->live.state(k.id)==Use.FREE).toList();
        p.text(free.size()+(free.size()==1?" unused key":" unused keys"),19,143,-17,p.ink);
        p.text("No registered controls use these keys.",19,166,14,p.sub);
        if(free.isEmpty())p.mid("All listed keys are in use.",180,288,16,p.sub);
        AppPanel.group(p,186,BOTTOM,free.size(),ROW,(i,y)->{
            Key k=free.get(i);
            if(i>0)p.rect(30,y,314,1,0,p.line);
            p.text(p.fit(k.label,196,-15),30,y+23,-15,p.ink);
            p.right("Assign",314,y+23,15,p.accent);AppPanel.chevron(p,329,y+23);
            AppPanel.tap(p,16,y,328,ROW,186,BOTTOM,()->{
                inspect(p,k.id);pickingAction=true;p.inputs.remove(SEARCH);
            });
        });
    }

    private static int tone(Phone p,Use state){
        return switch(state){
            case FREE -> p.dark?0x5ce3a0:0x086a41;
            case POCKET -> p.dark?0x77baff:0x065bb6;
            case OTHER -> p.dark?0xffbb66:0x934800;
            case CONFLICT -> p.dark?0xff8686:0xb32632;
        };
    }
    private record Board(String title,List<List<Key>> rows) {}
    private static void grid(List<Board> boards,String title,List<Key> keys,int columns){
        for(int i=0;i<keys.size();){
            List<List<Key>> rows=new ArrayList<>();
            for(int n=0;n<5&&i<keys.size();n++){
                int end=Math.min(i+columns,keys.size());
                rows.add(keys.subList(i,end));i=end;
            }
            boards.add(new Board(title,rows));
        }
    }
    private static List<Board> boards(Controls live){
        List<Board> pages=new ArrayList<>();
        List<List<Key>> primary=new ArrayList<>();
        var others=new LinkedHashMap<>(live.keys);
        for(String row:List.of("1234567890","qwertyuiop","asdfghjkl","zxcvbnm","tab space enter")){
            List<Key> keys=new ArrayList<>();
            for(String s:row.split(row.contains(" ")?" ":"")){
                Key item=others.remove(KB+s);if(item!=null)keys.add(item);
            }
            if(!keys.isEmpty())primary.add(keys);
        }
        if(!primary.isEmpty())pages.add(new Board("Main keys",primary));
        var extra=new ArrayList<Key>();var function=new ArrayList<Key>();var pad=new ArrayList<Key>();var mouse=new ArrayList<Key>();
        for(Key k:others.values()){
            if(k.id.startsWith("key.mouse."))mouse.add(k);
            else if(k.id.startsWith(KB+"keypad."))pad.add(k);
            else if(k.id.startsWith(KB+"f")&&k.id.length()>KB.length()+1&&Character.isDigit(k.id.charAt(KB.length()+1)))function.add(k);
            else extra.add(k);
        }
        grid(pages,"Other keys",extra,4);grid(pages,"Function keys",function,5);
        grid(pages,"Number pad",pad,4);grid(pages,"Mouse buttons",mouse,2);
        return pages;
    }
    private void keyboard(Phone p,Controls live){
        p.limit=p.scroll=0;
        List<Board> pages=boards(live);
        if(pages.isEmpty()){p.mid("No keys available",180,273,16,p.sub);return;}
        layout=Math.clamp(layout,0,pages.size()-1);
        Board board=pages.get(layout);
        p.rect(16,183,328,40,11,p.tile);
        p.mid(board.title+"   "+(layout+1)+" / "+pages.size(),180,203,-15,p.ink);
        if(pages.size()>1){
            p.mid("‹",42,201,-26,p.accent);p.mid("›",318,201,-26,p.accent);
            p.hit(16,182,68,42,()->layout=Math.floorMod(layout-1,pages.size()));
            p.hit(276,182,68,42,()->layout=(layout+1)%pages.size());
        }
        int y=236;
        for(List<Key> row:board.rows){
            int n=row.size(),spacing=Math.min(328/n,n>4?44:164),left=180-spacing*n/2;
            for(int i=0;i<n;i++){
                Key key=row.get(i);
                int x=left+i*spacing,mid=x+spacing/2;
                Use state=live.state(key.id);int color=tone(p,state);
                p.rect(x+2,y,spacing-4,37,8,p.tile);
                p.tint(x+2,y,spacing-4,37,8,color,p.dark?38:26);
                int size=p.width(key.label,-15)>spacing-10?-12:-15;
                p.mid(p.fit(key.label,spacing-9,size),mid,y+18,size,color);
                if(state==Use.CONFLICT)p.dot(x+spacing-6,y+5,3,color);
                p.hit(x,y-2,spacing,41,()->{
                    if(listening())review(p,key.id);else inspect(p,key.id);
                });
            }
            y+=43;
        }
        int x=20;
        for(Use state:Use.values()){
            String label=switch(state){case FREE->"Free";case POCKET->"Pocket";case OTHER->"Other";case CONFLICT->"Conflict";};
            p.dot(x+5,475,5,tone(p,state));p.text(label,x+16,475,13,p.ink);
            x+=switch(state){case FREE->68;case POCKET->86;default->80;};
        }
    }
    private void editor(Phone p,Controls live,Binding b){
        p.title("Choose a key");
        p.mid(p.fit(b.title,316,-21),180,99,-21,p.ink);
        p.mid(p.fit(b.group+"   ·   "+live.label(b.key),308,14),180,126,14,p.sub);
        p.mid("Press a key or tap one below.",180,156,16,p.ink);
        keyboard(p,live);
        p.mid("Esc cancels. Use the arrows for more keys.",180,512,14,p.sub);
        int red=tone(p,Use.CONFLICT);
        if(!b.key.isEmpty())AppPanel.action(p,"Unbind",16,550,159,red,()->review(p,""));
        else {p.rect(16,550,159,44,13,p.tile);p.mid("Unbound",95,572,15,p.sub);}
        if(!b.key.equals(b.defaultKey))AppPanel.action(p,"Reset",185,550,159,p.accent,()->review(p,b.defaultKey));
        else {p.rect(185,550,159,44,13,p.tile);p.mid("Default",264,572,15,p.sub);}
    }
    private void owners(Phone p,List<Binding> list,int top,boolean editable){
        AppPanel.group(p,top,504,list.size(),56,(i,y)->{
            Binding b=list.get(i);
            if(i>0)p.rect(30,y,314,1,0,p.line);
            p.text(p.fit(b.title,272,-15),30,y+18,-15,p.ink);
            p.text(p.fit((b.pocket?"Pocket   ·   ":"")+b.group,277,13),30,y+39,13,p.sub);
            if(editable&&b.pocket){
                AppPanel.chevron(p,327,y+28);
                AppPanel.tap(p,16,y,328,56,top,504,()->edit(p,b));
            }
        });
    }
    private void details(Phone p,Controls live){
        p.title("Key details");
        var list=live.uses(inspect);
        p.mid(p.fit(live.label(inspect),314,-26),180,119,-26,p.ink);
        String status=switch(live.state(inspect)){
            case FREE -> "Available";case OTHER -> "In use";case POCKET -> "Pocket";case CONFLICT -> "Conflict";
        };
        p.mid(status,180,154,-16,tone(p,live.state(inspect)));
        if(list.isEmpty())p.mid("No registered controls use this key.",180,246,15,p.sub);
        else p.text("Assigned to",20,201,-15,p.sub);
        owners(p,list,222,true);
        p.button("Choose an action",16,550,328,46,Display.BLUE,()->{
            unfocus(p);pickingAction=true;p.inputs.remove(SEARCH);
        });
    }
    private void confirmation(Phone p,Controls live,Binding b){
        p.title("Review change");
        String key=candidate,label=live.label(key);
        List<Binding> owners=live.uses(key);
        boolean same=b.key.equals(key),clash=!owners.isEmpty()&&!same;
        p.mid(p.fit(b.title,324,-21),180,102,-21,p.ink);
        p.mid(p.fit(b.group,316,14),180,130,14,p.sub);
        p.rect(16,163,328,86,14,p.tile);
        p.mid("Current",95,187,14,p.sub);p.mid("New",265,187,14,p.sub);
        p.mid(p.fit(live.label(b.key),130,-17),95,217,-17,p.ink);
        p.mid("→",180,211,-24,p.sub);
        p.mid(p.fit(label,130,-17),265,217,-17,clash?tone(p,Use.CONFLICT):p.accent);
        if(clash||same&&owners.size()>1){
            List<Binding> other=owners.stream().filter(o->!o.equals(b)).toList();
            boolean pocketOnly=other.stream().allMatch(Binding::pocket);
            p.text(same?"Also assigned to":"This key is in use",18,282,-18,tone(p,Use.CONFLICT));
            p.text(pocketOnly?"Pocket runs one matching shortcut.":"These controls will keep the key.",18,308,15,p.ink);
            p.text(pocketOnly?"If two actions tie, neither runs.":"They may run at the same time.",18,329,15,p.ink);
            owners(p,other,352,false);
        }else{
            p.scroll=p.limit=0;
            p.mid(same?"Already set.":key.isEmpty()?"This shortcut will be off.":"No other controls use this key.",180,305,-16,p.ink);
            if(!same)p.mid("This also changes Minecraft’s Controls.",180,337,14,p.sub);
        }
        AppPanel.action(p,"Cancel",16,550,130,p.ink,()->back(p));
        p.button(same?"Done":clash?"Use anyway":key.isEmpty()?"Unbind":"Assign",155,550,189,44,
            clash?0xb32632:Display.BLUE,()->assign(p,b,key,owners,label));
    }
}
