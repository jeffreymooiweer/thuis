package nl.thuis.launcher;

import org.json.*;

public final class TitleLogoTest {
    private static int checks;
    private static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    private static JSONObject plex(String type,String key) throws Exception{return new JSONObject().put("type",type).put("ratingKey",key);}
    private static JSONObject service(String type,String id) throws Exception{return new JSONObject().put("Type",type).put("Id",id);}
    public static void main(String[] args) throws Exception {
        check(PlexData.logoPath(plex("movie","12")).equals("/library/metadata/12/clearLogo"),"Movie uses server clearLogo endpoint");
        check(PlexData.logoPath(plex("show","8")).equals("/library/metadata/8/clearLogo"),"Show logo");
        JSONObject episode=plex("episode","10").put("grandparentRatingKey","8").put("parentRatingKey","9");
        check(PlexData.logoPath(episode).equals("/library/metadata/8/clearLogo"),"Episode uses series, not season");
        check(PlexData.logoPath(plex("season","9").put("parentRatingKey","8")).equals("/library/metadata/8/clearLogo"),"Season uses series");
        check(PlexData.logoPath(plex("episode","10")).isEmpty(),"No wrong episode logo if series unknown");
        for(String bad:new String[]{"../8","8?token=secret","8/clearLogo","https://elsewhere/8","","123456789012345678901"})check(PlexData.logoPath(plex("movie",bad)).isEmpty(),"Reject untrusted Plex identifier");
        check(PlexData.logoPath(plex("track","8")).isEmpty(),"Only video titles");
        JSONObject payload=new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(episode.put("title","Episode").put("grandparentTitle","Series"))));
        JSONObject parsed=PlexData.items(payload,"server","continue",p->p,p->p,p->p,p->"native-logo:"+p).getJSONObject(0);
        check(parsed.getString("titleLogo").equals("native-logo:/library/metadata/8/clearLogo"),"Logo reaches frontend metadata");
        check(parsed.getString("title").equals("Series"),"Accessible title retained");
        MediaData.Artwork art=(id,type,tag)->id+"/"+type+"/"+tag;
        JSONObject movie=service("Movie","film1").put("ImageTags",new JSONObject().put("Logo","revision1"));
        check(MediaData.titleLogo(movie,art).equals("film1/Logo/revision1"),"Service logo and revision");
        check(MediaData.titleLogo(service("Series","show1"),art).equals("show1/Logo/"),"Older servers without logo tags can still serve a logo");
        JSONObject showEpisode=service("Episode","episode1").put("SeriesId","show1").put("ParentLogoItemId","show2").put("ParentLogoImageTag","revision2");
        check(MediaData.titleLogo(showEpisode,art).equals("show2/Logo/revision2"),"Advertised parent logo preferred");
        showEpisode.remove("ParentLogoItemId");showEpisode.remove("ParentLogoImageTag");
        check(MediaData.titleLogo(showEpisode,art).equals("show1/Logo/"),"Series id fallback");
        check(MediaData.titleLogo(service("Season","season1").put("SeriesId","show1"),art).equals("show1/Logo/"),"Season uses series");
        check(MediaData.titleLogo(service("Episode","episode1"),art).isEmpty(),"Missing series stays text");
        check(MediaData.titleLogo(service("Movie","../../accounts"),art).isEmpty(),"Service identifiers validated");
        check(MediaData.titleLogo(service("Folder","folder1"),art).isEmpty(),"Folders have no title logo");
        JSONObject result=MediaData.items(new JSONArray().put(movie),"jellyfin","server","library","recent",art).getJSONObject(0);
        check(result.getString("titleLogo").equals("film1/Logo/revision1"),"Jellyfin adapter publishes logo");
        check(MediaData.items(new JSONArray().put(movie),"emby","server","library","recent",art).getJSONObject(0).getString("titleLogo").equals(result.getString("titleLogo")),"Emby has the same behavior");
        check(ImagePolicy.logoWidth(3840)==1280,"Large UI has bounded sharp logo");
        check(ImagePolicy.logoWidth(1280)==640,"Low-memory policy also bounds logos");
        check(ImagePolicy.logoSample(12000,8000,1280)==0,"Reject oversized decoded image");
        check(ImagePolicy.logoSample(0,500,1280)==0,"Reject invalid image dimensions");
        check(ImagePolicy.logoSample(8000,4000,1280)==4,"Large artwork downsampled before decoding");
        check(ImagePolicy.logoSample(800,300,1280)==1,"Small artwork stays native size");
        ArtworkFailures failures=new ArtworkFailures();
        check(!failures.blocked("missing",1000),"First logo request allowed");failures.missing("missing",1000);
        check(failures.blocked("missing",2000),"Missing logo is not fetched on every slide");
        check(!failures.blocked("missing",301000),"Missing artwork can be retried later");
        failures.missing("other-server",2000);failures.clear();check(!failures.blocked("other-server",2001),"Account changes clear negative cache");
        failures.missing("old",1000);for(int i=0;i<128;i++)failures.missing("logo"+i,1000);
        check(!failures.blocked("old",1001),"Cache stays bounded");
        System.out.println(checks+" title-logo checks passed.");
    }
}
