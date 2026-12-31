package dev.pocket;

import java.util.List;

/** Decide which one of several bindings sharing a physical key applies to the current view. */
final class ShortcutRouting {
    static final List<PocketActions.Action> DEVICE=List.of(
        new PocketActions.Action("open","Focus / lower phone","Phone"),
        new PocketActions.Action("hold","Hold / put away phone","Phone"),
        new PocketActions.Action("interact","Use phone in hand","Phone"),
        new PocketActions.Action("swap_hand","Switch phone hand","Phone"),
        new PocketActions.Action("answer","Answer in background","Calls"),
        new PocketActions.Action("reject","Decline incoming call","Calls"),
        new PocketActions.Action("scroll_up","Scroll up","Navigation"),
        new PocketActions.Action("scroll_down","Scroll down","Navigation"),
        new PocketActions.Action("select","Select under cursor","Navigation"),
        new PocketActions.Action("action0","Move left","Held games"),
        new PocketActions.Action("action1","Move right","Held games"),
        new PocketActions.Action("action2","Up, jump or shutter","Held games"),
        new PocketActions.Action("action3","Move down","Held games")
    );
    record View(String page,boolean visible,boolean cursor,boolean ringing,boolean active,boolean blocked) {}
    static int priority(View v,String id){
        if(v.ringing()){
            if(id.equals("answer")||id.equals("reject"))return 100;
            return id.equals("open")||id.equals("hold")?80:0;
        }
        if(id.equals("answer")||id.equals("reject"))return 0;
        if(id.equals("open")||id.equals("hold")||id.equals("interact"))return 80;
        if(v.blocked())return 0;
        if(id.equals("swap_hand"))return 45;
        if(id.startsWith("call_")){
            if(!v.active())return 0;
            if(id.equals("call_end")||id.equals("call_mute"))return 70;
            return v.page().equals("Call")?70:0;
        }
        if(id.equals("select"))return v.cursor()?65:0;
        if(id.startsWith("action")){
            if(!v.visible()||v.cursor())return 0;
            return switch(v.page()){
                case "Rail Runners","Flappy Cluck","Pixel Paddle","Slime Trail" -> 60;
                case "Camera" -> id.equals("action2")?55:0;
                default -> 0;
            };
        }
        String page=PocketActions.context(id);
        if(!page.isEmpty())return v.visible()&&page.equals(v.page())?60:0;
        if(PocketActions.opensPhone(id))return 20;
        if(id.equals("notification_dismiss"))return 35;
        return v.visible()?40:0;
    }
    // Two equally specific, incompatible commands must never both fire (e.g. mute and end).
    static String choose(View view,Iterable<String> ids){
        int best=0;
        String selected="";
        for(String id:ids){
            int rank=priority(view,id);
            if(rank>best){best=rank;selected=id;}
            else if(rank>0&&rank==best&&!id.equals(selected))selected="";
        }
        return selected;
    }
}
