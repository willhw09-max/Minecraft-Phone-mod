package dev.pocket;

/** Check the two projected skin faces independently of a live GPU. */
public final class HeldArmTest {
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
    }
    // Float interpolation at u=1 can differ from a shared raw vertex by <1e-6 GUI px.
    private static boolean close(float a,float b){return Math.abs(a-b)<.001f;}
    private static void face(HeldArm.Face f){
        Pose p=f.pose();
        check(p.ay()<p.dy()&&p.by()<p.cy(),"Arm must extend down from wrist");
        for(int u=0;u<=1;u++)for(int v=0;v<=1;v++){
            float a=p.x(1,v)-p.x(0,v),b=p.y(1,v)-p.y(0,v);
            float c=p.x(u,1)-p.x(u,0),d=p.y(u,1)-p.y(u,0);
            check(Float.isFinite(a*d-b*c)&&a*d-b*c>0,"Face folded or back-facing");
        }
        for(int n=0;n<2;n++){
            int x=f.u1()+n*f.sleeveOffsetX(),y=f.wrist()+n*f.sleeveOffsetY();
            check(x>=0&&x<f.u0()+n*f.sleeveOffsetX()&&f.u0()+n*f.sleeveOffsetX()<=64&&y>=12&&y<=64,"Skin UV out of range");
        }
    }
    private static void faceWinding(Pose p){
        for(int u=0;u<=1;u++)for(int v=0;v<=1;v++){
            float a=p.x(1,v)-p.x(0,v),b=p.y(1,v)-p.y(0,v);
            float c=p.x(u,1)-p.x(u,0),d=p.y(u,1)-p.y(u,0);
            check(Float.isFinite(a*d-b*c)&&a*d-b*c>0,"Wrapped face folded");
        }
    }
    private static double len(float x,float y,float a,float b){return Math.hypot(x-a,y-b);}
    private static void bobCheck(Pose p){
        check(HeldArm.bob(p,4,0)==p&&HeldArm.bob(p,Float.NaN,1)==p,"Standing/invalid walk must not move phone");
        for(float phase:new float[]{0,.5f,1.5f,3f,4.7f}) {
            Pose q=HeldArm.bob(p,phase,.8f);
            check(Math.abs(len(p.ax(),p.ay(),p.bx(),p.by())-len(q.ax(),q.ay(),q.bx(),q.by()))<.002,
                    "Walk bob distorted the handset");
            float width=(float)Math.min(len(p.x(1,.5f),p.y(1,.5f),p.x(0,.5f),p.y(0,.5f)),
                    len(p.x(.5f,1),p.y(.5f,1),p.x(.5f,0),p.y(.5f,0)));
            check(len(p.x(.5f,.5f),p.y(.5f,.5f),q.x(.5f,.5f),q.y(.5f,.5f))<=.012*width+.001,
                    "Walk bob center moves too far");
            faceWinding(q);
        }
    }
    private static void verify(Pose phone,boolean right,boolean slim){
        var arm=HeldArm.project(phone,right,slim);
        check(arm!=null,"Valid phone must have a projected arm");
        var front=arm.front();var side=arm.side();
        face(front);face(side);
        var end=arm.end();
        Pose e=end.pose();
        check(e.ax()==front.pose().ax()&&e.ay()==front.pose().ay()&&
              e.bx()==front.pose().bx()&&e.by()==front.pose().by(),"Wrist end separated from front");
        int outer=right?1:0;
        check(close(e.x(outer,1),side.pose().x(outer,0))&&close(e.y(outer,1),side.pose().y(outer,0)),
                "Wrist end separated from side");
        for(int x=0;x<=1;x++)for(int y=0;y<=1;y++){
            float a=e.x(1,y)-e.x(0,y),b=e.y(1,y)-e.y(0,y);
            float c=e.x(x,1)-e.x(x,0),d=e.y(x,1)-e.y(x,0);
            check(Float.isFinite(a*d-b*c)&&a*d-b*c>0,"Wrist end folded or back-facing");
        }
        int armWidth=slim?3:4;
        check(end.u0()-end.u1()==armWidth&&end.v1()-end.v0()==4,"Wrong Steve/Alex wrist UV size");
        check(end.u1()==(right?44:36)+armWidth&&end.v0()==(right?16:48),"Wrong wrist skin face");
        for(int n=0;n<2;n++){
            int x=n*end.sleeveOffsetX(),y=n*end.sleeveOffsetY();
            check(end.u1()+x>=0&&end.u0()+x<=64&&end.v0()+y>=0&&end.v1()+y<=64,"Wrist UV out of range");
        }
        var wrap=HeldArm.wrap(right);
        var fs=wrap.front();var es=wrap.end();
        check(fs.u0()==es.u0()&&fs.u1()==es.u1()&&
                Math.abs(fs.u1()-fs.u0()-.22f)<.0001f,"Grip is not a narrow wrap");
        check((right?fs.u1()==1:fs.u0()==0)&&fs.v0()==0&&fs.v1()<=.16f&&es.v0()==0&&es.v1()==1,
                "Grip must stay on the outer wrist end only");
        Pose gf=fs.of(front.pose()),ge=es.of(e);
        faceWinding(gf);faceWinding(ge);
        check(close(gf.ax(),ge.ax())&&close(gf.ay(),ge.ay())&&
                close(gf.bx(),ge.bx())&&close(gf.by(),ge.by()),"Wrapped wrist seam");
        int outside=right?1:0;
        check(close(gf.x(outside,0),front.pose().x(outside,0))&&
                close(gf.y(outside,0),front.pose().y(outside,0)),"Grip detached from wrist");
        // The physical inward overlap stays tiny even with a slim arm or quarter turn.
        float size=(float)Math.min(Math.hypot(phone.x(1,.5f)-phone.x(0,.5f),phone.y(1,.5f)-phone.y(0,.5f)),
                Math.hypot(phone.x(.5f,1)-phone.x(.5f,0),phone.y(.5f,1)-phone.y(.5f,0)));
        check(Math.abs(gf.bx()-gf.ax())<=size*.078f+.001f,"Grip covers too much screen");
        check(front.u0()-front.u1()==(slim?3:4)&&side.u0()-side.u1()==4,"Incorrect model width");
        check(front.wrist()==(right?32:64)&&front.u1()==(right?44:36),"Wrong arm skin");
        check((right?front.u1()==side.u0():front.u0()==side.u1()),"Gap in skin mapping");
        int u=right?1:0;
        for(int y=0;y<=1;y++){
            check(close(front.pose().x(u,y),side.pose().x(1-u,y))&&close(front.pose().y(u,y),side.pose().y(1-u,y)),"Open seam");
        }
        check((front.pose().x(u,1)>front.pose().x(u,0))==right,"Arm points inward");
    }
    private static void fitCheck(float w,float h,boolean wide){
        Pose left=Pose.screen(w,h,wide,false,0,1),right=Pose.screen(w,h,wide,true,0,1);
        Pose l=HeldArm.fitHeldVideo(left,w,h,false),r=HeldArm.fitHeldVideo(right,w,h,true);
        check(Math.abs(HeldArm.minX(l)+HeldArm.maxX(r)-w)<.003f&&
                Math.abs(HeldArm.maxX(l)+HeldArm.minX(r)-w)<.003f,"Held fit must mirror physical hand");
        check(HeldArm.minX(l)>=1.99f&&HeldArm.maxX(r)<=w-1.99f,"Case leaves viewport");
        check(HeldArm.maxX(l)<=w*.5f-17.99f&&HeldArm.minX(r)>=w*.5f+17.99f,"Case overlaps crosshair side");
        check(len(l.ax(),l.ay(),l.bx(),l.by())<=len(left.ax(),left.ay(),left.bx(),left.by())*.921f+.001,
                "Held fit enlarged rather than modestly reducing case");
        // The 26.3 test fixture viewport (500x320 GUI) and other realistic
        // desktop GUI sizes preserve the centered 182px hotbar/hearts.
        if(h>=180&&w>=320){
            for(Pose p:new Pose[]{l,HeldArm.bob(l,1.5f,1),r,HeldArm.bob(r,1.5f,1)}){
                boolean leftSide=p.x(.5f,.5f)<w*.5f;
                boolean outside=leftSide?HeldArm.maxX(p)<=w*.5f-91f:HeldArm.minX(p)>=w*.5f+91f;
                check(outside||HeldArm.maxY(p)<=h-53f,"Phone or bob obscures vital HUD");
            }
        }
        faceWinding(l);faceWinding(r);
        verify(l,false,false);verify(r,true,true);
        verify(HeldArm.bob(l,.5f,.7f),false,true);verify(HeldArm.bob(r,.5f,.7f),true,false);
        if(h>=180){
            Pose rising=HeldArm.fitHeldVideo(Pose.screen(w,h,wide,false,0,0),w,h,false);
            check(Math.abs(rising.y(.5f,.5f)-l.y(.5f,.5f)-h)<.003f,"Fit canceled handset raise animation");
        }
    }
    public static void main(String[] args){
        check(HeldArm.project(new Pose(0,0,0,0,0,0,0,0),true,false)==null,"Reject collapsed projection");
        check(HeldArm.project(new Pose(Float.NaN,0,1,0,1,1,0,1),false,true)==null,"Reject nonfinite projection");
        int[][] viewports={{960,540},{360,640},{3840,2160},{640,360},{160,90}};
        for(int[] viewport:viewports)for(int i=0;i<8;i++)for(int step=0;step<=10;step++){
            boolean right=(i&1)!=0,slim=(i&2)!=0,wide=(i&4)!=0;
            float focus=step/10f;
            for(float rise:new float[]{0,.5f,1}) {
                Pose phone=Pose.screen(viewport[0],viewport[1],wide,right,focus,rise);
                Pose old=Pose.screen(viewport[0],viewport[1],!wide,right,focus,rise);
                verify(phone,right,slim);
                if(step==0&&rise==1)bobCheck(phone);
                verify(HeldArm.bob(phone,1.2f,.7f),right,slim);
                for(int t=0;t<=20;t++)verify(phone.turnFrom(old,wide,t/20d),right,slim);
            }
        }
        for(int[] viewport:new int[][]{{500,320},{320,240},{320,180},{427,240},{960,540},{360,640},{160,90}})
            for(boolean wide:new boolean[]{false,true})fitCheck(viewport[0],viewport[1],wide);
        System.out.println("HeldArmTest PASS");
    }
}
