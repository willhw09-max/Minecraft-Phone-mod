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
    static final int MAX_NOTES=80, MAX_TITLE=80, MAX_BODY=1200;
    static final int GOLD=0xc18b00;
    enum Kind { TEXT, TODO, LOCATION }
    record Note(String id,Kind kind,String title,String body,long updated,boolean done){}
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
        if(raw.length()>600_000)throw new IOException("Notes data is too large");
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
        ensure(p);openEditor(p,null,Kind.TEXT);
        if(p.page.equals("Edit Note")){p.inputs.put(TITLE,title.substring(0,Math.min(MAX_TITLE,title.length())));p.inputs.put(BODY,answer.substring(0,Math.min(MAX_BODY,answer.length())));p.input=BODY;p.select=false;}
    }
    private void openEditor(Phone p,Note n,Kind k){
        if(unreadable){p.info("Cannot read your notes");return;}
        if(n==null&&notes.size()>=MAX_NOTES){p.info("Delete an old note first");return;}
        String xyz="";
        if(n==null&&k==Kind.LOCATION){
            xyz=Objects.toString(p.location.get(),"");
            if(xyz.isBlank()){p.info("No current world location");return;}
        }
        editing=n==null?"":n.id(); kind=n==null?k:n.kind(); done=n!=null&&n.done();confirmDelete=false;
        p.inputs.put(TITLE,n==null?(k==Kind.LOCATION?"Saved location":""):n.title());
        p.inputs.put(BODY,n==null?xyz:n.body());
        lastBody=p.get(BODY); p.open("Edit Note");p.input=n==null&&k!=Kind.LOCATION?TITLE:BODY;p.select=false;
    }
    private void clearEditor(Phone p){
        p.inputs.remove(TITLE);p.inputs.remove(BODY);p.input="";p.select=false;confirmDelete=false;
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
        p.title("Notes");
        p.text("On this device only",20,91,12,p.sub);
        if(unreadable){
            p.mid("Notes could not be read",180,260,-19,p.ink);
            p.mid("Original data has not been changed.",180,289,14,p.sub);return;
        }
        p.button("+ Note",16,110,102,37,GOLD,()->openEditor(p,null,Kind.TEXT));
        p.button("+ To-do",129,110,102,37,GOLD,()->openEditor(p,null,Kind.TODO));
        p.button("+ XYZ",242,110,102,37,GOLD,()->openEditor(p,null,Kind.LOCATION));
        p.text(notes.size()+" notes",20,165,-13,p.sub);
        int top=181,bottom=610,row=68;
        p.limit=Math.max(0,notes.size()*row-(bottom-top));p.scroll=Math.clamp(p.scroll,0,p.limit);
        if(notes.isEmpty()){
            p.mid("No notes yet",180,273,-22,p.ink);
            p.mid("Write a thought, task or location.",180,301,14,p.sub);
        }
        Shape old=p.g.getClip();p.g.clipRect(0,top,360,bottom-top);
        for(int i=0;i<notes.size();i++){
            int y=top+i*row-p.scroll;if(y+row<=top||y>=bottom)continue;
            Note n=notes.get(i);int left=57;
            p.rect(15,y,330,63,11,p.tile);
            if(n.kind()==Kind.TODO)check(p,35,y+23,n.done());
            else p.mid(n.kind()==Kind.LOCATION?"XYZ":"-",35,y+24,-12,GOLD);
            p.text(p.fit(n.title(),264,-16),left,y+19,-16,n.done()?p.sub:p.ink);
            String preview=n.body().replace('\n',' ').strip();
            p.text(p.fit(preview.isEmpty()?(n.kind()==Kind.TODO?(n.done()?"Completed":"Incomplete"):"Empty note"):preview,265,13),left,y+40,13,p.sub);
            p.right(DATE.format(Instant.ofEpochMilli(n.updated())),327,y+53,10,p.sub);
            int a=Math.max(top,y),b=Math.min(bottom,y+63);
            p.hit(15,a,330,b-a,()->openEditor(p,n,n.kind()));
            if(n.kind()==Kind.TODO)p.hit(15,a,39,b-a,()->complete(p,n));
        }
        p.g.setClip(old);
    }
    private void editor(Phone p){
        p.title(editing.isEmpty()?"New note":"Edit note");
        p.button("Save",253,35,91,35,GOLD,()->save(p));
        p.text(switch(kind){case TEXT->"NOTE";case TODO->"TO-DO";case LOCATION->"COORDINATES";},20,99,-12,p.sub);
        p.field(TITLE,"Title",16,112,328);
        int top=171,bottom=kind==Kind.TEXT?538:493;
        body(p,top,bottom);
        if(kind==Kind.TODO){
            p.rect(16,508,328,42,12,p.tile);check(p,37,529,done);
            p.text(done?"Completed":"Mark complete",57,529,16,p.ink);p.hit(16,508,328,42,()->done=!done);
        }else if(kind==Kind.LOCATION){
            p.button("Update current XYZ",16,508,328,42,GOLD,()->{
                String xyz=Objects.toString(p.location.get(),"");
                if(xyz.isBlank())p.info("No current world location");else p.inputs.put(BODY,xyz);
            });
        }
        p.button("Cancel",16,564,154,37,0x747480,()->cancel(p));
        if(!editing.isEmpty())p.button("Delete",190,564,154,37,RED,()->confirmDelete=true);
        else p.text("Local only",245,582,13,p.sub);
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
        if(value.isEmpty())p.text("Write a note...",31,top+20,16,p.sub);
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
        p.dot(x,y,11,checked?GOLD:p.line);if(!checked)p.dot(x,y,8,p.tile);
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
