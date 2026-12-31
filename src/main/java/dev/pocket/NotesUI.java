package dev.pocket;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import static dev.pocket.Display.*;

/** Local, explicitly saved notes. No note content or coordinates are sent to the relay. */
final class NotesUI {
    static final String TITLE="notes.title", BODY="notes.body", PREF="notes.data";
    // Assistant can return a full-length reply followed by a truncation marker.
    static final int MAX_NOTES=80, MAX_TITLE=80, MAX_BODY=AssistantUI.MAX_REPLY+1;
    // Modified UTF-8 uses up to 3 bytes per code unit, then Base64 adds a third.
    private static final int MAX_ENCODED=4*MAX_NOTES*(MAX_TITLE+MAX_BODY+96);
    static final int GOLD=0xc18b00;
    enum Kind { TEXT, TODO, LOCATION }
    record Note(String id,Kind kind,String title,String body,long updated,boolean done){}
    record Draft(Note original,Kind kind,boolean done,String title,String body,String focus,boolean select,int scroll){}
    private Note original;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault());
    private final List<Note> notes=new ArrayList<>();
    private boolean loaded,unreadable,confirmDelete,done;
    private String editing="",lastBody="";
    private Kind kind=Kind.TEXT;

    private void ensure(Phone p){
        if(loaded)return;
        loaded=true;
        String raw=p.album.get(PREF,"");
        if(raw.isEmpty())return;
        try{notes.addAll(decode(raw));}
        catch(IOException|RuntimeException e){unreadable=true;}
    }
    static String encode(List<Note> notes)throws IOException{
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(1);out.writeInt(notes.size());
            for(Note n:notes){
                out.writeUTF(n.id());out.writeByte(n.kind().ordinal());
                out.writeUTF(n.title());out.writeUTF(n.body());out.writeLong(n.updated());out.writeBoolean(n.done());
            }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    static List<Note> decode(String raw)throws IOException{
        // A malformed file is kept intact, rather than overwriting the user's stored notes.
        if(raw.length()>MAX_ENCODED)throw new IOException("Notes data is too large");
        List<Note> result=new ArrayList<>();
        Set<String> ids=new HashSet<>();
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(raw)))){
            if(in.readInt()!=1)throw new IOException("Unsupported notes format");
            int count=in.readInt();
            if(count<0||count>MAX_NOTES)throw new IOException("Invalid note count");
            for(int i=0;i<count;i++){
                String id=in.readUTF();int type=in.readUnsignedByte();String title=in.readUTF(),body=in.readUTF();
                long updated=in.readLong();boolean checked=in.readBoolean();
                if(id.length()>64||!ids.add(id)||type>=Kind.values().length||title.length()>MAX_TITLE||body.length()>MAX_BODY||updated<0)
                    throw new IOException("Invalid note");
                result.add(new Note(id,Kind.values()[type],title,body,updated,checked));
            }
            if(in.read()!=-1)throw new IOException("Unexpected notes data");
        }catch(IllegalArgumentException e){throw new IOException("Invalid notes data",e);}
        return result;
    }
    List<Note> entries(Phone p){ensure(p);return List.copyOf(notes);}
    private boolean persist(Phone p,List<Note> replacement){
        if(unreadable){p.info("Cannot change unreadable notes");return false;}
        try{
            String raw=encode(replacement);
            p.album.set(PREF,raw);
            notes.clear();notes.addAll(replacement);return true;
        }catch(IOException e){p.info("Could not save notes");return false;}
    }
    void draftAssistant(Phone p,String title,String answer){
        if(answer.length()>MAX_BODY||title.length()>MAX_TITLE){p.info("Answer too long for one note");return;}
        ensure(p);openEditor(p,null,Kind.TEXT);
        if(p.page.equals("Edit Note")){p.inputs.put(TITLE,title);p.inputs.put(BODY,answer);p.input=BODY;p.select=false;}
    }
    Draft snapshot(Phone p){
        return new Draft(original,kind,done,p.get(TITLE),p.get(BODY),p.input,p.select,p.scroll);
    }
    void restore(Phone p,Draft draft){
        // The same note may have been updated or deleted while a second editor was open.
        original=draft.original();
        if(original!=null&&!notes.contains(original)){
            original=null;
            p.info("Note changed. Save this draft as a new note.");
        }
        editing=original==null?"":original.id();
        kind=draft.kind();done=draft.done();confirmDelete=false;
        p.inputs.put(TITLE,draft.title());p.inputs.put(BODY,draft.body());
        lastBody=draft.body();p.input=draft.focus();p.select=draft.select();p.scroll=draft.scroll();
    }
    private void openEditor(Phone p,Note n,Kind k){
        if(unreadable){p.info("Cannot read your notes");return;}
        if(n==null&&notes.size()>=MAX_NOTES){p.info("Delete an old note first");return;}
        String xyz="";
        if(n==null&&k==Kind.LOCATION){
            xyz=Objects.toString(p.location.get(),"");
            if(xyz.isBlank()){p.info("No current world location");return;}
        }
        original=n;editing=n==null?"":n.id(); kind=n==null?k:n.kind(); done=n!=null&&n.done();confirmDelete=false;
        p.inputs.put(TITLE,n==null?(k==Kind.LOCATION?"Saved location":""):n.title());
        p.inputs.put(BODY,n==null?xyz:n.body());
        lastBody=p.get(BODY); p.open("Edit Note");p.input=n==null&&k!=Kind.LOCATION?TITLE:BODY;p.select=false;
    }
    private void clearEditor(Phone p){
        p.inputs.remove(TITLE);p.inputs.remove(BODY);p.input="";p.select=false;confirmDelete=false;original=null;editing="";
    }
    private void cancel(Phone p){clearEditor(p);p.back();}
    private void save(Phone p){
        String title=p.get(TITLE).strip(),body=p.get(BODY);
        if(title.isEmpty()&&body.isBlank()){p.info("Enter a title or note");return;}
        if(title.isEmpty())title=kind==Kind.TODO?"To-do":kind==Kind.LOCATION?"Saved location":"Untitled";
        List<Note> next=new ArrayList<>(notes);
        if(!editing.isEmpty())next.removeIf(n->n.id().equals(editing));
        else if(next.size()>=MAX_NOTES){p.info("Delete an old note first");return;}
        next.add(0,new Note(editing.isEmpty()?UUID.randomUUID().toString():editing,kind,title,body,System.currentTimeMillis(),done));
        if(persist(p,next)){clearEditor(p);p.back();p.ping(1);}
    }
    private void remove(Phone p){
        List<Note> next=new ArrayList<>(notes);next.removeIf(n->n.id().equals(editing));
        if(persist(p,next)){clearEditor(p);p.back();}
    }
    private void complete(Phone p,Note n){
        List<Note> next=new ArrayList<>(notes);int i=next.indexOf(n);
        if(i>=0){next.set(i,new Note(n.id(),n.kind(),n.title(),n.body(),System.currentTimeMillis(),!n.done()));persist(p,next);}
    }
    void enter(Phone p){
        if(confirmDelete)return;
        if(TITLE.equals(p.input)){p.input=BODY;p.select=false;}
        else if(BODY.equals(p.input))save(p);
        else p.input="";
    }
    void draw(Phone p){
        ensure(p);
        if("Edit Note".equals(p.page)){editor(p);return;}
        list(p);
    }
    private void list(Phone p){
        AppPanel.title(p,"Notes");
        p.right("On this device",340,90,13,p.sub);
        if(unreadable){
            AppPanel.empty(p,"Notes",224,"Can’t read notes","Your saved notes are still here.","Pocket hasn’t changed the file.");return;
        }
        int gold=p.dark?0xffce48:0x8b5e00;
        p.rect(16,113,328,44,14,p.tile);
        String[] labels={"+ Note","+ To-do","+ XYZ"};
        for(int i=0;i<3;i++){
            int left=16+i*109;Kind k=Kind.values()[i];
            if(i>0)p.rect(left,124,1,22,0,p.line);
            p.mid(labels[i],left+54,135,-16,gold);
            p.hit(left,113,109,44,()->openEditor(p,null,k));
        }
        if(notes.isEmpty()){
            p.scroll=p.limit=0;
            AppPanel.empty(p,"Notes",270,"No notes yet","Tap + Note to start writing, or use","+ XYZ to save your current location.");
            return;
        }
        p.text("Saved",19,185,-19,p.ink);
        p.right(notes.size()==1?"1 note":notes.size()+" notes",339,186,14,p.sub);
        int top=206,bottom=607,row=66;
        AppPanel.group(p,top,bottom,notes.size(),row,(i,y)->{
            Note n=notes.get(i);int left=62;
            if(i>0)p.rect(left,y,282,1,0,p.line);
            if(n.kind()==Kind.TODO)check(p,39,y+33,n.done());
            else if(n.kind()==Kind.LOCATION){
                p.dot(39,y+30,8,gold);p.dot(39,y+30,3,p.tile);
                p.g.setColor(new Color(gold));p.g.fillPolygon(new int[]{32,46,39},new int[]{y+34,y+34,y+44},3);
            }else{
                p.rect(30,y+23,18,20,4,gold);p.rect(32,y+28,14,13,2,p.tile);
                p.rect(34,y+31,10,1,0,gold);p.rect(34,y+35,7,1,0,gold);
            }
            String date=DATE.format(Instant.ofEpochMilli(n.updated()));
            p.text(p.fit(n.title(),259-p.width(date,13),-16),left,y+22,-16,n.done()?p.sub:p.ink);
            p.right(date,328,y+22,13,p.sub);
            String preview=n.body().replace('\n',' ').strip();
            p.text(p.fit(preview.isEmpty()?(n.kind()==Kind.TODO?(n.done()?"Completed":"To-do"):"Empty note"):preview,265,14),left,y+44,14,p.sub);
            AppPanel.tap(p,16,y,328,row,top,bottom,()->openEditor(p,n,n.kind()));
            if(n.kind()==Kind.TODO)AppPanel.tap(p,16,y,46,row,top,bottom,()->complete(p,n));
        });
    }
    private void editor(Phone p){
        p.title(editing.isEmpty()?"New note":"Edit note");
        AppPanel.link(p,"Save",338,54,p.dark?0xffce48:0x8b5e00,()->save(p));
        p.text(switch(kind){case TEXT->"NOTE";case TODO->"TO-DO";case LOCATION->"COORDINATES";},20,99,-12,p.sub);
        p.field(TITLE,"Title",16,112,328);
        int top=171,bottom=kind==Kind.TEXT?538:493;
        body(p,top,bottom);
        if(kind==Kind.TODO){
            p.rect(16,508,328,42,12,p.tile);check(p,37,529,done);
            p.text(done?"Completed":"Mark complete",57,529,16,p.ink);p.hit(16,508,328,42,()->done=!done);
        }else if(kind==Kind.LOCATION){
            AppPanel.action(p,"Update current XYZ",16,511,328,p.accent,()->{
                String xyz=Objects.toString(p.location.get(),"");
                if(xyz.isBlank())p.info("No current world location");else p.inputs.put(BODY,xyz);
            });
        }
        AppPanel.action(p,"Cancel",16,565,154,p.sub,()->cancel(p));
        if(!editing.isEmpty())AppPanel.action(p,"Delete",190,565,154,p.dark?0xff8079:0xc1272d,()->confirmDelete=true);
        else p.right("On this device",336,587,13,p.sub);
        if(confirmDelete){
            p.hits.clear();p.tint(0,26,360,597,0,BLACK,125);
            p.rect(25,232,310,156,18,p.tile);
            p.mid("Delete this note?",180,260,-20,p.ink);
            p.mid("This removes the locally saved note.",180,286,13,p.sub);
            p.button("Keep",42,326,127,39,0x747480,()->confirmDelete=false);
            p.button("Delete",191,326,127,39,RED,()->remove(p));
        }
    }
    private void body(Phone p,int top,int bottom){
        String value=p.get(BODY);boolean active=BODY.equals(p.input);
        List<String> lines=wrap(p,value,296,16);
        int visible=bottom-top-22,content=lines.size()*21;
        p.limit=Math.max(0,content-visible);
        if(active&&!lastBody.equals(value))p.scroll=p.limit;
        p.scroll=Math.clamp(p.scroll,0,p.limit);lastBody=value;
        p.rect(16,top,328,bottom-top,12,active?BLUE:p.line);
        p.rect(18,top+2,324,bottom-top-4,10,p.tile);
        Shape old=p.g.getClip();p.g.clipRect(25,top+8,306,bottom-top-16);
        if(active&&p.select&&!value.isEmpty())p.tint(26,top+8,304,bottom-top-16,4,BLUE,44);
        if(value.isEmpty())p.text(kind==Kind.TODO?"Add details…":"Write a note…",31,top+20,16,p.sub);
        else for(int i=0;i<lines.size();i++)p.text(lines.get(i),31,top+20+i*21-p.scroll,16,p.ink);
        if(active&&p.now%1050<620){
            String last=lines.getLast();int x=31+p.width(last,16),y=top+10+(lines.size()-1)*21-p.scroll;
            p.rect(x,y,2,20,0,BLUE);
        }
        p.g.setClip(old);
        p.hit(16,top,328,bottom-top,()->{p.input=BODY;p.select=false;});
        p.right(value.length()+"/"+MAX_BODY,337,bottom+10,10,p.sub);
    }
    static List<String> wrap(Phone p,String value,int width,int font){
        List<String> lines=new ArrayList<>();
        for(String paragraph:value.split("\n",-1)){
            String current="";
            for(int at=0;at<paragraph.length();){
                int cp=paragraph.codePointAt(at);at+=Character.charCount(cp);
                String next=current+Character.toString(cp);
                if(!current.isEmpty()&&p.width(next,font)>width){
                    int space=current.lastIndexOf(' ');
                    if(space>0){lines.add(current.substring(0,space));current=current.substring(space+1)+Character.toString(cp);}
                    else {lines.add(current);current=Character.toString(cp);}
                }else current=next;
            }
            lines.add(current);
        }
        return lines;
    }
    private static void check(Phone p,int x,int y,boolean checked){
        p.dot(x,y,11,checked?GOLD:(p.dark?0x96969c:0x8d8d94));if(!checked)p.dot(x,y,8,p.tile);
        else{Graphics2D q=(Graphics2D)p.g.create();q.setColor(Color.WHITE);q.setStroke(new BasicStroke(2.1f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));q.drawLine(x-4,y,x-1,y+4);q.drawLine(x-1,y+4,x+5,y-4);q.dispose();}
    }
    static BufferedImage icon(){
        BufferedImage b=canvas(192,192);Graphics2D q=b.createGraphics();
        q.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        q.setColor(new Color(0xfff9e9));q.fillRoundRect(0,0,192,192,44,44);
        q.setClip(0,0,192,62);q.setColor(new Color(0xf2bf29));q.fillRoundRect(0,0,192,192,44,44);q.setClip(null);
        q.setColor(new Color(0xd7c8a0));q.setStroke(new BasicStroke(3));for(int y=87;y<176;y+=25)q.drawLine(24,y,168,y);
        q.setColor(new Color(0xe4ab09));q.setStroke(new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));q.drawLine(29,33,37,41);q.drawLine(37,41,53,22);q.dispose();return b;
    }
}
