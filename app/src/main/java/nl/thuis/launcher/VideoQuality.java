package nl.thuis.launcher;

import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Source-file quality only; never inferred from artwork, title or TV resolution. */
final class VideoQuality {
    static String declared(String value) {
        switch(value.trim().toLowerCase(Locale.ROOT)) {
            case "8k":case "4320":case "4320p":return "8K";
            case "4k":case "2160":case "2160p":case "uhd":return "4K";
            case "1440":case "1440p":case "qhd":return "1440p";
            case "1080":case "1080p":return "1080p";
            case "1080i":return "1080i";
            case "720":case "720p":return "720p";
            case "576":case "576p":return "576p";
            case "480":case "480p":return "480p";
            case "sd":return "SD";
            case "hd":return "HD";
            default:return "";
        }
    }
    static String dimensions(int width,int height) {
        if(width<=0||height<=0||width>32768||height>32768)return "";
        // Width also identifies the standard tier of letterbox-cropped movies.
        int wide=Math.max(width,height),shortSide=Math.min(width,height);
        if(wide>=7680||shortSide>=4320)return "8K";
        if(wide>=3840||shortSide>=2160)return "4K";
        if(wide>=2560||shortSide>=1440)return "1440p";
        if(wide>=1920||shortSide>=1080)return "1080p";
        if(wide>=1280||shortSide>=720)return "720p";
        if(shortSide>=576)return "576p";
        if(shortSide>=480)return "480p";
        return "SD";
    }
    static String plex(JSONObject item) {
        JSONArray media=item.optJSONArray("Media");JSONObject first=media==null?null:media.optJSONObject(0);
        if(first==null)return "";
        String quality=declared(first.optString("videoResolution"));
        return quality.isEmpty()?dimensions(first.optInt("width"),first.optInt("height")):quality;
    }
    static String streams(JSONArray streams) {
        if(streams!=null)for(int i=0;i<Math.min(streams.length(),32);i++){
            JSONObject stream=streams.optJSONObject(i);
            if(stream==null||!"Video".equalsIgnoreCase(stream.optString("Type"))||stream.optBoolean("IsAttachedPic"))continue;
            String quality=dimensions(stream.optInt("Width"),stream.optInt("Height"));
            if(!quality.isEmpty())return "1080p".equals(quality)&&stream.optBoolean("IsInterlaced")?"1080i":quality;
        }
        return "";
    }
    static String service(JSONObject item) {
        String quality=streams(item.optJSONArray("MediaStreams"));if(!quality.isEmpty())return quality;
        JSONArray sources=item.optJSONArray("MediaSources");JSONObject first=sources==null?null:sources.optJSONObject(0);
        return first==null?"":streams(first.optJSONArray("MediaStreams"));
    }
}
