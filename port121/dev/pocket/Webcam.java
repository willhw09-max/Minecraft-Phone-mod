package dev.pocket;

/** 1.21.11 does not ship the SDL camera binding. In-game video remains available. */
final class Webcam implements AutoCloseable {
    static boolean available(){return false;}
    void tick(Phone p,boolean visible){if(!p.webcamCall.isEmpty())p.endWebcam();}
    void draw(Phone p,boolean visible){}
    public void close(){}
}