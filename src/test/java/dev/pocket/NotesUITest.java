package dev.pocket;

import java.nio.file.*;
import java.util.List;

/** Actual phone render and hit routing, local storage, corruption safety, no relay setup. */
public final class NotesUITest {
    static int checks;
    static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);checks++;}
    static void draw(Phone p){p.transition=p.wake=p.noticeStart=p.noteUntil=0;p.render();}
    static void tap(Phone p,int x,int y,String expected){
        draw(p);p.click(x,y,0);p.release(x,y);check(p.page.equals(expected),"Wrong route at "+x+","+y+": "+p.page);
    }
    public static void main(String[] args)throws Exception{
        Path dir=Files.createTempDirectory(Path.of("build"),"notes-ui-");
        String longBody="Build the farm. ".repeat(23);
        try(Phone p=new Phone(dir,"Alex")){
            p.home();p.open("Notes");draw(p);check(p.notesUI.entries(p).isEmpty(),"starts empty");
            tap(p,66,128,"Edit Note");
            check(NotesUI.TITLE.equals(p.input),"title focused");
            p.type("Farm plan");p.key(257,false,"");check(NotesUI.BODY.equals(p.input),"Enter advances to body");
            p.type(longBody);check(p.get(NotesUI.BODY).equals(longBody),"body allows more than 180 characters");
            tap(p,293,53,"Notes");
            check(p.notesUI.entries(p).getFirst().body().equals(longBody),"save preserves note body");
            tap(p,190,205,"Edit Note");tap(p,80,132,"Edit Note");p.key(65,true,"");p.type("New title");
            tap(p,293,53,"Notes");check(p.notesUI.entries(p).getFirst().title().equals("New title"),"edit title saved");
            p.location=()->"";
            tap(p,291,128,"Notes");check(p.notesUI.entries(p).size()==1,"no location without world");
            p.location=()->"XYZ 123, 64, -456";
            tap(p,291,128,"Edit Note");check(p.get(NotesUI.BODY).equals("XYZ 123, 64, -456"),"only explicit XYZ adds current coordinates");
            p.location=()->"XYZ 8, 70, -10";
            tap(p,181,529,"Edit Note");tap(p,293,53,"Notes");
            check(p.notesUI.entries(p).getFirst().body().equals("XYZ 8, 70, -10"),"update coordinates");
            tap(p,180,128,"Edit Note");p.type("Bring lanterns");p.key(257,false,"");p.type("12 lanterns");tap(p,293,53,"Notes");
            check(!p.notesUI.entries(p).getFirst().done(),"new task incomplete");
            tap(p,35,205,"Notes");check(p.notesUI.entries(p).getFirst().done(),"checkbox toggles complete");
            tap(p,180,205,"Edit Note");tap(p,267,582,"Edit Note");tap(p,106,346,"Edit Note");
            check(p.notesUI.entries(p).size()==3,"Keep cancels deletion");
            tap(p,267,582,"Edit Note");tap(p,252,346,"Notes");
            check(p.notesUI.entries(p).size()==2,"delete confirmed");
            check(!p.net.online,"notes work offline");
        }
        try(Phone p=new Phone(dir,"Alex")){
            var notes=p.notesUI.entries(p);check(notes.size()==2,"local persistence");
            check(notes.stream().anyMatch(n->n.title().equals("New title")&&n.body().equals(longBody)),"edited body survives restart");
            check(notes.stream().anyMatch(n->n.kind()==NotesUI.Kind.LOCATION&&n.body().equals("XYZ 8, 70, -10")),"coordinates survive restart");
        }
        Path done=Files.createTempDirectory(Path.of("build"),"notes-done-");
        try(Phone p=new Phone(done,"Alex")){
            var record=new NotesUI.Note("task",NotesUI.Kind.TODO,"test","body",System.currentTimeMillis(),true);
            p.album.set(NotesUI.PREF,NotesUI.encode(List.of(record)));
        }
        try(Phone p=new Phone(done,"Alex")){
            check(p.notesUI.entries(p).getFirst().done(),"todo checkbox persists");
        }
        Path malformed=Files.createTempDirectory(Path.of("build"),"notes-malformed-");
        try(Phone p=new Phone(malformed,"Alex")){p.album.set(NotesUI.PREF,"bad data");}
        try(Phone p=new Phone(malformed,"Alex")){
            p.home();p.open("Notes");tap(p,66,128,"Notes");
            check(p.album.get(NotesUI.PREF,"").equals("bad data"),"unreadable data untouched");
        }
        System.out.println("Notes UI PASS "+checks+" checks");
    }
}
