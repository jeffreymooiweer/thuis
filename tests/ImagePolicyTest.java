package nl.thuis.launcher;
public final class ImagePolicyTest {
 static int count;
 static void check(boolean result,String message){count++;if(!result)throw new AssertionError(message);}
 public static void main(String[] args){
        check(ImagePolicy.imageWidth(1280,720,false)==1280,"720p uses 720p artwork");
        check(ImagePolicy.imageWidth(1920,1080,false)==1920,"UI resolution wins over 4K panel");
        check(ImagePolicy.imageWidth(3840,2160,false)==3840,"4K UI gets 4K art");
        check(ImagePolicy.imageWidth(3840,2160,true)==1280,"low-memory limit");
        check(ImagePolicy.imageWidth(7680,4320,false)==3840,"8K art cap");
        check(ImagePolicy.imageWidth(0,0,false)==1280,"missing metrics fallback");
        check(ImagePolicy.cardWidth(3840)<1000,"cards do not decode 4K art");
        check(ImagePolicy.cardWidth(720)>=320,"small cards remain readable");
        check(ImagePolicy.iconSize(3840)>ImagePolicy.iconSize(1920),"icons adapt to UI size");
        check(ImagePolicy.iconSize(7680)<=320,"icon memory bounded");
  System.out.println(count+" artwork memory checks passed.");
 }
}
