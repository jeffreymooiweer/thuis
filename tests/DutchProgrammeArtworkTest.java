package nl.thuis.launcher;

import org.json.*;
import java.io.IOException;
import java.util.*;

public class DutchProgrammeArtworkTest {
    private static int checks;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    private static JSONObject programme(String title,String channel)throws Exception{return new JSONObject().put("title",title).put("channelTitle",channel).put("country","NL");}
    private static JSONObject page(String title,String image)throws Exception{return new JSONObject().put("titles",new JSONArray().put(title)).put("image",image);}
    public static void main(String[] args)throws Exception{
        String npo="https://assets-start.npo.nl/resources/2026/01/programme.jpg?dimensions=1200x675&resize_fit_method=cover";
        String kijk="https://images.talpa.digital/fetch/w_1200,h_627/test.jpg",guide="https://tvgidsassets.nl/upload/r/rtl-nieuws.jpg";
        JSONObject news=programme("NOS Journaal 20.00 uur","NL | NPO 1 HD");
        check(DutchProgrammeArtwork.candidate(news).url.equals("https://npo.nl/start/serie/nos-journaal"),"news time removed without changing EPG");
        check(DutchProgrammeArtwork.candidate(programme("NOS Studio Sport Voetbal","NPO 1")).title.equals("NOS Studio Sport"),"known sport series alias");
        check(DutchProgrammeArtwork.candidate(programme("EénVandaag","NPO 1")).url.endsWith("/eenvandaag"),"accent normalization");
        check(DutchProgrammeArtwork.candidate(programme("First Dates Nederland","NPO 3")).title.equals("First Dates"),"Dutch First Dates edition");
        check(DutchProgrammeArtwork.candidate(programme("Code van Coppens S02E03","SBS 6")).url.endsWith("/code-van-coppens"),"episode suffix separated");
        check(DutchProgrammeArtwork.candidate(programme("Hart van Nederland - Vroege Editie","SBS6")).url.endsWith("/hart-van-nederland-vroege-editie"),"explicit early edition retained");
        check(DutchProgrammeArtwork.candidate(programme("RTL Nieuws - 18:00 uur","RTL 4")).title.equals("RTL Nieuws"),"RTL news clock variant");
        check(DutchProgrammeArtwork.candidate(programme("RTL Weer - Laat","RTL 4")).title.equals("RTL Weer"),"RTL late weather variant");
        check(DutchProgrammeArtwork.candidate(programme("L1 Nieuws","L1 TV")).source.equals("TVgids.nl"),"regional programme mapping");
        check(DutchProgrammeArtwork.candidate(programme("L1 Nieuws","RTL 4"))==null,"regional map cannot bleed across channels");
        check(DutchProgrammeArtwork.candidate(programme("First Dates","Channel 4").put("country","GB"))==null,"foreign edition never queried");
        check(DutchProgrammeArtwork.candidate(programme("First Dates","NPO 1").put("country","BE"))==null,"explicit foreign country retained");
        check(DutchProgrammeArtwork.candidate(programme("First Dates","Unknown").put("country",""))==null,"language alone cannot select Dutch source");
        check(DutchProgrammeArtwork.candidate(programme("A film","NPO 3").put("category","Film"))==null,"movies use catalogue identity");
        check(new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo)).resolve(news).getString("art").equals(npo),"verified public programme picture");
        check(new DutchProgrammeArtwork(url->page("First Dates | NPO Start",npo)).resolve(news)==null,"wrong programme rejected");
        check(new DutchProgrammeArtwork(url->page("Sorry! Er is iets fout gegaan. | NPO Start",npo)).resolve(news)==null,"soft 404 rejected");
        check(new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",guide)).resolve(news)==null,"source CDN must match page");
        check(new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo).put("width",675).put("height",1200)).resolve(news)==null,"portrait metadata rejected");
        check(new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo).put("canonical","https://npo.nl/start/serie/nieuwsuur")).resolve(news)==null,"different canonical programme rejected");
        check(new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo).put("canonical",url+"/afleveringen")).resolve(news)!=null,"canonical episode listing accepted");
        JSONObject urk=new DutchProgrammeArtwork(url->page("Urk!",kijk)).resolve(programme("Urk!","SBS 6"));check(urk!=null&&urk.getString("artKind").equals("programme"),"general picture never claimed as episode still");
        String html="<html><head><meta content='NOS Journaal | NPO Start' property='og:title'><meta PROPERTY=\"og:image\" content=\""+npo.replace("&","&amp;")+"\"><meta property='og:image:width' content='1200'><meta property='og:image:height' content='675'></head><body><h1>NOS <b>Journaal</b></h1><script>var fake=\"<meta property='og:image' content='https://evil.test/x.jpg'>\";</script></body></html>";
        JSONObject parsed=DutchProgrammeArtwork.preview(html);check(parsed.getString("image").equals(npo),"HTML entities and reversed attributes");check(parsed.getJSONArray("titles").toString().contains("NOS Journaal"),"heading parsed independently of social title");
        check(new DutchProgrammeArtwork(url->parsed).resolve(news)!=null,"HTML preview verifies a real title");
        check(DutchProgrammeArtwork.preview("<h1>E&#233;nVandaag</h1>").getJSONArray("titles").getString(0).equals("EénVandaag"),"numeric HTML entities");
        check(DutchProgrammeArtwork.preview("<!--<meta property='og:image' content='bad'>--><script><meta property='og:image' content='also bad'>").getString("image").isEmpty(),"comments and truncated scripts ignored");
        check(DutchProgrammeArtwork.samePage("https://www.tvgids.nl/informatief/bureau-groningen/lineair","https://www.tvgids.nl/informatief/bureau-groningen"),"same guide programme redirect");
        for(String url:Arrays.asList("http://npo.nl/start/serie/news","https://npo.nl.evil.test/start/serie/news","https://npo.nl/start/serie/news?token=secret","https://user@npo.nl/start/serie/news","https://npo.nl/start/serie/../news","https://192.168.1.1/"))check(!DutchProgrammeArtwork.allowedPage(url),"unsafe or unrecognised page rejected");
        for(String url:Arrays.asList("http://assets-start.npo.nl/image.jpg","https://assets-start.npo.nl.evil.test/image.jpg","https://user@assets-start.npo.nl/image.jpg","https://assets-start.npo.nl:8443/image.jpg","file:///image.jpg","https://192.168.1.1/image.jpg"))check(!DutchProgrammeArtwork.image(url),"unsafe artwork rejected");
        check(!DutchProgrammeArtwork.samePage("https://npo.nl/start/serie/first-dates","https://npo.nl/start/serie/news"),"redirect cannot change identity");
        ProgrammeMetadataResolver.Catalogue empty=q->new JSONObject().put("unconfigured",true);ProgrammeMetadataResolver.Maze absent=q->new JSONArray();
        JSONObject resolved=new ProgrammeMetadataResolver(empty,absent,System::nanoTime,new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo))).resolve(news,"en");check(resolved.getString("art").equals(npo)&&resolved.optBoolean("lookupComplete"),"Dutch artwork works without catalogue credentials");
        check(ProgrammeMetadata.merge(news,resolved).getString("title").equals("NOS Journaal 20.00 uur"),"broadcast edition is not renamed");
        JSONObject none=new ProgrammeMetadataResolver(empty,absent,System::nanoTime,new DutchProgrammeArtwork(url->{throw new IOException();})).resolve(news,"nl");check(none.optString("art").isEmpty()&&!none.optBoolean("lookupComplete"),"source failure allows normal fallback and remains retryable");
        new ProgrammeMetadataResolver(empty,q->{throw new AssertionError("No redundant generic gallery search");},System::nanoTime,new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo))).resolve(news,"nl");checks++;
        ProgrammeMetadataResolver.Catalogue catalogue=q->{
            if(q.optString("op").equals("search"))return new JSONObject().put("items",new JSONArray().put(new JSONObject().put("catalogKey","tv:42").put("type","tv").put("title","NOS Journaal").put("countries",new JSONArray().put("NL"))));
            return new JSONObject().put("item",new JSONObject().put("art",q.optString("op").equals("episode")?"https://thuis.local/discovery-art/episode.jpg":"https://thuis.local/discovery-art/programme.jpg").put("summary","Catalogue description").put("type","tv"));
        };
        ProgrammeMetadataResolver withCatalogue=new ProgrammeMetadataResolver(catalogue,absent,System::nanoTime,new DutchProgrammeArtwork(url->page("NOS Journaal | NPO Start",npo)));
        JSONObject plainNews=programme("NOS Journaal","NPO 1");
        check(withCatalogue.resolve(plainNews,"nl").getString("art").equals(npo),"Dutch programme photo preferred to generic catalogue artwork");
        JSONObject episode=new JSONObject(plainNews.toString()).put("seasonNumber",1).put("episodeNumber",2);
        check(withCatalogue.resolve(episode,"nl").getString("art").endsWith("/episode.jpg"),"exact episode still retains priority");
        check(withCatalogue.resolve(episode.put("artFailed",true),"nl").getString("art").equals(npo),"broken episode still recovers with verified Dutch photo");
        JSONObject recovered=new ProgrammeMetadataResolver(catalogue,absent,System::nanoTime,new DutchProgrammeArtwork(url->{throw new IOException();})).resolve(plainNews,"nl");
        check(recovered.getString("art").endsWith("/programme.jpg")&&!recovered.getBoolean("lookupComplete"),"Dutch source outage never discards a healthy catalogue result");
        int[] pageCalls={0};new ProgrammeMetadataResolver(empty,absent,System::nanoTime,new DutchProgrammeArtwork(url->{pageCalls[0]++;return null;})).resolve(news.put("art","provider-art"),"nl");check(pageCalls[0]==0,"existing provider picture avoids web lookup");
        System.out.println("Dutch programme artwork: "+checks+" checks passed.");
    }
}
