package nl.thuis.launcher;
import org.json.*;import java.nio.file.*;
public final class ServiceContractTest {
 public static void main(String[] args)throws Exception{
  for(String provider:new String[]{"jellyfin","emby"}){
   JSONObject raw=new JSONObject(new String(Files.readAllBytes(Paths.get("tests/fixtures/"+provider+"-lab.json")),"UTF-8"));
   JSONArray a=MediaData.items(raw.getJSONArray("recent"),provider,"fixture","library","recent",(i,t,g)->"art");
   JSONArray r=MediaData.items(raw.getJSONArray("resume"),provider,"fixture","library","continue",(i,t,g)->"art");
   if(a.length()!=1||r.length()!=1)throw new AssertionError("Real server lists");JSONObject m=r.getJSONObject(0);
   if(m.getLong("viewOffset")!=300000||m.getLong("duration")!=600000)throw new AssertionError("Tick conversion");
   PreviewData.Window window=PreviewData.recap(m.getLong("viewOffset"),m.getLong("duration"));if(window.start!=240000||window.end!=300000)throw new AssertionError("Real recap endpoints");
   if(PreviewData.localTrailer(raw.getJSONArray("trailers"))==null)throw new AssertionError("Real local trailer");
   String link=provider.equals("emby")?MediaLink.emby("lab-server",m.getString("nativeId")):MediaLink.jellyfin(m.getString("nativeId"));if(link.isEmpty())throw new AssertionError("Real item handoff");
   System.out.println(provider+" "+raw.getString("serverVersion")+": recorded server metadata, resume, trailer and handoff passed");
  }
 }
}
