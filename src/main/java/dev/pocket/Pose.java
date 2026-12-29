package dev.pocket;

import java.awt.Point;

/** Ordered corners, in scaled GUI coordinates. The same bilinear patch drives draw and hit tests. */
record Pose(float ax,float ay,float bx,float by,float cx,float cy,float dx,float dy) {
    float x(float u,float v){return (ax+(bx-ax)*u)*(1-v)+(dx+(cx-dx)*u)*v;}
    float y(float u,float v){return (ay+(by-ay)*u)*(1-v)+(dy+(cy-dy)*u)*v;}
    static Pose screen(float w,float h,boolean wide,boolean right,float focus,float rise){
        float scale=Math.min(h/1080,w/(wide?1560:815));
        float baseX=w*.5f,baseY=h*.5f+(1-rise)*h;
        float shift=Math.min(450*scale,w*.5f-(wide?366:226)*scale)/scale;
        float[] held=wide?new float[]{-300,-39,280,-30,325,330,-333,350}:new float[]{-163,-137,195,-122,215,418,-204,510};
        float[] steady=wide?new float[]{-655,-386,655,-386,695,410,-695,410}:new float[]{-295,-407,201,-407,227,499,-333,499};
        float[] p=new float[8];
        for(int i=0;i<4;i++){
            int k=i*2,j=right?k^2:k;
            float hx=right?shift-held[j]:-shift+held[j];
            float fx=right?-steady[k^2]:steady[k];
            p[k]=baseX+scale*(hx+(fx-hx)*focus);
            p[k+1]=baseY+scale*(held[j+1]+(steady[k+1]-held[j+1])*focus);
        }
        return new Pose(p[0],p[1],p[2],p[3],p[4],p[5],p[6],p[7]);
    }
    /** A quarter turn rotates the new display from the old case corners into its final pose. */
    Pose turnFrom(Pose old,boolean wide,double fraction){
        if(fraction>=1)return this;
        double t=Math.clamp(fraction,0,1);t=t*t*(3-2*t);
        double angle=(wide?1:-1)*Math.PI/2;
        float[] a={old.ax,old.ay,old.bx,old.by,old.cx,old.cy,old.dx,old.dy};
        float[] b={ax,ay,bx,by,cx,cy,dx,dy};
        double ox=old.x(.5f,.5f),oy=old.y(.5f,.5f),nx=x(.5f,.5f),ny=y(.5f,.5f);
        double c=Math.cos(angle*(1-t)),s=Math.sin(angle*(1-t)),zoom=1-.16*Math.sin(Math.PI*t);
        for(int i=0;i<4;i++){
            int j=2*((i+(wide?1:3))%4);
            double sx=(a[j+1]-oy)*(wide?1:-1),sy=(a[j]-ox)*(wide?-1:1);
            double rx=sx*(1-t)+(b[i*2]-nx)*t,ry=sy*(1-t)+(b[i*2+1]-ny)*t;
            b[i*2]=(float)(ox+(nx-ox)*t+zoom*(rx*c-ry*s));
            b[i*2+1]=(float)(oy+(ny-oy)*t+zoom*(rx*s+ry*c));
        }
        return new Pose(b[0],b[1],b[2],b[3],b[4],b[5],b[6],b[7]);
    }
    Point local(double mx,double my,boolean wide){
        float u=.5f,v=.5f;
        for(int i=0;i<6;i++){
            float a=x(1,v)-x(0,v),b=x(u,1)-x(u,0),c=y(1,v)-y(0,v),d=y(u,1)-y(u,0);
            float det=a*d-b*c;if(Math.abs(det)<.001f)return new Point(-1,-1);
            float sx=(float)mx-x(u,v),sy=(float)my-y(u,v);
            u+=(sx*d-sy*b)/det;v+=(sy*a-sx*c)/det;
        }
        return new Point((int)Math.floor(u*(wide?680:396))-(wide?20:18),(int)Math.floor(v*(wide?396:680))-(wide?18:20));
    }
}
