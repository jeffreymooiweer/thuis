package nl.thuis.launcher;

/** Bounds artwork and icon memory; never changes a display or render surface. */
final class ImagePolicy {
    static int imageWidth(int width, int height, boolean lowRam) {
        int longest = Math.max(width, height);
        if (longest <= 0) longest = 1280;
        return Math.max(320, Math.min(longest, lowRam ? 1280 : 3840));
    }
    static int cardWidth(int imageWidth) {
        return Math.max(320, Math.min(960, (int)Math.ceil(imageWidth * 0.24 / 16) * 16));
    }
    static int iconSize(int width) {
        return Math.max(96, Math.min(320, (int)Math.ceil(width * 0.065 / 16) * 16));
    }
    static int logoWidth(int width) { return Math.max(320,Math.min(1280,width/2)); }
    static int logoSample(int width,int height,int maxWidth) {
        if(width<=0||height<=0||(long)width*height>64000000L)return 0;
        int sample=1;while(width/sample>maxWidth*2||height/sample>maxWidth)sample*=2;return sample;
    }
}
