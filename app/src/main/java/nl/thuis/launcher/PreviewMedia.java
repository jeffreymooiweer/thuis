package nl.thuis.launcher;

import java.util.*;
import org.json.*;

/** Original HDR candidates. Only trusted metadata is used; never a URL from the UI. */
final class PreviewMedia {
    static final class Source {
        final String path,mime,codec,range;final int width,height,dolbyProfile;final double frameRate;
        Source(String path,String mime,String codec,String range,int width,int height,int profile,double fps){this.path=path;this.mime=mime;this.codec=codec;this.range=range;this.width=width;this.height=height;dolbyProfile=profile;frameRate=fps;}
    }
    interface Support {boolean supports(Source source);}
    static String mime(String container){switch(container.toLowerCase(Locale.ROOT)){case "mkv":case "matroska":return "video/x-matroska";case "mp4":case "m4v":case "mov":return "video/mp4";default:return "";}}
    private static String codec(String name){switch(name.toLowerCase(Locale.ROOT)){case "hevc":case "h265":return "video/hevc";case "h264":case "avc":return "video/avc";case "av1":return "video/av01";case "vp9":return "video/x-vnd.on2.vp9";default:return "";}}
    private static Source source(String path,String container,String codec,String transfer,String rangeName,boolean dolby,int profile,int width,int height,double fps){
        String mime=mime(container),type=codec(codec),range="";transfer=transfer.toLowerCase(Locale.ROOT);rangeName=rangeName.toLowerCase(Locale.ROOT);
        if(dolby||profile>0||rangeName.contains("dovi")||rangeName.contains("dolby")){if(profile<1||profile>9)return null;range="dolby-vision";type="video/dolby-vision";}
        else if(transfer.equals("smpte2084")||transfer.equals("smpte-st-2084")||transfer.equals("pq")||rangeName.startsWith("hdr10"))range="hdr10";
        else if(transfer.equals("arib-std-b67")||transfer.equals("hlg")||rangeName.equals("hlg"))range="hlg";
        if(mime.isEmpty()||type.isEmpty()||range.isEmpty()||width<=0||height<=0||width>7680||height>4320)return null;
        return new Source(path,mime,type,range,width,height,profile,Double.isFinite(fps)&&fps>0&&fps<=240?fps:0);
    }
    static Source plex(JSONObject item,Support support){
        JSONArray media=item.optJSONArray("Media");if(media==null)return null;
        for(int i=0;i<Math.min(media.length(),12);i++){JSONObject m=media.optJSONObject(i);if(m==null)continue;JSONArray parts=m.optJSONArray("Part");if(parts==null||parts.length()!=1)continue;JSONObject part=parts.optJSONObject(0);if(part==null)continue;String path=part.optString("key");if(!path.matches("/library/parts/[0-9]{1,20}/(?:[0-9]{1,20}/)?file(?:\\.[a-zA-Z0-9]{1,6})?"))continue;
            JSONArray streams=part.optJSONArray("Stream");if(streams==null)continue;for(int j=0;j<Math.min(streams.length(),64);j++){JSONObject s=streams.optJSONObject(j);if(s==null||s.optInt("streamType")!=1)continue;
                Source candidate=source(path,part.optString("container",m.optString("container")),s.optString("codec",m.optString("videoCodec")),s.optString("colorTrc"),s.optString("videoRangeType"),s.optBoolean("DOVIPresent")||s.optInt("DOVIPresent")==1,s.optInt("DOVIProfile"),s.optInt("width",m.optInt("width")),s.optInt("height",m.optInt("height")),s.optDouble("frameRate",0));
                if(candidate!=null&&support.supports(candidate))return candidate;break;
            }
        }return null;
    }
    static Source service(JSONObject item,Support support){
        JSONArray sources=item.optJSONArray("MediaSources");if(sources==null)return null;
        for(int i=0;i<Math.min(sources.length(),12);i++){JSONObject m=sources.optJSONObject(i);if(m==null||!MediaData.id(m.optString("Id"))||m.optBoolean("RequiresOpening")||m.optBoolean("IsInfiniteStream")||m.has("SupportsDirectPlay")&&!m.optBoolean("SupportsDirectPlay"))continue;
            JSONArray streams=m.optJSONArray("MediaStreams");if(streams==null)streams=item.optJSONArray("MediaStreams");if(streams==null)continue;
            for(int j=0;j<Math.min(streams.length(),64);j++){JSONObject s=streams.optJSONObject(j);if(s==null||!"Video".equalsIgnoreCase(s.optString("Type"))||s.optBoolean("IsAttachedPic"))continue;
                JSONObject dv=s.optJSONObject("DoviConfigurationRecord");int profile=s.optInt("DvProfile",dv==null?0:dv.optInt("DvProfile"));
                Source candidate=source(m.optString("Id"),m.optString("Container"),s.optString("Codec"),s.optString("ColorTransfer"),s.optString("VideoRangeType"),false,profile,s.optInt("Width"),s.optInt("Height"),s.optDouble("RealFrameRate",s.optDouble("AverageFrameRate",0)));
                if(candidate!=null&&support.supports(candidate))return candidate;break;
            }
        }return null;
    }
}
