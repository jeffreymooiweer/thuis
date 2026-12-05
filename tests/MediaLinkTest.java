package nl.thuis.launcher;
public final class MediaLinkTest {
 public static void main(String[] args){
  check(MediaLink.emby("server123","42").equals("emby://items/server123/42"));
  check(MediaLink.emby("bad/server","42").isEmpty());check(MediaLink.emby("server","../bad").isEmpty());
  check(MediaLink.jellyfin("0123456789abcdef0123456789abcdef").equals("01234567-89ab-cdef-0123-456789abcdef"));
  check(MediaLink.jellyfin("01234567-89ab-cdef-0123-456789abcdef").equals("01234567-89ab-cdef-0123-456789abcdef"));
  check(MediaLink.jellyfin("42").isEmpty());System.out.println("6 client handoff checks passed");
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
}
