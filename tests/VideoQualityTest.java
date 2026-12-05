package nl.thuis.launcher;

import org.json.JSONArray;
import org.json.JSONObject;

public final class VideoQualityTest {
    static int checks;
    static void equal(Object expected,Object actual,String message) {
        checks++;if(!expected.equals(actual))throw new AssertionError(message+": expected "+expected+", got "+actual);
    }
    static JSONObject video(int w,int h)throws Exception{return new JSONObject().put("Type","Video").put("Width",w).put("Height",h);}
    public static void main(String[] args)throws Exception {
        for(String[] pair:new String[][]{{"4k","4K"},{"2160","4K"},{" 1080P ","1080p"},{"1080i","1080i"},{"720","720p"},{"480","480p"},{"sd","SD"},{"8k","8K"},{"1440","1440p"},{"HD","HD"},{"unknown",""},{"2K",""}})
            equal(pair[1],VideoQuality.declared(pair[0]),"Declared source quality");
        equal("4K",VideoQuality.dimensions(3840,1600),"Letterboxed UHD movie");
        equal("1080p",VideoQuality.dimensions(1920,800),"Letterboxed Full HD movie");
        equal("720p",VideoQuality.dimensions(1280,720),"HD video");
        equal("576p",VideoQuality.dimensions(720,576),"PAL video");
        equal("480p",VideoQuality.dimensions(720,480),"NTSC video");
        equal("SD",VideoQuality.dimensions(640,360),"Do not inflate low-resolution video");
        equal("",VideoQuality.dimensions(0,2160),"Incomplete dimensions");
        equal("",VideoQuality.dimensions(999999,2160),"Invalid dimensions");
        JSONObject plex=new JSONObject().put("Media",new JSONArray().put(new JSONObject().put("videoResolution","1080")).put(new JSONObject().put("videoResolution","4k")));
        equal("1080p",VideoQuality.plex(plex),"Use first edition, not best of unrelated alternates");
        equal("4K",VideoQuality.plex(new JSONObject().put("Media",new JSONArray().put(new JSONObject().put("width",3840).put("height",1600)))),"Dimensions are a fallback");
        equal("",VideoQuality.plex(new JSONObject().put("title","4K film").put("width",3840).put("height",2160)),"No quality inferred from a title or art dimensions");
        JSONArray streams=new JSONArray().put(new JSONObject().put("Type","Audio").put("Width",3840).put("Height",2160)).put(video(3840,2160).put("IsAttachedPic",true)).put(video(1280,720));
        equal("720p",VideoQuality.streams(streams),"Ignore audio and attached cover art");
        equal("1080i",VideoQuality.streams(new JSONArray().put(video(1920,1080).put("IsInterlaced",true))),"Retain interlaced source indication");
        equal("720p",VideoQuality.service(new JSONObject().put("MediaStreams",streams)),"Top-level Emby/Jellyfin streams");
        equal("720p",VideoQuality.service(new JSONObject().put("MediaSources",new JSONArray().put(new JSONObject().put("MediaStreams",streams)))),"Nested stream fallback");
        equal("",VideoQuality.service(new JSONObject()),"Missing metadata is not a quality claim");
        JSONObject raw=new JSONObject().put("Id","movie1").put("Type","Movie").put("Name","Movie").put("MediaStreams",streams);
        for(String provider:new String[]{"emby","jellyfin"}){
            JSONObject item=MediaData.items(new JSONArray().put(raw),provider,"server","library","recent",(i,t,g)->"").getJSONObject(0);
            equal("720p",item.getString("quality"),provider+" parser includes source quality");
            raw.remove("MediaStreams");
            equal(false,MediaData.items(new JSONArray().put(raw),provider,"server","library","recent",(i,t,g)->"").getJSONObject(0).has("quality"),provider+" omits absent quality");
            raw.put("MediaStreams",streams);
        }
        plex.put("ratingKey","123").put("type","movie").put("title","Film");
        JSONObject container=new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(plex)));
        equal("1080p",PlexData.items(container,"server","recent",p->"").getJSONObject(0).getString("quality"),"Plex retains Full HD, not a generic HD label");
        System.out.println("Video quality: "+checks+" assertions passed.");
    }
}
