package dev.pocket;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** Self-contained smoke and behavior checks. Run via java -ea dev.pocket.GameTest. */
public final class GameTest {
    static void expect(boolean value,String detail) {
        if(!value)throw new AssertionError(detail);
    }
    static void advance(Games g,double seconds) {
        for(int n=0;n<Math.round(60*seconds);n++)g.tick(1d/60);
    }
    static void preview(Games g,Graphics2D canvas,int frame){
        Graphics2D q=(Graphics2D)canvas.create();
        q.translate(frame%4*360,frame/4*640);
        g.draw(q,360,640,g.current.age);
        q.dispose();
    }
    static void runner(String path)throws Exception{
        Games g=new Games();g.rnd.setSeed(10);g.open("Rail Runners");
        Games.Runner r=(Games.Runner)g.current;
        BufferedImage sheet=new BufferedImage(1440,1280,BufferedImage.TYPE_INT_RGB);
        Graphics2D frames=sheet.createGraphics();preview(g,frames,0);
        g.key(32);advance(g,1.0);preview(g,frames,1);
        expect(r.collected==3&&r.dist>9,"Center lane coin pickup");
        advance(g,1.1);preview(g,frames,2);
        expect(r.collected>=5&&!r.done,"First train corridor");
        advance(g,1.18);preview(g,frames,3);
        g.key(32);advance(g,.39);preview(g,frames,4);
        expect(r.jump>1.3&&r.retry==0,"Jump clears striped gate");
        advance(g,.5);expect(r.jump==0&&r.velocity==0,"Runner failed to land");
        r.reset();g.key(32);advance(g,3.8);preview(g,frames,5);
        expect(r.retry>0&&!r.done,"First crash gives revive choice");
        int coins=r.collected;
        g.click(140,315,0);expect(r.used&&r.collected==coins-5&&r.grace>0,"Revive cost");
        g.key(263);advance(g,.6);preview(g,frames,6);
        expect(r.lane<-.95&&r.camera<-.45,"Left lane or camera stuck");
        advance(g,15);expect(r.done,"Unattended runner did not crash");
        preview(g,frames,7);
        g.click(180,350,0);expect(!r.done&&r.collected==0&&r.best>0,"Restart or best score");
        g.key(32);advance(g,3.8);advance(g,4.1);expect(r.done,"Revive timer");
        r.reset();g.key(32);r.grace=30;advance(g,12);
        expect(r.speed>10&&r.multiplier==2&&r.props.size()<60,"Progression and obstacle cleanup");
        frames.dispose();
        if(path!=null)ImageIO.write(sheet,"png",new File(path));
    }
    static void render(Games g,String path)throws Exception{
        BufferedImage sheet=new BufferedImage(1080,2224,BufferedImage.TYPE_INT_RGB);
        Graphics2D dest=sheet.createGraphics();
        dest.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        for(int i=0;i<Games.TITLES.length;i++){
            String name=Games.TITLES[i];g.open(name);
            int w=Games.wide(name)?640:360,h=w==640?360:640;
            BufferedImage pic=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
            Graphics2D q=pic.createGraphics();g.draw(q,w,h,0);q.dispose();
            expect(pic.getRGB(24,14)!=pic.getRGB(0,0),"Header missing in "+name);
            int n=i-2;
            if(i<2)dest.drawImage(pic,i*540,0,540,304,null);
            else dest.drawImage(pic,(n%3)*360,304+(n/3)*640,null);
            Games.Game before=g.current;g.open(Games.TITLES[(i+1)%11]);g.open(name);
            expect(before==g.current,"Progress reset when reopening "+name);
        }
        dest.dispose();
        if(path!=null)ImageIO.write(sheet,"png",new File(path));
    }
    static void match(int id){
        Games a=new Games(),b=new Games();a.friend="Blue";b.friend="Red";
        a.publish=b::receive;b.publish=a::receive;a.open(Games.TITLES[id]);
        a.click(180,568,0);
        Games.Board aa=(Games.Board)a.current, bb=(Games.Board)b.current;
        expect(aa.remote()&&bb.remote()&&!aa.waiting&&aa.local!=bb.local,"Invite failed");
        for(int i=0;i<40&&!aa.done;i++){
            Games.Board p=aa.turn==1?aa:bb;
            p.compute();expect(!p.legal.isEmpty(),"No legal move");
            int m=p.legal.get((i*3)%p.legal.size());
            p.commit(m/64,m%64,true);
            expect(Arrays.equals(aa.cells,bb.cells)&&aa.moves==bb.moves&&aa.turn==bb.turn,"Peer desync");
            if(id==10)expect(Arrays.equals(((Games.Fences)aa).edges,((Games.Fences)bb).edges),"Fence mismatch");
        }
        int old=aa.moves;
        a.receive("MOVE:"+aa.match+":-1:20:23");
        a.receive("MOVE:"+aa.match+":"+aa.moves+":999:33");
        expect(aa.moves==old,"Accepted invalid move");
        aa.restart();expect(!aa.remote()&&!bb.remote(),"Match did not end on both devices");
    }
    static void widePeers(){
        Games host=new Games(),guest=new Games();
        host.friend="Blue";guest.friend="Red";host.publish=guest::receive;guest.publish=host::receive;
        host.open("Shipwrecked");host.click(520,20,0);
        Games.Harbor a=(Games.Harbor)host.current,b=(Games.Harbor)guest.current;
        expect(a.remote()&&b.remote()&&Arrays.equals(a.fleet[1],b.fleet[0]),"Shared board");
        guest.click(380,73,0);expect(b.moves==0,"Early move");
        host.click(380,73,0);expect(a.shots[1][0]==b.shots[0][0]&&a.turn==-1&&b.turn==-1,"Shot receipt");
        guest.click(380,73,0);expect(b.shots[1][0]==a.shots[0][0]&&a.turn==1&&b.turn==1,"Return shot");
        guest.click(471,309,0);
        expect(a.signal.equals("Nice!"),"Quick reaction from waiting player");
        guest.click(600,309,0);
        expect(a.signal.equals("Nice!"),"Reaction cooldown");
        host.key(262);host.key(264);host.key(257);
        expect(a.aim==11&&b.last==11&&b.ready(),"Keyboard targeting and firing");
        guest.key(80);advance(guest,31);
        expect(b.moves==1,"Pause freezes turn clock");
        guest.key(80);advance(guest,30.1);
        expect(b.moves==1&&b.clock==0&&b.ready()&&!a.ready(),"Timer never sends a move without input");
        guest.key(262);guest.key(257);
        expect(b.moves==2&&b.aim==1&&a.last==1&&a.ready(),"Player can still fire after timer");
        host.open("8 Block Pool");host.click(527,20,0);
        Games.Pool p=(Games.Pool)host.current,q=(Games.Pool)guest.current;
        host.click(180,180,0);host.release(161,179);
        expect(p.moving&&q.moving&&q.strokes==1,"Shot relayed");
        advance(guest,9);expect(q.turn==-1&&!q.moving,"Guest turn");
        expect(q.hand,"Miss gives ball in hand");
        guest.click(230,180,0);guest.click(592,319,0);guest.click(230,180,0);guest.release(18,225);
        expect(p.queuedTurn==2,"Queued shot on slow device");
        host.receive("CUE:"+p.match+":2:500:500");
        expect(p.queuedX==18&&p.queuedY==225,"Queued shot cannot be replaced by a duplicate");
        for(int i=0;i<600;i++)host.tick(1d/30);
        advance(guest,10);
        expect(p.strokes==2&&p.strokes==q.strokes&&p.turn==q.turn,"Pool turn sync");
        expect(Arrays.equals(p.x,q.x)&&Arrays.equals(p.y,q.y)&&Arrays.equals(p.on,q.on),"Pool deterministic simulation");
    }
    static void replays(){
        for(int id:new int[]{0,1,5,8,9,10}){
            Games host=new Games(),guest=new Games();
            host.friend="Blue";guest.friend="Red";host.publish=guest::receive;guest.publish=host::receive;
            host.open(Games.TITLES[id]);Games.Versus a=(Games.Versus)host.current;
            a.invite();Games.Versus b=(Games.Versus)guest.current;
            String first=a.match;
            host.receive("REPLAY:"+first+":early");expect(a.theirReplay.isEmpty(),"No rematch while playing");
            a.finish("Win",true);b.finish("Loss",false);
            host.receive("REPLAY:"+first+":!!!");expect(a.theirReplay.isEmpty(),"Invalid replay token");
            host.click(a.w/2,a.h/2+36,0);
            expect(a.done&&b.done&&!b.theirReplay.isEmpty()&&b.myReplay.isEmpty(),"Consent required");
            String token=a.myReplay;host.key(257);expect(a.myReplay.equals(token),"No duplicate offer");
            guest.key(257);
            expect(!a.done&&!b.done&&a.remote()&&a.match.equals(b.match)&&!a.match.equals(first),"Fresh rematch ID");
            expect(a.local==-1&&b.local==1&&b.ready()&&!a.ready(),"Swap starting sides");
            if(a instanceof Games.Harbor left&&b instanceof Games.Harbor right)
                expect(Arrays.equals(left.fleet[1],right.fleet[0]),"Rematch board order");
            host.receive("QUIT:"+first);guest.receive("REPLAY:"+first+":abc");
            expect(a.remote()&&b.remote()&&b.theirReplay.isEmpty(),"Old match ignored");
            a.finish("Loss",false);b.finish("Win",true);
            var cross=new java.util.ArrayList<String>();
            host.publish=cross::add;guest.publish=cross::add;
            host.key(32);guest.key(32);
            expect(a.done&&b.done&&cross.size()==2,"Messages crossed in flight");
            guest.receive(cross.get(0));host.receive(cross.get(1));
            expect(!a.done&&!b.done&&a.match.equals(b.match)&&a.local==1,"Simultaneous rematch");
            host.publish=guest::receive;guest.publish=host::receive;
            a.finish("Loss",false);b.finish("Win",true);
            guest.key(257);host.click(a.w/2-80,a.h/2+39,0);
            expect(!a.remote()&&!b.remote()&&b.done&&b.result.equals("Win"),"Declining preserves other result");
        }
    }
    static void handsPeers(){
        Games host=new Games(),guest=new Games();
        host.friend="Blue";guest.friend="Red";host.publish=guest::receive;guest.publish=host::receive;
        host.open("Stone Paper Scissors");host.click(184,570,0);
        Games.Hands a=(Games.Hands)host.current,b=(Games.Hands)guest.current;
        expect(a.remote()&&!a.waiting&&b.remote(),"Hand game invite");
        host.click(42,475,0);host.click(180,475,0);
        expect(a.you==0&&a.locked&&b.them==-1,"Changed or unmasked hand before opponent picked");
        guest.click(290,475,0);
        advance(guest,.55);expect(b.other==1&&b.rounds==1,"Round one result");
        guest.click(176,475,0);
        expect(a.queued==1,"Missed next hand on slow device");
        advance(host,.55);
        expect(a.received==1&&a.score==1,"Queued hand lost");
        host.click(290,475,0);advance(host,.55);advance(guest,.55);
        expect(a.score==2&&b.other==2&&a.rounds==b.rounds,"Round two result");
        host.click(180,475,0);guest.click(180,475,0);advance(host,.55);advance(guest,.55);
        expect(a.score==2&&b.other==2&&!b.done,"Draw counted as a point");
        guest.click(30,475,0);host.click(180,475,0);advance(host,.55);host.key(257);
        expect(!b.done&&!b.theirReplay.isEmpty(),"Slow hand reveal retains rematch request");
        advance(guest,.55);
        expect(a.done&&b.done&&a.score==3&&b.other==3,"Three points did not win");
        guest.key(257);expect(!a.done&&!b.done&&a.score==0&&b.other==0,"Hand rematch reset");
    }
    static void chess(Games g){
        g.open("Chess");Games.Chess c=(Games.Chess)g.current;
        c.reset();c.compute();expect(c.legal.size()==20,"Chess opening moves");
        g.click(c.cx(52)+18,c.cy(52)+18,0);
        expect(c.sel==52&&c.rules().contains("2 legal moves"),"Pawn selection");
        g.click(c.cx(36)+18,c.cy(36)+18,0);
        expect(c.lastFrom==52&&c.lastTo==36&&c.notation.contains("e4"),"Last move notation");
        advance(g,.1);expect(c.age-c.moveTime<.225,"Movement too fast");
        BufferedImage scene=new BufferedImage(360,640,BufferedImage.TYPE_INT_RGB);
        Graphics2D canvas=scene.createGraphics();preview(g,canvas,0);canvas.dispose();
        c.reset();c.local=-1;c.turn=-1;
        g.click(c.cx(12)+20,c.cy(12)+20,0);g.click(c.cx(28)+20,c.cy(28)+20,0);
        expect(c.cy(12)>c.cy(28)&&c.cells[28]==-1&&c.lastTo==28,"Black side mirrored controls");
        c.reset();
        for(int k=0;k<2;k++)for(int[] m:new int[][]{{62,45},{6,21},{45,62},{21,6}}){
            expect(c.valid(m[0],m[1]),"Knight repetition");c.commit(m[0],m[1],false);
        }
        expect(c.done&&c.result.equals("Draw"),"Repeated position");
        c.reset();
        for(int[] m:new int[][]{{53,45},{12,28},{54,38},{3,39}}){
            expect(c.valid(m[0],m[1]),"Expected legal move");c.commit(m[0],m[1],false);
        }
        expect(c.done&&c.check&&c.turn==1,"Fool's mate");
        c.reset();
        for(int[] m:new int[][]{{52,36},{8,16},{36,28},{11,27},{28,19}}){
            expect(c.valid(m[0],m[1]),"En passant sequence");c.commit(m[0],m[1],false);
        }
        expect(c.cells[27]==0&&c.cells[19]==1&&c.captured==-1&&c.captureAt==27,"En passant capture");
        c.reset();c.cells[61]=c.cells[62]=0;
        expect(c.valid(60,62),"Kingside castling");c.commit(60,62,false);
        expect(c.cells[61]==4&&c.cells[62]==6&&c.cells[63]==0&&c.rookFrom==63&&c.rookTo==61,"Rook moved");
        c.reset();Arrays.fill(c.cells,0);c.cells[60]=6;c.cells[4]=-6;c.cells[58]=3;c.cells[3]=-3;
        expect(c.deadMaterial(),"Same-color bishops and kings are dead material");
        c.cells[3]=0;c.cells[2]=-3;expect(!c.deadMaterial(),"Opposite-colored bishops not forced draw");
        c.cells[2]=-2;expect(!c.deadMaterial(),"Knight and bishop not forced draw");
    }
    static void tapBoard(Games g,Games.Board b,int i){
        int v=b.visible(i);g.click(33+42*(v%8),144+42*(v/8),0);
    }
    static void checkersPeerChain(){
        Games a=new Games(),b=new Games();a.friend="Blue";b.friend="Red";a.publish=b::receive;b.publish=a::receive;
        a.open("Checkers");a.click(180,568,0);
        Games.Draughts aa=(Games.Draughts)a.current,bb=(Games.Draughts)b.current;
        for(Games.Draughts c:new Games.Draughts[]{aa,bb}){
            Arrays.fill(c.cells,0);c.cells[40]=1;c.cells[33]=-1;c.cells[19]=-1;c.cells[42]=1;
        }
        tapBoard(a,aa,40);tapBoard(a,aa,26);tapBoard(a,aa,42);tapBoard(b,bb,26);
        expect(aa.forced==26&&bb.forced==26&&aa.sel==26&&bb.moves==1,"Peer forced jump sync and out-of-turn click blocked");
        tapBoard(a,aa,12);
        expect(aa.done&&bb.done&&Arrays.equals(aa.cells,bb.cells)&&aa.moves==bb.moves,"Peer forced chain ends on both");
        aa.restart();expect(!aa.remote()&&!bb.remote(),"Checkers peer restart");
        a.click(180,568,0);aa=(Games.Draughts)a.current;bb=(Games.Draughts)b.current;
        for(Games.Draughts c:new Games.Draughts[]{aa,bb}){
            Arrays.fill(c.cells,0);c.cells[23]=-1;c.cells[30]=1;c.cells[44]=1;c.cells[21]=-1;c.turn=-1;
        }
        tapBoard(b,bb,23);tapBoard(b,bb,37);tapBoard(b,bb,21);tapBoard(b,bb,51);
        expect(aa.done&&bb.done&&bb.result.equals("You won!")&&Arrays.equals(aa.cells,bb.cells),"Mirrored dark peer controls complete capture chain");
    }
    static void boardRules(Games g){
        g.open("Checkers");Games.Draughts c=(Games.Draughts)g.current;
        c.reset();Arrays.fill(c.cells,0);
        c.cells[40]=1;c.cells[33]=-1;c.cells[19]=-1;c.cells[46]=1;
        expect(!c.valid(46,37),"Mandatory capture");
        tapBoard(g,c,46);expect(c.sel==-1,"Cannot select a man without a legal capture");
        tapBoard(g,c,40);tapBoard(g,c,26);
        expect(c.turn==1&&c.forced==26&&c.sel==26,"Jump chain");
        tapBoard(g,c,46);tapBoard(g,c,0);tapBoard(g,c,26);
        expect(c.sel==26&&c.forced==26&&c.moves==1,"Mis-tap must not cancel forced jump selection");
        expect(c.legal.size()==1&&c.valid(26,12)&&!c.valid(46,37),"Only continuation stays legal");
        tapBoard(g,c,12);expect(c.done&&c.cells[19]==0,"Capture win");
        c.reset();Arrays.fill(c.cells,0);c.cells[17]=1;c.cells[10]=-1;c.cells[12]=-1;
        expect(c.valid(17,3),"Promotion jump");c.commit(17,3,false);
        expect(c.cells[3]==2&&c.forced==-1&&c.turn==-1,"Crowning ends turn");
        c.reset();Arrays.fill(c.cells,0);c.cells[26]=2;c.cells[35]=-1;
        expect(c.valid(26,44),"King can capture backward");
        c.commit(26,44,false);expect(c.done&&c.cells[35]==0,"Backward capture wins");
        c.reset();Arrays.fill(c.cells,0);c.cells[40]=1;c.cells[1]=-2;c.stale=79;
        c.commit(40,33,false);expect(!c.done&&c.stale==0,"An uncrowned man advancing resets draw clock");
        c.reset();Arrays.fill(c.cells,0);c.cells[56]=2;c.cells[7]=-2;c.repetitions.clear();c.remember();
        for(int repeat=0;repeat<2;repeat++)for(int[] m:new int[][]{{56,49},{7,14},{49,56},{14,7}}){
            expect(c.valid(m[0],m[1]),"King repetition move");c.commit(m[0],m[1],false);
        }
        expect(c.done&&c.result.equals("Draw"),"Third repeated checkers position draws");
        g.open("Fence Wars");Games.Fences f=(Games.Fences)g.current;f.reset();
        for(int i:new int[]{0,5,30,31})f.commit(i,i,false);
        expect(f.dark==1&&f.turn==-1,"A closed pen earns another turn");
    }
    static void arcade(Games g){
        g.open("Slime Trail");g.key(32);advance(g,1);expect(g.current.score==1,"Collect first berry");
        advance(g,2);expect(g.current.done,"Wall collision");
        g.open("Flappy Cluck");g.key(32);advance(g,2);expect(g.current.done,"Gravity");
        g.open("Pixel Paddle");g.click(180,330,0);advance(g,2);
        expect(((Games.Paddle)g.current).cpu==1,"Missed paddle did not count");
        g.open("Rail Runners");g.click(180,330,0);g.key(262);advance(g,1);
        expect(((Games.Runner)g.current).lane>.9&&g.current.score>0,"Runner movement");
        g.open("Stone Paper Scissors");g.click(30,488,0);advance(g,1);
        expect(!((Games.Hands)g.current).message.equals("Ready..."),"Reveal never finished");
        g.open("Craftle");Games.Craft c=(Games.Craft)g.current;
        for(int n=0;n<9;n++){
            int type=c.recipes[c.target].charAt(n)-48;if(type==0)continue;
            g.click(34+42*type,407,0);g.click(59+66*(n%3),189+66*(n/3),0);
        }
        g.click(285,337,0);expect(c.done&&c.passed,"Crafting recipe");
    }
    static void craftVariants(){
        Games g=new Games();g.open("Craftle");Games.Craft c=(Games.Craft)g.current;
        for(String[] test:new String[][]{{"0","000011011"},{"5","011041040"},{"6","000500400"},{"10","040454777"}}){
            c.reset();c.target=Integer.parseInt(test[0]);
            String recipe=test[1];
            for(int i=0;i<9;i++){
                int type=recipe.charAt(i)-48;
                if(type==0)continue;
                g.click(34+42*type,407,0);g.click(59+66*(i%3),189+66*(i/3),0);
            }
            g.click(285,337,0);
            expect(c.passed&&c.done,"Valid alternate recipe "+test[0]+": "+recipe);
        }
        c.reset();c.target=10;
        expect(!c.closest("040454111").equals("040454111"),"Campfire cannot be crafted with ordinary planks");
    }
    static void wide(Games g){
        g.open("Shipwrecked");Games.Harbor h=(Games.Harbor)g.current;
        long hull=Arrays.stream(h.fleet[1]).filter(i->i!=0).count();expect(hull==17,"Fleet length");
        Arrays.fill(h.fleet[0],0);
        for(int i=0;i<5;i++)Arrays.fill(h.fleet[0],10*i,10*i+h.lengths[i],i+1);
        g.click(61,78,0);g.release(61,78);expect(h.fleet[0][10]==2,"Rotation through another vessel");
        g.click(61,78,0);g.drag(61,210);g.release(61,210);
        expect(h.fleet[0][60]==1&&h.fleet[0][0]==0,"Drag fleet");
        g.click(61,210,0);g.release(61,210);
        expect(h.fleet[0][90]==1&&h.fleet[0][50]==1&&h.fleet[0][61]==0,"Clamped ship rotation");
        g.click(61,210,0);g.release(44,66);
        expect(h.fleet[0][90]==1&&Arrays.stream(h.fleet[0]).filter(i->i!=0).count()==17,"Off-grid release");
        for(int n=0;n<100;n++)if(h.fleet[1][n]!=0){
            g.click(380+n%10*22,73+n/10*22,0);advance(g,.7);
        }
        expect(h.done&&h.theirs==0,"Naval win");
        g.open("8 Block Pool");Games.Pool p=(Games.Pool)g.current;
        expect(Math.abs(p.guide(1,0)-198)<1e-6,"First-ball aiming contact");
        expect(Math.abs(p.guide(-1,0)-131.5)<1e-6,"Cushion aiming contact");
        g.click(186,180,0);g.drag(50,180);g.release(50,180);advance(g,8);
        expect(!p.moving&&p.strokes==1&&p.x[1]!=401,"Break shot");
        p.reset();p.x[8]=48;p.y[8]=70;p.moving=true;advance(g,.1);
        expect(p.done&&p.result.contains("early"),"Early eight");
    }
    static void expanded(){
        Games a=new Games(),b=new Games();a.friend="Taylor";b.friend="Alex";a.publish=b::receive;b.publish=a::receive;
        for(int id:new int[]{4,6}){
            a.open(Games.TITLES[id]);a.click(230,20,0);
            Games.Race x=(Games.Race)a.current,y=(Games.Race)b.current;
            a.key(32);b.key(32);advance(a,2.1);advance(b,2.1);
            expect(x.started&&y.started,"Ready handshake");
            advance(a,4);advance(b,4);expect(x.done&&y.done&&x.score==y.theirScore,"Race settlement");
            a.key(257);b.key(257);expect(!x.armed&&!y.armed&&!x.done&&!y.done,"Race rematch");
        }
        a.open("Pixel Paddle");a.click(230,20,0);
        Games.Paddle p=(Games.Paddle)a.current,q=(Games.Paddle)b.current;
        for(int i=0;i<5;i++){
            b.click(120,330,0);advance(b,.16);a.click(180,330,0);
            expect(p.playing&&p.bot==120,"Remote paddle");
            advance(a,2);advance(b,.1);
            expect(p.cpu==i+1&&q.score==p.cpu,"Host and guest score");
        }
        expect(p.done&&q.done,"Paddle finish");
        a.open("Chess");Games.Chess c=(Games.Chess)a.current;a.click(213,525,0);
        c.commit(52,36,false);c.darkTime=.01;advance(a,.02);expect(c.done&&c.history.size()==1,"CPU timeout");
        a.click(180,355,0);a.click(180,568,0);
        Games.Chess d=(Games.Chess)b.current;
        for(Games.Chess game:new Games.Chess[]{c,d}){
            Arrays.fill(game.cells,0);game.cells[4]=-6;game.cells[60]=6;game.cells[8]=1;
        }
        tapBoard(a,c,8);tapBoard(a,c,0);expect(c.pending==0,"Promotion menu");
        a.click(130,312,0);expect(c.cells[0]==4&&d.cells[0]==4,"Peer underpromotion");
        a.open("Fence Wars");Games.Fences f=(Games.Fences)a.current;a.click(203,525,0);
        for(int i=0;i<112;i++)f.commit(i,i,false);
        expect(f.done&&f.light+f.dark==49,"Large grid");
        a.open("Craftle");Games.Craft k=(Games.Craft)a.current;k.finish("Solved",true);k.reset();k.finish("Again",true);
        expect(a.stat("craftStreak")==1&&a.stat("craftGames")==1,"Daily counted once");
        a.open("Stone Paper Scissors");a.click(100,78,0);a.click(180,570,0);
        expect(((Games.Hands)b.current).goal==5,"Custom target");
    }
    public static void main(String[] args)throws Exception{
        Games g=new Games();g.rnd.setSeed(100);
        render(g,args.length>0?args[0]:null);
        expanded();wide(g);arcade(g);chess(g);boardRules(g);
        match(5);match(9);match(10);widePeers();handsPeers();replays();checkersPeerChain();craftVariants();
        runner(args.length>1?args[1]:null);
        System.out.println("11 games rendered. Rules, input, lifecycle and nine peer matches passed.");
    }
}
