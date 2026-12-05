package nl.thuis.launcher;
import org.json.*;

public final class PreviewMediaTest {
 static int checks;static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 static JSONObject plex(String video)throws Exception{return new JSONObject("{Media:[{container:'mkv',width:3840,height:2160,videoCodec:'hevc',Part:[{key:'/library/parts/123/456/file.mkv',Stream:["+video+"]}]}]}");}
 static JSONObject service(String video)throws Exception{return new JSONObject("{MediaSources:[{Id:'abc123',Container:'mkv',SupportsDirectPlay:true,MediaStreams:["+video+"]}]}");}
 public static void main(String[] args)throws Exception{
  JSONObject dv=plex("{streamType:1,codec:'hevc',DOVIPresent:true,DOVIProfile:5,colorTrc:'smpte2084',frameRate:23.976}");
  PreviewMedia.Source s=PreviewMedia.plex(dv,x->true);check(s!=null&&s.range.equals("dolby-vision")&&s.dolbyProfile==5,"DV5 remains Dolby Vision, not ordinary HDR10");check(s.codec.equals("video/dolby-vision")&&s.mime.equals("video/x-matroska"),"Dolby decoder and container are explicit");check(s.width==3840&&s.height==2160&&s.frameRate==23.976,"Validate actual original dimensions and rate");
  check(PreviewMedia.plex(dv,x->false)==null,"Unsupported screen or decoder cannot receive original DV");
  check(PreviewMedia.plex(plex("{streamType:1,DOVIPresent:1,colorTrc:'smpte2084'}"),x->true)==null,"Unknown DV profile never treated as an HDR10 base layer");
  check(PreviewMedia.plex(plex("{streamType:1,DOVIProfile:10}"),x->true)==null,"Unknown future profile is not silently enabled");
  s=PreviewMedia.plex(plex("{streamType:1,colorTrc:'smpte2084'}"),x->true);check(s!=null&&s.range.equals("hdr10"),"HDR10 from transfer metadata");
  s=PreviewMedia.plex(plex("{streamType:1,colorTrc:'arib-std-b67'}"),x->true);check(s!=null&&s.range.equals("hlg"),"HLG remains a separate display capability");
  check(PreviewMedia.plex(plex("{streamType:1,colorTrc:'bt709'}"),x->true)==null,"SDR keeps the lightweight preview path");
  JSONObject bad=plex("{streamType:1,DOVIProfile:5}");JSONObject part=bad.getJSONArray("Media").getJSONObject(0).getJSONArray("Part").getJSONObject(0);part.put("key","https://foreign.invalid/movie.mkv");check(PreviewMedia.plex(bad,x->true)==null,"No arbitrary source URL");part.put("key","/library/parts/123/456/../../secret");check(PreviewMedia.plex(bad,x->true)==null,"No traversal");part.put("key","/library/parts/123/456/file.mkv?X-Plex-Token=other");check(PreviewMedia.plex(bad,x->true)==null,"No injected token query");
  bad=plex("{streamType:1,DOVIProfile:5}");bad.getJSONArray("Media").getJSONObject(0).getJSONArray("Part").put(new JSONObject());check(PreviewMedia.plex(bad,x->true)==null,"Multi-part originals require timestamp mapping and are not selected");
  bad=plex("{streamType:1,DOVIProfile:5,width:99999}");check(PreviewMedia.plex(bad,x->true)==null,"Unbounded dimensions rejected");
  JSONObject choices=plex("{streamType:1,DOVIProfile:5}");choices.getJSONArray("Media").put(plex("{streamType:1,colorTrc:'smpte2084'}").getJSONArray("Media").getJSONObject(0));check(PreviewMedia.plex(choices,x->x.range.equals("hdr10")).range.equals("hdr10"),"Alternative compatible media version can be selected");
  JSONObject jf=service("{Type:'Video',Codec:'hevc',Width:3840,Height:2160,VideoRangeType:'DOVI',DvProfile:5}");s=PreviewMedia.service(jf,x->true);check(s!=null&&s.range.equals("dolby-vision")&&s.path.equals("abc123"),"Jellyfin/Emby uses a validated source identity");check(PreviewMedia.service(jf,x->false)==null,"Service source obeys same device capability check");
  check(PreviewMedia.service(service("{Type:'Video',Codec:'hevc',Width:1920,Height:1080,VideoRangeType:'DOVIWithHDR10'}"),x->true)==null,"Unknown service DV profile not guessed");
  s=PreviewMedia.service(service("{Type:'Video',Codec:'hevc',Width:3840,Height:2160,ColorTransfer:'smpte2084',VideoRangeType:'HDR10Plus'}"),x->true);check(s!=null&&s.range.equals("hdr10"),"HDR10+ may use its HDR10-compatible base");
  s=PreviewMedia.service(service("{Type:'Video',Codec:'hevc',Width:3840,Height:2160,DoviConfigurationRecord:{DvProfile:8}}"),x->true);check(s!=null&&s.dolbyProfile==8,"Nested Dolby metadata supported");
  jf.getJSONArray("MediaSources").getJSONObject(0).put("SupportsDirectPlay",false);check(PreviewMedia.service(jf,x->true)==null,"Server can forbid direct playback");jf.getJSONArray("MediaSources").getJSONObject(0).put("SupportsDirectPlay",true).put("RequiresOpening",true);check(PreviewMedia.service(jf,x->true)==null,"Never open external/live sessions as a static preview");
  jf.getJSONArray("MediaSources").getJSONObject(0).put("RequiresOpening",false).put("Id","../../secret");check(PreviewMedia.service(jf,x->true)==null,"Malformed service source id rejected");
  check(PreviewMedia.mime("exe").isEmpty(),"Only supported media containers accepted");
  System.out.println(checks+" original HDR preview metadata checks passed");
 }
}
