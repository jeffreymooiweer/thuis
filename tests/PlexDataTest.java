package nl.thuis.launcher;
import org.json.*;
public final class PlexDataTest {
    static int checks=0;
    static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    public static void main(String[] args)throws Exception{
        check(PlexData.allowedConnection("https://192-168-1-2.abcd.plex.direct:32400"),"Secure Plex direct host");
        check(PlexData.allowedConnection("http://192.168.1.2:32400"),"Private IPv4 fallback");
        check(PlexData.allowedConnection("http://172.16.0.2:32400"),"RFC1918 network");
        for(String bad:new String[]{"http://8.8.8.8:32400","http://192.168.1.999:32400","https://user:secret@host/","https://host/path","file:///etc/passwd","http://example.org:32400","https://host/?token=x"})check(!PlexData.allowedConnection(bad),"Reject "+bad);
        check(PlexData.allowedArt("/library/metadata/12/art/456"),"Local metadata image");
        for(String bad:new String[]{"https://evil.example/image","//evil.example/image","/library/../secret","/library/https://evil.example","/accounts/token"})check(!PlexData.allowedArt(bad),"Reject foreign image");
        JSONObject r=new JSONObject("{\"MediaContainer\":{\"Metadata\":[{\"ratingKey\":\"12\",\"type\":\"movie\",\"title\":\"Movie\",\"art\":\"/library/metadata/12/art/1\",\"duration\":120000,\"viewOffset\":60000,\"Genre\":[{\"tag\":\"Drama\"}],\"Media\":[{\"videoResolution\":\"4k\"}]},{\"ratingKey\":\"13\",\"type\":\"episode\",\"title\":\"Episode\",\"grandparentTitle\":\"Series\",\"parentIndex\":2,\"index\":3,\"grandparentArt\":\"/library/metadata/2/art/1\"},{\"ratingKey\":\"14\",\"type\":\"track\",\"title\":\"Not video\"},{\"ratingKey\":\"12\",\"type\":\"movie\"},{\"ratingKey\":\"evil/route\",\"type\":\"movie\"}]}}");
        JSONArray items=PlexData.items(r,"server123","continue",path->PlexData.allowedArt(path)?"local-image":"");
        check(items.length()==2,"Only unique personal video items");
        check(items.getJSONObject(0).getString("quality").equals("4K"),"Resolution only from media metadata");
        check(items.getJSONObject(1).getString("title").equals("Series"),"Episode uses series title");
        check(items.getJSONObject(1).getString("subtitle").contains("S2 · A3"),"Episode metadata retained");
        check(items.getJSONObject(0).getLong("viewOffset")==60000,"Keep resume progress");
        String link=PlexData.deepLink("server123",items.getJSONObject(0));
        check(link.equals("plex://libraries/server123/unmatched/%2Flibrary%2Fmetadata%2F12"),"Encoded current movie route");
        check(!link.contains("token"),"No credentials in deep links");
        check(PlexData.items(new JSONObject("{\"MediaContainer\":{}}"),"s","recent",p->p).length()==0,"Empty library accepted");
        check("image/jpeg".equals(PlexData.imageMime(new byte[]{(byte)255,(byte)216,(byte)255,0,0,0,0,0,0,0,0,0})),"JPEG MIME restored from cache");
        check("image/png".equals(PlexData.imageMime(new byte[]{(byte)137,80,78,71,13,10,26,10,0,0,0,0})),"PNG MIME restored from cache");
        check("image/webp".equals(PlexData.imageMime("RIFF0000WEBP".getBytes("US-ASCII"))),"WebP MIME restored from cache");
        check(PlexData.imageMime("<svg onload='bad'>".getBytes("US-ASCII"))==null,"Reject active image documents");
        check(PlexData.imageMime(new byte[2])==null,"Reject incomplete image header");
        JSONObject e=new JSONObject().put("ratingKey","31").put("type","episode").put("thumb","/library/metadata/31/thumb").put("grandparentThumb","/library/metadata/8/thumb").put("grandparentArt","/library/metadata/8/art");
        JSONObject fixture=new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(e)));
        JSONObject portrait=PlexData.items(fixture,"s","continue",p->"hero:"+p,p->"card:"+p,p->"poster:"+p).getJSONObject(0);
        check(portrait.getString("posterArt").equals("poster:/library/metadata/8/thumb"),"Episode uses series poster, not its landscape still");
        check(portrait.getString("cardArt").equals("card:/library/metadata/8/art"),"Home card keeps its landscape artwork");
        check(portrait.getString("art").equals("hero:/library/metadata/8/art"),"Hero artwork is unchanged");
        e.remove("grandparentThumb");
        check(PlexData.items(fixture,"s","continue",p->p).getJSONObject(0).getString("posterArt").isEmpty(),"Missing series poster is explicit; never relabel an episode still as a poster");
        System.out.println("Plex data and URL policy: "+checks+" assertions passed.");
    }
}
