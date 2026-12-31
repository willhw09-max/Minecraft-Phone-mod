package dev.pocket;
import java.awt.*;
import java.awt.image.BufferedImage;

/** Vector-painted icons, rendered once and cached by Display. */
final class AppSymbols{
 static BufferedImage create(String name){
    BufferedImage b=Display.canvas(192,192);
    Graphics2D g=b.createGraphics();g.scale(2,2);
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
    int i=PhoneShell.NEW.indexOf(name);
    int[] a={0x2c284d,0x725afa,0x5cd5ff,0xf7fafc,0x353846,0x55bbff,0x30313b,0x2a3343,0xffffff,0x2b2860,0xfdfdff,0x8858ff,0x76bfff,0x415778};
    int[] z={0x130d2a,0xd04092,0x075af5,0xe0edff,0x060b13,0x2459ef,0x090914,0x080e14,0xe9edfa,0x101632,0xffe9f1,0xeb529d,0x3259ce,0x14243e};
    g.setPaint(new GradientPaint(0,0,new Color(a[i]),28,93,new Color(z[i])));g.fillRoundRect(0,0,96,96,23,23);
    g.setColor(Color.WHITE);g.setStroke(new BasicStroke(4,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
    switch(name){
        case "Keybinds" -> {
            g.drawRoundRect(12,23,72,50,10,10);
            for(int row=0;row<2;row++)for(int col=0;col<5;col++){
                g.setColor(row==0&&col==2?new Color(0x67f0b0):Color.WHITE);
                g.fillRoundRect(20+col*12,32+row*12,8,8,3,3);
            }
            g.fillRoundRect(20,56,8,8,3,3);g.fillRoundRect(32,56,32,8,3,3);g.fillRoundRect(68,56,8,8,3,3);
        }
        case "Game Center" -> {
            int[] co={0xff4581,0x28d4ff,0xffc335,0x42df9c};
            for(int k=0;k<4;k++){g.setColor(new Color(co[k]));g.fillOval(13+k%2*30,14+k/2*29,39,39);}
            g.setColor(Color.WHITE);g.fillPolygon(new int[]{43,43,60},new int[]{35,61,48},3);
        }
        case "AirDrop","Find My" -> {
            if(i==3){g.setColor(new Color(0x25d572));g.fillOval(9,9,78,78);g.setColor(Color.WHITE);}
            for(int r=13;r<=35;r+=11)g.drawArc(48-r,46-r,2*r,2*r,-55,290);
            if(i==3)g.setColor(new Color(0x2086eb));
            g.fillOval(42,40,12,12);g.fillPolygon(new int[]{35,48,61},new int[]{81,61,81},3);
        }
        case "Wallet" -> {
            int y=16;for(int c:new int[]{0x4fafff,0x46d3a1,0xffc536,0xfa6a63,0x484859}){
                g.setColor(new Color(c));g.fillRoundRect(12,y,72,25,8,8);y+=10;}
            g.setColor(Color.WHITE);g.fillRoundRect(55,65,17,4,4,4);
        }
        case "Files" -> {g.fillRoundRect(13,21,34,34,9,9);g.fillRoundRect(13,28,70,47,10,10);g.setColor(new Color(0xc4e7ff));g.fillRoundRect(13,37,70,38,10,10);}
        case "Voice Memos" -> {for(int k=-5;k<=5;k++){int h=4+(int)(24*Math.pow(Math.cos(k*1.7),2));g.setColor(Math.abs(k)<2?new Color(0xff5265):Color.WHITE);g.drawLine(48+k*6,48-h,48+k*6,48+h);}}
        case "Compass" -> {g.drawOval(13,13,70,70);g.fillPolygon(new int[]{39,57,32},new int[]{44,52,77},3);g.setColor(new Color(0xff544e));g.fillPolygon(new int[]{39,57,64},new int[]{44,52,19},3);}
        case "Calendar" -> {g.setColor(new Color(0xff394f));g.fillRoundRect(11,12,74,20,8,8);g.setColor(new Color(0x102238));g.setFont(new Font(Display.family,1,38));String s=""+java.time.LocalDate.now().getDayOfMonth();g.drawString(s,48-g.getFontMetrics().stringWidth(s)/2,71);}
        case "Shortcuts" -> {for(int k=0;k<2;k++){g.setColor(new Color(k==0?0x49caff:0xec558f));g.fillPolygon(new int[]{12,48,84,48},new int[]{57-22*k,34-22*k,57-22*k,80-22*k},4);}}
        case "Health" -> {g.setColor(new Color(0xf03060));g.fillOval(13,20,38,38);g.fillOval(45,20,38,38);g.fillPolygon(new int[]{15,48,81,48},new int[]{47,80,47,32},4);g.setColor(Color.WHITE);g.drawPolyline(new int[]{22,37,44,51,58,74},new int[]{46,46,32,59,46,46},6);}
        case "Circle" -> {g.drawOval(19,19,58,58);g.fillOval(36,27,24,24);g.fillArc(26,52,44,36,0,180);}
        default -> {g.fillRoundRect(13,14,70,32,9,9);g.fillRoundRect(13,53,32,29,9,9);g.fillRoundRect(51,53,32,29,9,9);}
    }
    g.dispose();return b;
 }
}
