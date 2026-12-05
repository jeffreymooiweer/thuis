package nl.thuis.launcher;
import org.json.*;
import java.util.*;

public final class ChannelVariantsTest {
    static int checks;
    static void check(boolean condition){checks++;if(!condition)throw new AssertionError("Check "+checks);}
    static LiveTvData.Channel c(String id,String name){return new LiveTvData.Channel("src_test",id,name,id,"EU | NETHERLANDS GENERAL",id,"https://provider.test/"+id,false);}
    static List<LiveTvData.Channel> group(LiveTvData.Channel... channels){return ChannelVariants.group(Arrays.asList(channels),new JSONObject(),ChannelVariants.ANY);}
    public static void main(String[] args)throws Exception {
        LiveTvData.Channel fhd=c("1","NL| NPO 1 FHD"),hd=c("2","NPO1 HD"),hevc=c("3","NPO 1 HEVC");
        List<LiveTvData.Channel> result=group(fhd,hd,hevc);check(result.size()==1);LiveTvData.Channel one=result.get(0);
        check(one.title.equals("NPO 1"));check(one.members().size()==3);check(one.variantId.equals(fhd.id));check(one.stream.equals(fhd.stream));
        check(ChannelVariants.identity(hevc).height==0);check(ChannelVariants.identity(hevc).codec.equals("hevc"));
        check(group(fhd,c("4","NPO 1 Extra FHD"),c("5","NPO 1 +1 HD")).size()==3);
        check(group(c("6","BBC One London HD"),c("7","BBC One Scotland HD")).size()==2);
        check(group(c("8","FR | TF1 HD"),c("9","BE | TF1 FHD")).size()==2);
        check(group(c("10","News HD").metadata("same","NL","en"),c("11","News FHD").metadata("same","NL","fr")).size()==2);
        check(group(c("12","News HD").metadata("east","NL",""),c("13","News FHD").metadata("west","NL",""),c("14","News HEVC")).size()==3);
        check(group(c("15","News"),c("16","News")).size()==2); // Unlabelled names alone are insufficient.
        check(group(c("15","News").metadata("news","",""),c("16","News").metadata("news","","")).size()==1);
        check(group(c("29","News").metadata("news","",""),c("30","News")).size()==2);
        check(group(c("30","News"),c("29","News").metadata("news","","")).size()==2);
        check(group(c("17","AR | العربية HD"),c("18","AR | العربية FHD")).size()==1);
        check(group(c("19","🇳🇱 NPO 1 (1080p)"),fhd).size()==1);
        check(group(c("20","NPO 1 FHD"),new LiveTvData.Channel("src_other","21","NPO 1 HD","1","NL","","https://other.test",false)).size()==2);
        check(group(c("22","ES | Canal+ HD"),c("23","ES | Canal HD")).size()==2);
        check(group(c("24","UK | BBC One HD"),c("25","GB | BBC One FHD")).size()==1);
        check(ChannelVariants.identity(c("26","DE | ZDF [FHD] [H.265]")).height==1080);
        check(ChannelVariants.identity(c("26","DE | ZDF [FHD] [H.265]")).codec.equals("hevc"));
        JSONObject preferences=new JSONObject().put("quality","hd");
        check(ChannelVariants.group(Arrays.asList(fhd,hd,hevc),preferences,ChannelVariants.ANY).get(0).variantId.equals(hd.id));
        preferences.put("preferred",new JSONObject().put(one.id,hevc.id));
        LiveTvData.Channel chosen=ChannelVariants.group(Arrays.asList(fhd,hd,hevc),preferences,ChannelVariants.ANY).get(0);
        check(chosen.variantId.equals(hevc.id));check(chosen.id.equals(one.id));check(chosen.tvg.equals(hevc.tvg));
        check(ChannelVariants.group(Arrays.asList(fhd,hd),preferences,ChannelVariants.ANY).get(0).variantId.equals(hd.id)); // Removed preferred stream falls back.
        check(ChannelVariants.group(Arrays.asList(hd,fhd),new JSONObject(),ChannelVariants.ANY).get(0).id.equals(one.id));
        check(ChannelVariants.group(Arrays.asList(fhd),new JSONObject(),ChannelVariants.ANY).get(0).id.equals(one.id));
        LiveTvData.Channel high=c("27","NPO 1 UHD HEVC");
        check(ChannelVariants.group(Arrays.asList(high,fhd),new JSONObject(),(codec,height)->!codec.equals("hevc")).get(0).variantId.equals(fhd.id));
        JSONObject disabled=new JSONObject().put("enabled",false);List<LiveTvData.Channel> separate=ChannelVariants.group(Arrays.asList(fhd,hd,hevc),disabled,ChannelVariants.ANY);
        check(separate.size()==3);check(separate.get(0).id.equals(fhd.id));check(separate.get(0).matches(one.id));
        JSONObject split=new JSONObject().put("separate",new JSONArray().put(fhd.id).put(hd.id).put(hevc.id));
        check(ChannelVariants.group(Arrays.asList(fhd,hd,hevc),split,ChannelVariants.ANY).size()==3);
        LiveTvData.Channel different=c("28","First national channel");JSONObject manual=new JSONObject().put("manualGroups",new JSONObject().put("fixture",new JSONObject().put("title","My channel").put("members",new JSONArray().put(fhd.id).put(different.id))));
        List<LiveTvData.Channel> merged=ChannelVariants.group(Arrays.asList(fhd,different),manual,ChannelVariants.ANY);check(merged.size()==1);check(merged.get(0).title.equals("My channel"));check(merged.get(0).members().size()==2);
        check(ChannelVariants.group(Arrays.asList(fhd,different),new JSONObject(manual.toString()),ChannelVariants.ANY).get(0).id.equals(merged.get(0).id));
        check(ChannelVariants.find(group(fhd,hd,hevc),hd.id).members().size()==3);
        JSONArray guide=new JSONArray().put(LiveTvData.program(fhd.id,"HD feed","",1000,2000)).put(LiveTvData.program(hevc.id,"Chosen feed","",1000,2000));
        JSONArray mapped=ChannelVariants.programs(guide,Arrays.asList(chosen));check(mapped.length()==1);check(mapped.getJSONObject(0).getString("channel").equals(chosen.id));check(mapped.getJSONObject(0).getString("title").equals("Chosen feed"));
        JSONObject detail=ChannelVariants.describe(chosen,preferences,ChannelVariants.ANY);check(detail.getJSONArray("variants").length()==3);check(!detail.toString().contains("https://provider.test"));check(!detail.toString().contains("password"));
        check(ChannelVariants.describe(group(fhd,hd).get(0),preferences,ChannelVariants.ANY).optString("preferred").isEmpty());
        LiveTvData.Channel membership=c("31","NPO 1 HD");membership.groups.add("News");check(group(fhd,membership).get(0).publicJson().getJSONArray("groups").toString().contains("News"));
        String m3u="#EXTM3U\n#EXTINF:-1 tvg-id=\"npo1\" tvg-country=\"NL\" tvg-language=\"nl\",NPO 1 HD\nhttps://provider.test/hd\n#EXTINF:-1 tvg-id=\"npo1\" tvg-country=\"NL\" tvg-language=\"nl\",NPO 1 FHD\nhttps://provider.test/fhd\n";
        List<LiveTvData.Channel> imported=LiveTvData.playlist(m3u,"src_m3u","https://provider.test");check(imported.size()==2);check(imported.get(0).country.equals("NL"));check(imported.get(0).epgId.equals("npo1"));check(ChannelVariants.group(imported,new JSONObject(),ChannelVariants.ANY).size()==1);
        String repeated=m3u+"#EXTINF:-1 tvg-id=\"npo1\" group-title=\"News\",NPO 1 HD\nhttps://provider.test/hd\n";
        List<LiveTvData.Channel> repeatedList=LiveTvData.playlist(repeated,"src_m3u","https://provider.test");check(repeatedList.size()==2);check(repeatedList.get(0).groups.contains("News"));
        List<LiveTvData.Channel> many=new ArrayList<>();for(int i=0;i<1600;i++){many.add(c("a"+i,"Channel "+i+" HD"));many.add(c("b"+i,"Channel "+i+" FHD"));many.add(c("c"+i,"Channel "+i+" HEVC"));}
        long start=System.nanoTime();check(ChannelVariants.group(many,new JSONObject(),ChannelVariants.ANY).size()==1600);check((System.nanoTime()-start)/1000000<5000);
        System.out.println("Channel variants: "+checks+" assertions passed.");
    }
}
