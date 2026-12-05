package nl.thuis.launcher;
import org.json.*;
public final class LivePlayerGuideTest {
 static int n;static void check(boolean value){n++;if(!value)throw new AssertionError("Live player guide assertion "+n);}
 public static void main(String[] args)throws Exception {
  JSONArray rows=new JSONArray().put(LiveTvData.program("one","Second","",2000,3000)).put(LiveTvData.program("two","Other","",1000,3000)).put(LiveTvData.program("one","First","",1000,2000)).put(LiveTvData.program("one","Invalid","",5000,4000));
  LivePlayerGuide guide=new LivePlayerGuide(rows);
  check(guide.now("one",999).length()==0);check(guide.now("one",1000).getString("title").equals("First"));check(guide.now("one",2000).getString("title").equals("Second"));check(guide.now("one",3000).length()==0);
  check(guide.next("one",999).getString("title").equals("First"));check(guide.next("one",1500).getString("title").equals("Second"));check(guide.next("one",2000).length()==0);check(guide.now("missing",1500).length()==0);check(new LivePlayerGuide(null).next("one",0).length()==0);
  JSONObject p=guide.now("one",1500);check(LivePlayerGuide.progress(p,1500)==.5f);check(LivePlayerGuide.progress(p,500)==0);check(LivePlayerGuide.progress(p,3000)==1);check(LivePlayerGuide.progress(new JSONObject(),100)==0);
  String xml="<tv><programme channel='one' start='20261028080000 Z' stop='20261028090000 Z'><title>Example</title><sub-title>The return</sub-title><episode-num system='onscreen'>S2 E3</episode-num><category>Drama</category><rating system='age'><value>12</value></rating><desc>A synopsis</desc></programme></tv>";
  java.util.List<LiveTvData.Channel> channels=java.util.Collections.singletonList(new LiveTvData.Channel("demo","1","One","1","","one","https://example.invalid",false));
  JSONObject metadata=LiveTvData.xmltv(xml.getBytes("UTF-8"),channels,0,Long.MAX_VALUE).getJSONObject(0);
  check(metadata.getString("subtitle").equals("The return"));check(metadata.getString("episode").equals("S2 E3"));check(metadata.getString("category").equals("Drama"));check(metadata.getString("rating").equals("12"));check(metadata.getString("summary").equals("A synopsis"));
  LiveTvData.Channel a=new LiveTvData.Channel("s","a","Now","1","","","https://example.invalid",false),b=new LiveTvData.Channel("s","b","Upcoming","2","","","https://example.invalid",false);
  java.util.List<LiveTvData.Channel> zap=java.util.Arrays.asList(a,b);check(LivePlayerGuide.zapScope(zap,java.util.Collections.singleton(b.id),a.id).size()==1);check(LivePlayerGuide.zapScope(zap,java.util.Collections.singleton(b.id),b.id).size()==2);check(LivePlayerGuide.zapScope(zap,null,a.id).size()==2);
  check(LivePlayerGuide.skipIds(new JSONArray().put(a.id).put("invalid").put("https://example.invalid")).equals(java.util.Collections.singletonList(a.id)));
  System.out.println("Live player guide: "+n+" assertions passed.");
 }
}
