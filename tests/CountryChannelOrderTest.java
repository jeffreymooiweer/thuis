package nl.thuis.launcher;

import org.json.*;
import java.util.*;

public final class CountryChannelOrderTest {
    static int checks;
    static void ok(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    static LiveTvData.Channel channel(String country,String name,int id){return new LiveTvData.Channel("source",String.valueOf(id),name,String.valueOf(id),country+" | General","","https://example.test/"+id,false,"","general").metadata("",country,"");}
    static List<LiveTvData.Channel> order(String country,String profile,String... names)throws Exception {
        List<LiveTvData.Channel> raw=new ArrayList<>();for(int i=0;i<names.length;i++)raw.add(channel(country,names[i],i));
        return ChannelLineups.organize(raw,new JSONObject().put("channelLineup",CountryChannelOrder.withChoice(new JSONObject(),country,profile)),"country:"+country,ChannelVariants.ANY);
    }
    static void first(String country,String expected,String... names)throws Exception {ok(order(country,"",names).get(0).title.equals(expected),country+" main-network order");}
    public static void main(String[] args)throws Exception {
        Set<String> countries=new HashSet<>();for(CountryChannelOrder.Profile p:CountryChannelOrder.profiles()){countries.add(p.country);ok(ChannelLineups.validCountry(p.country),"ISO country "+p.country);}
        ok(countries.size()==50&&CountryChannelOrder.profiles().size()==78,"Reviewed coverage, no fabricated blanket support");
        first("DE","ZDF","Pro7 HD","ZDF HD","Arte HD");
        first("AT","ORF 1","Puls 4 HD","ORF 1 HD","ATV HD");
        first("IT","Rai Uno","Canale 5 FHD","Rai Uno HD","Italia 1 HD");
        first("ES","La 1","Telecinco HD","La 1 HD","Antena 3 FHD");
        first("PT","RTP 1","TVI HD","RTP 1 HD","SIC HD");
        first("DK","DR1","DR2 HD","TV 2 HD","DR1 HD");
        first("SE","SVT1","TV4 HD","SVT2 HD","SVT1 HD");
        first("NO","NRK1","TVNorge HD","NRK1 HD","NRK2 HD");
        first("FI","Yle TV1","Nelonen HD","Yle TV1 HD","MTV3 HD");
        first("PL","TVP1","TVN HD","TVP2 HD","TVP1 HD");
        first("CZ","ČT1","Prima HD","ČT2 HD","ČT1 HD");
        first("SK","Jednotka","Markíza HD","Dvojka HD","Jednotka HD");
        first("HU","M1","TV2 HD","RTL HD","M1 HD");
        first("RO","TVR1","Antena 1 HD","Pro TV HD","TVR1 HD");
        first("BG","БНТ 1","Nova HD","bTV HD","БНТ 1 HD");
        first("GR","ΕΡΤ1","ANT1 HD","ΕΡΤ1 HD","Mega HD");
        first("TR","TRT 1","ATV HD","Show TV HD","TRT 1 HD");
        first("HR","HRT1","Nova TV HD","HRT1 HD","RTL HD");
        first("RS","РТС 1","Pink HD","РТС 1 HD","B92 HD");
        first("SI","SLO1","POP TV HD","SLO1 HD","Kanal A HD");
        first("US","ABC","NBC HD","CBS HD","ABC HD");
        first("MX","Azteca Uno","Canal 5 HD","Azteca Uno HD","Las Estrellas HD");
        first("BR","Globo","Band HD","SBT HD","Globo HD");
        first("AR","TV Publica","El Trece HD","TV Publica HD","Telefe HD");
        first("CL","TVN","Mega HD","TVN HD","Canal 13 HD");
        first("CO","Señal Colombia","RCN HD","Caracol HD","Señal Colombia HD");
        first("AU","ABC TV","9 HD","7 HD","ABC TV HD");
        first("NZ","TVNZ 1","Three HD","TVNZ 2 HD","TVNZ 1 HD");
        first("ZA","SABC1","e.tv HD","SABC3 HD","SABC1 HD");
        first("PK","PTV Home","Hum TV HD","PTV Home HD","ARY Digital HD");
        first("BD","BTV","NTV HD","BTV HD","Channel i HD");
        first("JP","NHK総合","フジテレビ HD","NHK総合 HD","TBS HD");
        first("HK","港台電視31","翡翠台 HD","ViuTV HD","港台電視31 HD");
        first("SG","Channel 5","CNA HD","Channel 8 HD","Channel 5 HD");
        first("MY","TV1","TV3 HD","8TV HD","TV1 HD");
        first("ID","TVRI","SCTV HD","TVRI HD","RCTI HD");
        first("PH","GMA","TV5 HD","GMA HD","GTV HD");
        first("TH","Thai PBS","Workpoint HD","Thai PBS HD","PPTV HD");
        first("MA","الأولى","الرياضية HD","2M HD","الأولى HD");
        first("EG","الأولى المصرية","DMC HD","الأولى المصرية HD","CBC HD");
        first("SA","السعودية","MBC1 HD","SBC HD","السعودية HD");
        first("AE","أبوظبي","دبي HD","أبوظبي HD","Dubai One HD");
        ok(order("BE","be-wallonia","VRT 1 HD","La Une HD","RTL tvi HD").get(0).title.equals("La Une"),"Wallonia overrides mixed baseline");
        ok(order("BE","be-flanders","La Une HD","VTM HD","VRT 1 HD").get(0).title.equals("VTM"),"Flemish profile");
        ok(order("CH","ch-french","SRF 1 HD","RTS Un HD","RSI LA 1 HD").get(0).title.equals("RTS Un"),"Swiss French profile");
        ok(order("CH","ch-italian","SRF 1 HD","RTS Un HD","RSI LA 1 HD").get(0).title.equals("RSI LA 1"),"Swiss Italian profile");
        ok(order("CA","ca-french","CBC HD","TVA HD","ICI Radio-Canada Télé HD").get(0).title.equals("ICI Radio-Canada Télé"),"Canada French profile");
        ok(order("IN","in-tamil","Zee TV HD","Sun TV HD","Star Vijay HD").get(0).title.equals("Sun TV"),"Tamil profile does not default to Hindi");
        ok(order("IN","in-malayalam","Star Plus HD","Asianet HD","Surya TV HD").get(0).title.equals("Asianet"),"Malayalam profile");
        ok(order("DE","de-north","RTL HD","NDR HD","ZDF HD").get(1).title.equals("NDR"),"Regional network follows national public channels");
        ok(order("ES","es-basque","La 1 HD","ETB1 ON HD","ETB1 HD").get(0).title.equals("ETB1"),"Basque region with current digital feeds");
        List<LiveTvData.Channel> welsh=order("GB","gb-wales","Channel 4 HD","S4C HD","S4C +1 HD","BBC One London HD");
        ok(welsh.get(0).title.equals("S4C")&&welsh.size()==4,"Welsh preference preserves other regions and timeshifts");
        List<LiveTvData.Channel> feeds=order("US","","ABC HD","ABC News Live HD","ABC +1 HD","ABC East HD","ABC West HD");
        ok(feeds.size()==5,"Network, news, timeshift and geographic feeds remain distinct");
        List<LiveTvData.Channel> affiliates=order("US","","WABC-TV HD","ABC WLS-TV HD","CBS Sports Network HD","NBC KNBC HD");
        ok(affiliates.size()==4&&affiliates.get(3).title.equals("CBS Sports Network"),"Exact affiliates rank with their networks; sports is not a CBS affiliate");
        ok(CountryChannelOrder.rank("US","WABC-TV",new JSONObject())==CountryChannelOrder.rank("US","ABC",new JSONObject()),"Verified ABC call sign");
        ok(CountryChannelOrder.rank("US","ABC Imaginary City",new JSONObject())==CountryChannelOrder.UNMATCHED,"No invented affiliate matches");
        ok(CountryChannelOrder.rank("DE","NDR Niedersachsen",CountryChannelOrder.withChoice(new JSONObject(),"DE","de-north"))==2,"Exact German regional feed");
        ok(CountryChannelOrder.rank("GB","BBC One Scotland",CountryChannelOrder.withChoice(new JSONObject(),"GB","gb-scotland"))==0,"Explicit regional priority wins over imported generic network aliases");
        JSONObject prefs=CountryChannelOrder.withChoice(new JSONObject(),"CA","ca-french"),original=new JSONObject(prefs.toString());
        JSONObject updated=CountryChannelOrder.withChoice(prefs,"IN","in-tamil");
        ok(prefs.toString().equals(original.toString()),"Setting a profile is transactional");
        ok(CountryChannelOrder.effective("CA",new JSONObject(updated.toString())).id.equals("ca-french"),"Choices survive configuration serialization");
        ok(CountryChannelOrder.effective("IN",updated).id.equals("in-tamil"),"Countries retain independent preferences");
        ok(CountryChannelOrder.effective("CA",new JSONObject()).id.equals("ca-main"),"Another source does not inherit the choice");
        ok(CountryChannelOrder.effective("IN",CountryChannelOrder.withChoice(updated,"IN","")).id.equals("in-main"),"Reset returns to country baseline");
        ok(CountryChannelOrder.effective("IN",CountryChannelOrder.withChoice(updated,"IN","themes"))==null,"Themes-only opt-out");
        boolean rejected=false;try{CountryChannelOrder.withChoice(updated,"CA","in-tamil");}catch(java.io.IOException e){rejected=true;}ok(rejected,"Reject a different country's profile");
        JSONObject stale=new JSONObject().put("profiles",new JSONObject().put("CA","removed-profile").put("BE","in-tamil"));
        ok(CountryChannelOrder.effective("CA",stale).id.equals("ca-main")&&CountryChannelOrder.effective("BE",stale).id.equals("be-main"),"Stale and foreign profiles safely fall back");
        JSONArray opts=CountryChannelOrder.options(new HashSet<>(Arrays.asList("CA","KE","","XX")),prefs);
        ok(opts.length()==2&&!opts.getJSONObject(1).getBoolean("curated"),"Uncurated countries disclose fallback and invalid codes are omitted");
        ok(opts.getJSONObject(0).getJSONArray("preview").getString(0).contains("Canada"),"Preview reflects the actual selected profile");
        int unmatched=CountryChannelOrder.UNMATCHED;
        for(String title:Arrays.asList("ABC News Live","ABC East","ABC +1","ABC Extra"))ok(CountryChannelOrder.rank("US",title,new JSONObject())==unmatched,"No fuzzy match: "+title);
        ok(CountryChannelOrder.rank("FR","RTL 4",new JSONObject())==unmatched,"Country-scoped aliases");
        String[][] labels={{"DE","Deutschland | Sport"},{"FR","France | Films"},{"ES","España | Deportes"},{"CZ","Česko | Filmy"},{"PL","Polska | Wiadomości"},{"GR","Ελλάδα | Αθλητικά"},{"TR","Türkiye | Haber"},{"JP","日本 | スポーツ"},{"MA","المغرب | الرياضية"},{"NL","EU | Pays-Bas General"},{"CH","Suisse | Français"}};
        for(String[] label:labels)ok(XtreamApi.category("x",label[1]).optString("countryCode").equals(label[0]),"Local country label: "+label[1]);
        ok(!XtreamApi.category("x","VIP | SPORTS").has("countryCode"),"No country guessed for unknown provider categories");
        String[][] genres={{"DE | Nachrichten","1"},{"FR | Actualités","1"},{"ES | Películas","2"},{"PT | Desporto","3"},{"TR | Belgesel","4"},{"PL | Dzieci","5"},{"IT | Musica","6"},{"ES | Regionales","7"},{"JP | ニュース","1"},{"CN | 体育","3"},{"EG | الأطفال","5"}};
        for(String[] g:genres)ok(ChannelLineups.theme(new LiveTvData.Channel("s","c","Example","1",g[0],"","",false))==Integer.parseInt(g[1]),"International theme: "+g[0]);
        List<LiveTvData.Channel> input=Arrays.asList(channel("DE","RTL HD",1),channel("DE","ZDF HD",2));JSONObject provider=new JSONObject().put("channelLineup",CountryChannelOrder.withChoice(new JSONObject().put("order","provider"),"DE","de-north"));
        ok(ChannelLineups.organize(input,provider,"country:DE",ChannelVariants.ANY).get(0).title.equals("RTL"),"Provider order bypasses profiles");
        System.out.println("International channel order: "+checks+" assertions passed.");
    }
}
