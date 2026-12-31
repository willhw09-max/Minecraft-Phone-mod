package dev.pocket;
import static dev.pocket.ArcadeHub.*;
import static java.lang.Math.*;
import java.util.Arrays;
final class BuildGrid extends ArcadeHub.Round {
    int[] tiles=new int[64],goal=new int[64];
    int brush=1,rating,vote,last=-1;
    boolean mirror;
    final java.util.ArrayDeque<int[]> history=new java.util.ArrayDeque<>();
    void undo(){
        if(history.isEmpty())return;
        tiles=history.removeLast();last=-1;rescore();
    }
    void key(Phone p,int k){
        if(k==90||k==259)undo();
        if(k==77)mirror=!mirror;
        if(k>=48&&k<=53)brush=k-48;
    }
    String theirs;
    int[] ink={CARD,0xff765e,GOLD,0x57eab4,0x55beff,WHITE};
    void init(Phone p){
        int theme=rng.nextInt(7);
        for(int i=0;i<64;i++){
            int x=i%8,y=i/8,d=min(7-x,x);
            goal[i]=switch(theme){
                case 0->y<4?(d+y>=4?1:0):d<1?0:d==3&&y>=6?2:y==5&&d==2?4:5;
                case 1->y>=6?(d==3?2:0):d>=abs(y-3)/2+1?(y==3&&d==2?1:3):0;
                case 3->y==1&&(d==1||d==2)||y>1&&y<7&&d>=y-3?1:0;
                case 4->y==6&&d>0?2:y>=2&&y<=5&&(y>=4||d==0||d==3)?(d==2&&y==4?4:2):0;
                case 5->d==3&&y>=1&&y<=4?5:y==5&&d>=1?2:d==3&&y>=6?1:0;
                case 6->y<2||y>5||d<1?0:y==3&&d==2?5:y==5&&d==3?1:4;
                default->d+y<3||y>6?0:y<4?(d==2&&y==2?4:5):y==6?(d==2?1:0):d==3?5:2;
            };
            if(theme>0&&theme<3&&goal[i]==3)goal[i]=4-theme;
        }
    }
    String encode(){StringBuilder b=new StringBuilder();for(int t:tiles)b.append(t);return b.toString();}
    String hud(){
        int correct=0;for(int i=0;i<64;i++)if(tiles[i]==goal[i])correct++;
        return "Build    "+(int)ceil(45-time)+"s    "+correct+" / 64";
    }
    String guide(){return "Drag to paint  •  Gray erases";}
    void down(Phone p,int x,int y){
        if(y>=137&&y<=188){
            if(x>=16&&x<=116)undo();
            else if(x>=244&&x<=344)mirror=!mirror;
            return;
        }
        if(y>=500&&x>=15&&x<345){brush=(x-15)/55;return;}
        if(x<40||x>=320||y<214||y>=494)return;
        if(history.size()>=24)history.removeFirst();
        history.addLast(tiles.clone());last=-1;move(p,x,y);
    }
    void up(Phone p,int x,int y){last=-1;}
    void mark(int x,int y){
        tiles[8*y+x]=brush;
        if(mirror)tiles[8*y+7-x]=brush;
    }
    void move(Phone p,int x,int y){
        if(x<40||x>=320||y<214||y>=494)return;
        int col=(x-40)/35,row=(y-214)/35;
        if(!history.isEmpty()&&last>=0){
            int sx=last%8,sy=last/8,n=max(abs(col-sx),abs(row-sy));
            for(int i=1;i<n;i++)mark(sx+round((col-sx)*i/(float)n),sy+round((row-sy)*i/(float)n));
        }
        mark(col,row);
        if(!history.isEmpty())last=row*8+col;
        rescore();
    }
    void rescore(){
        score=0;for(int i=0;i<64;i++)if(goal[i]!=0&&tiles[i]==goal[i])score+=5;else if(tiles[i]!=0)score-=2;
        score=max(0,score);
    }
    void step(Phone p,double dt){
        if(Arrays.equals(tiles,goal)){score+=2*(int)max(0,45-time);finish(true,"Perfect build!");}
        else if(time>=45)finish(false,"Build complete");
    }
    void review(Phone p){for(int i=0;i<64;i++)p.rect(40+i%8*35,170+i/8*35,33,33,4,ink[theirs.charAt(i)-48]);}
    void paint(Phone p){
        p.rect(16,141,100,42,14,CARD);p.mid("Undo",66,162,-15,history.isEmpty()?DIM:WHITE);
        p.rect(244,141,100,42,14,mirror?0x79efd1:CARD);
        p.mid(mirror?"Mirror on":"Mirror",294,162,-15,mirror?BG:WHITE);
        if(mirror)p.rect(178,213,3,281,1,0x79efd1);
        for(int i=0;i<64;i++){
            p.rect(136+i%8*11,119+i/8*11,10,10,1,ink[goal[i]]);
            p.rect(40+i%8*35,214+i/8*35,33,33,4,ink[tiles[i]]);
        }
        for(int i=0;i<6;i++){
            if(i==brush)p.rect(18+i*55,505,49,49,12,WHITE);
            p.rect(22+i*55,509,41,41,8,ink[i]);if(i==0)p.mid("×",42,529,-22,WHITE);
        }
    }
}
final class OreGrid extends ArcadeHub.Round{
    int[] board=new int[16];
    String[] ore={"","Coal","Iron","Copper","Gold","Ruby","Jade","Pearl","Diamond"};
    int[] colors={BG,0x727893,0xc7d1de,0xf89458,GOLD,0xff536d,0x58e598,WHITE,0x69f4ff};
    int a,b,chain,flashGain;
    double flashUntil;
    final boolean[] fused=new boolean[16];
    boolean drag;
    void init(Phone p){spawn();spawn();}
    String hud(){return "Forge    "+(int)ceil(90-time)+"s";}
    String guide(){return "Swipe to merge equal ores";}
    void spawn(){
        int n=0,k=-1;for(int i=0;i<16;i++)if(board[i]==0&&rng.nextInt(++n)==0)k=i;
        if(k>=0)board[k]=rng.nextInt(7)==0?2:1;
    }
    void down(Phone p,int x,int y){drag=true;a=x;b=y;}
    void up(Phone p,int x,int y){
        if(!drag)return;drag=false;if(hypot(x-a,y-b)<14||y<30)return;
        slide(abs(x-a)>abs(y-b)?(x<a?0:1):(y<b?2:3));
    }
    void key(Phone p,int k){if(k>=262&&k<=265)slide(new int[]{1,0,3,2}[k-262]);}
    int at(int d,int i,int j){if(d%2==1)j=3-j;return d<2?4*i+j:4*j+i;}
    void slide(int d){
        int[] out=new int[16];int gain=0;Arrays.fill(fused,false);
        for(int i=0;i<4;i++){
            int n=0,prev=-1;
            for(int j=0;j<4;j++){
                int t=board[at(d,i,j)];if(t==0)continue;
                if(prev!=-1&&out[prev]==t){
                    fused[prev]=true;out[prev]++;gain+=1<<(t+1);prev=-1;
                    if(t==7)finish(true,"Diamond forged");
                }else{prev=at(d,i,n++);out[prev]=t;}
            }
        }
        if(!Arrays.equals(board,out)){
            chain=gain==0?0:min(5,chain+1);score+=gain*chain;flashGain=gain*chain;flashUntil=time+.55;board=out;spawn();
        }
        for(int i=0;i<16;i++)if(board[i]==0||i%4>0&&board[i]==board[i-1]||i>3&&board[i]==board[i-4])return;
        if(!done)finish(false,"Mine full");
    }
    void step(Phone p,double dt){if(time>=90)finish(false,"Time up");}
    void paint(Phone p){
        for(int i=1;i<=8;i++)ArcadeArt.gem(p,36+(i-1)*41,152,13,colors[i]);
        p.mid(chain>0?"Combo × "+chain+"    •    Merge again!":"Coal   →   Diamond",180,185,-14,chain>0?GOLD:DIM);
        for(int i=0;i<16;i++){
            int x=18+i%4*82,y=214+i/4*82,t=board[i];p.rect(x,y,77,77,14,CARD);
            if(t>0){
                int pop=fused[i]&&time<flashUntil?r(5*sin(PI*(flashUntil-time)/.55)):0;
                if(pop>0)p.tint(x,y,77,77,14,colors[t],pop*19);
                ArcadeArt.gem(p,x+38,y+29,19+pop,colors[t]);p.mid(ore[t],x+38,y+60,-13,WHITE);}
        }
        if(flashGain>0&&time<flashUntil)p.mid("+"+flashGain+" pts",180,554,-14,GOLD);
    }
}
final class SkyTiles extends ArcadeHub.Round{
    double[] life=new double[49];
    int[] players={24,0,6,42,48};
    double next=1.6,cool;
    int survivors=5;
    boolean vault=true;
    boolean canVault(int n){
        int from=players[0];
        return vault&&distance(n,from)==2&&(from/7==n/7||from%7==n%7)&&free(n);
    }
    String hud(){return "Survivors    "+survivors+" / 5";}
    String guide(){return "You are gold  •  Tap an adjacent tile";}
    void init(Phone p){Arrays.fill(life,100);for(int i:players)life[i]=2.5;}
    int distance(int i,int j){return abs(i%7-j%7)+abs(i/7-j/7);}
    void down(Phone p,int x,int y){
        if(x<19||x>=341||y<180||y>=502||time<cool)return;
        int n=(x-19)/46+(y-180)/46*7;
        boolean leap=canVault(n);
        if(leap||distance(n,players[0])==1&&free(n)){if(leap)vault=false;jump(0,n);cool=time+.12;score+=5;}
    }
    void key(Phone p,int key){
        int dx=switch(key){case 65,263->-1;case 68,262->1;default->0;};
        int dy=switch(key){case 87,265->-1;case 83,264->1;default->0;};
        if(dx==0&&dy==0)return;
        int x=players[0]%7+dx,y=players[0]/7+dy;
        if(x<0||x>6||y<0||y>6)return;
        if(!free(y*7+x)){x+=dx;y+=dy;}
        down(p,40+x*46,198+y*46);
    }
    boolean free(int n){for(int i:players)if(i==n)return false;return life[n]>.15;}
    void jump(int i,int n){life[players[i]]=.35;players[i]=n;life[n]=min(life[n],1.45);}
    void step(Phone p,double dt){
        for(int i=0;i<49;i++)life[i]-=dt;
        for(int i=0;i<5;i++)if(players[i]>=0&&life[players[i]]<=0){
            if(i==0){finish(false,"Into the void");return;}
            players[i]=-1;score+=30;survivors--;
        }
        if(survivors==1){score+=100;finish(true,"Last standing");return;}
        if(time>=next){
            next=time+.8;
            for(int i=1;i<5;i++)if(players[i]>=0){
                int best=-1;double value=0;
                for(int j=0;j<49;j++)if(distance(j,players[i])==1&&free(j)){
                    double v=min(2,life[j])+rng.nextDouble();if(v>value){value=v;best=j;}
                }
                if(best>=0)jump(i,best);
            }
            int n=rng.nextInt(49);life[n]=min(1.5,life[n]);
        }
    }
    void paint(Phone p){
        p.mid(vault?"Tap a gold dot to vault once":"Escape before the floor breaks",180,141,-15,WHITE);
        for(int i=0;i<49;i++)if(life[i]>0){
            int x=19+i%7*46,y=180+i/7*46;
            p.rect(x,y,42,44,8,CARD);p.rect(x,y,42,38,8,life[i]<.8?0xe85852:life[i]<3?0xe48948:0x659ccf);
            if(canVault(i))p.dot(x+21,y+19,5,GOLD);
            if(distance(i,players[0])==1&&free(i))p.dot(x+21,y+19,4,0xd7f9ff);
            if(life[i]<3)bar(p,x+4,y+31,34,life[i]/1.45,WHITE);
        }
        double left=max(0,life[players[0]]);
        p.mid("Floor breaks in "+(int)ceil(left*10)/10.0+"s",180,522,-15,left<.6?0xff8d78:WHITE);
        bar(p,52,541,256,left/1.45,left<.6?0xff8d78:GOLD);
        for(int i=0;i<5;i++)if(players[i]>=0){
            int x=40+players[i]%7*46,y=198+players[i]/7*46;
            if(i==0){p.dot(x,y,17,GOLD);p.mid("YOU",x,y,-11,BG);}else ArcadeArt.mob(p,x,y,i);
        }
    }
}
