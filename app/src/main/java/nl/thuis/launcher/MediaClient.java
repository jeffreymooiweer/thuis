package nl.thuis.launcher;

import android.content.Context;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Emby/Jellyfin adapter. Passwords are transient, tokens and account data stay native. */
final class MediaClient implements AutoCloseable {
    private final Context context;private final String provider,clientId;private final SecretStore secrets;private final PlexClient.Events events;private final File cache;
    private final Map<String,String> artwork=new ConcurrentHashMap<>();private final Set<String> items=Collections.newSetFromMap(new ConcurrentHashMap<String,Boolean>());
    private final ArtworkFailures logoFailures=new ArtworkFailures();
    private final ScheduledExecutorService polling=Executors.newSingleThreadScheduledExecutor();private volatile ScheduledFuture<?> poll;private final Object quickLock=new Object();
    private volatile int generation=0,width=1280;private volatile String base="",token="",user="",connection="",name="",serverId="";private JSONArray libraries=new JSONArray();
    MediaClient(Context c,String provider,PlexClient.Events events){context=c.getApplicationContext();this.provider=provider;this.events=events;secrets=new SecretStore(c);cache=new File(c.getCacheDir(),"media-"+provider);cache.mkdirs();clientId=c.getSharedPreferences("thuis",0).getString("clientId",UUID.randomUUID().toString());}
    private JSONObject event(String status) throws Exception {return new JSONObject().put("provider",provider).put("status",status).put("name",name).put("libraries",libraries);}
    private void error(String message){try{events.send("service",event("error").put("message",message));events.send("toast",new JSONObject().put("message",message));}catch(Exception ignored){}}
    static String server(String raw) throws Exception {
        URI u=new URI(raw.trim());String scheme=u.getScheme(),host=u.getHost();if(host==null||u.getUserInfo()!=null||u.getQuery()!=null||u.getFragment()!=null||u.getPath().contains(".."))throw new IOException("Ongeldig serveradres");
        if(!"https".equals(scheme)&&!("http".equals(scheme)&&PlexData.allowedConnection("http://"+host+(u.getPort()>0?":"+u.getPort():""))))throw new IOException("Gebruik HTTPS of een lokaal HTTP-adres");
        return u.toASCIIString().replaceAll("/+$","");
    }
    synchronized void restore(){try{String raw=secrets.get("media."+provider);if(raw.isEmpty())return;JSONObject s=new JSONObject(raw);base=server(s.getString("base"));token=s.getString("token");user=s.getString("user");connection=s.getString("connection");name=s.optString("name",provider);serverId=s.optString("serverId");if(!MediaData.id(user))throw new IOException();restoreCache();refresh();}catch(Exception e){error("Koppel "+provider+" opnieuw om je bibliotheek te laden.");}}
    synchronized void login(String url,String username,String password){cancelQuick();try{String target=server(url);JSONObject result=json(target,"/Users/AuthenticateByName","POST","",new JSONObject().put("Username",username).put("Pw",password));finishLogin(target,result);}catch(Exception e){error("Inloggen bij "+provider+" is niet gelukt. Controleer het adres en je inloggegevens.");}}
    private void finishLogin(String target,JSONObject result) throws Exception {finishLogin(target,result,-1);}
    private void finishLogin(String target,JSONObject result,int expectedGeneration) throws Exception {
        JSONObject u=result.optJSONObject("User");String nextToken=result.optString("AccessToken"),nextUser=u==null?"":u.optString("Id");if(nextToken.isEmpty()||!MediaData.id(nextUser))throw new IOException("Incomplete response");
        JSONObject info=json(target,"/System/Info/Public","GET","",null);String serverId=info.optString("Id",target),next=hash(target+"|"+serverId+"|"+nextUser);
        JSONObject saved=new JSONObject().put("base",target).put("token",nextToken).put("user",nextUser).put("connection",next).put("name",info.optString("ServerName",provider)).put("serverId",serverId);synchronized(quickLock){if(expectedGeneration>=0&&expectedGeneration!=generation)return;secrets.put("media."+provider,saved.toString());if(expectedGeneration>=0)cancelQuick();}
        base=target;token=nextToken;user=nextUser;connection=next;name=saved.getString("name");this.serverId=serverId;artwork.clear();items.clear();clearCache();libraries=new JSONArray();events.send("service",event("connected").put("recent",new JSONArray()).put("continuing",new JSONArray()));refresh();
    }
    synchronized void quick(String url){cancelQuick();if(!provider.equals("jellyfin"))return;final int current=generation;try{final String target=server(url);JSONObject start=json(target,"/QuickConnect/Initiate","POST","",new JSONObject());final String secret=start.getString("Secret");String code=start.getString("Code");if(secret.isEmpty()||!code.matches("[A-Za-z0-9]{4,12}"))throw new IOException();final long deadline=System.currentTimeMillis()+300000;synchronized(quickLock){if(current!=generation)return;events.send("quickCode",new JSONObject().put("code",code));
        poll=polling.scheduleWithFixedDelay(()->{if(current!=generation)return;if(System.currentTimeMillis()>deadline){cancelQuick();error("De Jellyfin-code is verlopen. Probeer het opnieuw.");return;}try{JSONObject status=json(target,"/QuickConnect/Connect?secret="+Uri.encode(secret),"GET","",null);if(status.optBoolean("Authenticated")){JSONObject result=json(target,"/Users/AuthenticateWithQuickConnect","POST","",new JSONObject().put("Secret",secret));synchronized(MediaClient.this){if(current!=generation)return;finishLogin(target,result,current);}}}catch(Exception ignored){}},5,5,TimeUnit.SECONDS);}
    }catch(Exception e){error("Quick Connect is niet beschikbaar. Gebruik je gebruikersnaam en wachtwoord.");}}
    void cancelQuick(){synchronized(quickLock){generation++;if(poll!=null){poll.cancel(false);poll=null;}}}
    synchronized void refresh(){if(token.isEmpty())return;try{
        JSONArray raw=json(base,"/Users/"+user+"/Views","GET",token,null).optJSONArray("Items");libraries=new JSONArray();List<JSONArray> recent=new ArrayList<>(),resume=new ArrayList<>();
        if(raw!=null)for(int i=0;i<Math.min(raw.length(),20);i++){JSONObject lib=raw.optJSONObject(i);if(lib==null||!MediaData.id(lib.optString("Id")))continue;String kind=lib.optString("CollectionType");if(!kind.isEmpty()&&!Arrays.asList("movies","tvshows","mixed").contains(kind))continue;String id=lib.getString("Id");libraries.put(new JSONObject().put("id",id).put("name",lib.optString("Name","Bibliotheek")).put("type",kind.equals("tvshows")?"show":"movie"));
            String query="?ParentId="+Uri.encode(id)+"&Limit=24&Fields=Overview,Genres,ParentId,MediaStreams&EnableImages=true&IncludeItemTypes=Movie,Episode,Series";
            Object latest=parse(bytes(base,"/Users/"+user+"/Items/Latest"+query,"GET",token,null,4000000));JSONArray list=latest instanceof JSONArray?(JSONArray)latest:((JSONObject)latest).optJSONArray("Items");
            recent.add(MediaData.items(list,provider,connection,id,"recent",this::art));
            JSONArray continuing=json(base,"/Users/"+user+"/Items/Resume"+query,"GET",token,null).optJSONArray("Items");resume.add(MediaData.items(continuing,provider,connection,id,"continue",this::art));
        }
        JSONArray r=MediaData.fair(recent,48),c=MediaData.fair(resume,48);for(JSONArray a:new JSONArray[]{r,c})for(int i=0;i<a.length();i++)items.add(a.getJSONObject(i).getString("nativeId"));
        JSONObject result=event("connected").put("recent",r).put("continuing",c);events.send("service",result);JSONObject saved=new JSONObject().put("connection",connection).put("data",result).put("artwork",new JSONObject(artwork));File temp=new File(cache,"library.tmp");try(FileOutputStream out=new FileOutputStream(temp)){out.write(saved.toString().getBytes("UTF-8"));}if(!temp.renameTo(new File(cache,"library.json")))temp.delete();
    }catch(HttpError e){error(e.code==401||e.code==403?"Je "+provider+"-sessie is verlopen. Log opnieuw in.":"Je "+provider+"-server reageert niet. Je apps blijven beschikbaar.");}catch(Exception e){error("Je "+provider+"-bibliotheek kon niet worden geladen. Controleer de server.");}}

    synchronized JSONObject catalog(JSONObject q) throws Exception {
        if(token.isEmpty())throw new IOException("Koppel eerst deze mediadienst.");
        String op=q.optString("op","browse"),library=q.optString("libraryId"),id=q.optString("id");int offset=CatalogData.offset(q);
        if(op.equals("live"))return liveCatalog(q);
        if(op.equals("match"))return matchCatalog(q);
        String itemId=q.optString("itemId");if(!itemId.isEmpty()&&!itemId.equals(provider+":"+connection+":"+id))throw new IOException("Deze titel hoort bij een andere server.");
        String fields="Overview,Genres,ParentId,MediaStreams,People,ChildCount,DateCreated,ProviderIds";
        String query="UserId="+Uri.encode(user)+"&StartIndex="+offset+"&Limit=48&Fields="+fields+"&EnableImages=true&SortBy="+(op.equals("children")?"ParentIndexNumber,IndexNumber,SortName&SortOrder=Ascending":CatalogData.sort(q,false)),route;
        if(op.equals("detail")){if(!MediaData.id(id))throw new IOException();JSONObject raw=json(base,"/Users/"+user+"/Items/"+id,"GET",token,null);JSONArray a=catalogItems(new JSONArray().put(raw),library);if(a.length()>0){JSONObject item=a.getJSONObject(0);JSONArray cast=new JSONArray(),people=raw.optJSONArray("People");if(people!=null)for(int i=0;i<Math.min(16,people.length());i++){JSONObject person=people.optJSONObject(i);if(person!=null)cast.put(new JSONObject().put("name",person.optString("Name")).put("role",person.optString("Role",person.optString("Type"))));}item.put("cast",cast);}return CatalogData.page(a,a.length(),0,a.length());}
        if(op.equals("search")){String term=CatalogData.text(q,"query",120);if(term.isEmpty())return CatalogData.page(new JSONArray(),0,0,0);JSONArray selected=q.optJSONArray("libraryIds"),all=new JSONArray();int total=0;
            // Search each selected library so results carry a trustworthy library id.
            for(int n=0;n<Math.min(20,libraries.length());n++){String section=libraries.getJSONObject(n).optString("id");if(!MediaData.id(section))continue;boolean included=selected==null||selected.length()==0;if(selected!=null)for(int j=0;j<selected.length();j++)if(section.equals(selected.optString(j)))included=true;if(!included)continue;
                JSONObject found=json(base,"/Users/"+user+"/Items?"+query+"&ParentId="+section+"&Recursive=true&IncludeItemTypes=Movie,Series,Episode&SearchTerm="+Uri.encode(term),"GET",token,null);JSONArray list=catalogItems(found.optJSONArray("Items"),section);total+=found.optInt("TotalRecordCount",list.length());for(int j=0;j<list.length();j++)all.put(list.get(j));}
            return CatalogData.page(all,total,0,total).put("limited",total>all.length());}
        else if(op.equals("children")||op.equals("folders")){
            String parent=id.isEmpty()?library:id;if(!MediaData.id(parent))throw new IOException();route="/Users/"+user+"/Items?"+query+"&ParentId="+Uri.encode(parent)+"&Recursive=false";
        }else {
            if(!MediaData.id(library))throw new IOException();boolean found=false;for(int i=0;i<libraries.length();i++)if(library.equals(libraries.getJSONObject(i).optString("id")))found=true;if(!found)throw new IOException();
            if(op.equals("genres")){JSONObject raw=json(base,"/Genres?"+query+"&ParentId="+library+"&Recursive=true","GET",token,null);JSONArray a=raw.optJSONArray("Items"),out=new JSONArray();if(a!=null)for(int i=0;i<a.length();i++){JSONObject g=a.optJSONObject(i);if(g!=null)out.put(new JSONObject().put("id",g.optString("Name")).put("title",g.optString("Name")).put("type","genre").put("provider",provider).put("libraryId",library));}return CatalogData.page(out,raw.optInt("TotalRecordCount",out.length()),offset,a==null?0:a.length());}
            if(!op.equals("browse")&&!op.equals("collections"))throw new IOException();
            route="/Users/"+user+"/Items?"+query+"&ParentId="+library+"&Recursive=true&IncludeItemTypes="+(op.equals("collections")?"BoxSet":"Movie,Series");
        }
        if(q.optString("filter").equals("unwatched"))route+="&IsPlayed=false";
        String genre=CatalogData.text(q,"genre",120);if(!genre.isEmpty())route+="&Genres="+Uri.encode(genre);
        String year=CatalogData.text(q,"year",4);if(year.matches("[0-9]{4}"))route+="&Years="+year;
        JSONObject raw=json(base,route,"GET",token,null);JSONArray a=raw.optJSONArray("Items"),out=catalogItems(a,library);
        return CatalogData.page(out,raw.optInt("TotalRecordCount",out.length()),offset,a==null?0:a.length());
    }
    private JSONArray catalogItems(JSONArray raw,String library) throws Exception {JSONArray a=MediaData.items(raw,provider,connection,library,"catalog",this::art);for(int i=0;i<a.length();i++)items.add(a.getJSONObject(i).getString("nativeId"));return a;}
    private JSONObject matchCatalog(JSONObject q)throws Exception {
        JSONObject target=MediaIdentity.target(q);JSONArray out=new JSONArray(),selected=q.optJSONArray("libraryIds");Set<String> seen=new HashSet<>();
        String tmdb=target.getJSONObject("externalIds").getString("tmdb");
        if(provider.equals("emby"))for(int n=0;n<Math.min(20,libraries.length());n++){
            String section=libraries.getJSONObject(n).optString("id");if(!MediaData.id(section)||!MediaIdentity.selected(new JSONObject().put("libraryId",section),selected))continue;
            String route="/Users/"+user+"/Items?ParentId="+section+"&Recursive=true&Limit=48&IncludeItemTypes="+(target.getString("type").equals("movie")?"Movie":"Series")+"&Fields=ProviderIds,Overview,Genres&AnyProviderIdEquals=Tmdb."+tmdb;
            JSONArray list=catalogItems(json(base,route,"GET",token,null).optJSONArray("Items"),section);
            for(int i=0;i<list.length();i++){JSONObject m=list.getJSONObject(i);if(MediaIdentity.matches(m,target)&&seen.add(m.getString("id")))out.put(m);}
        }
        // Jellyfin does not reliably support AnyProviderIdEquals. Narrow by both titles,
        // then compare the returned IDs; a bounded miss is not proof of absence.
        if(out.length()==0)for(String field:new String[]{"title","originalTitle"}) {
            String term=target.optString(field);if(term.isEmpty()||(field.equals("originalTitle")&&term.equals(target.optString("title"))))continue;
            JSONArray list=catalog(new JSONObject().put("op","search").put("query",term).put("libraryIds",selected)).getJSONArray("items");
            for(int i=0;i<list.length();i++){JSONObject m=list.getJSONObject(i);if(MediaIdentity.matches(m,target)&&seen.add(m.getString("id")))out.put(m);}
            if(out.length()>0)break;
        }
        return new JSONObject().put("items",out).put("checked",true).put("complete",false);
    }
    private JSONObject liveCatalog(JSONObject q) throws Exception {
        int offset=CatalogData.offset(q);long start=(System.currentTimeMillis()/1800000)*1800000+Math.max(0,Math.min(48,q.optInt("hours",0)))*3600000L,end=start+10800000L;
        JSONObject raw=q.has("channelIds")?new JSONObject():json(base,"/LiveTv/Channels?UserId="+user+"&StartIndex="+offset+"&Limit="+Math.max(8,Math.min(q.optBoolean("indexOnly")?256:48,q.optInt("limit",8))),"GET",token,null);JSONArray channels=new JSONArray(),a=raw.optJSONArray("Items");List<String> ids=new ArrayList<>();if(a!=null)for(int i=0;i<a.length();i++){JSONObject c=a.optJSONObject(i);if(c==null||!MediaData.id(c.optString("Id")))continue;ids.add(c.getString("Id"));channels.put(new JSONObject().put("id",c.getString("Id")).put("title",c.optString("Name","Zender")).put("number",c.optString("ChannelNumber",c.optString("Number"))));}
        if(q.has("channelIds")){JSONArray requested=q.getJSONArray("channelIds");if(requested.length()>24)throw new java.io.IOException("Too many channel guides requested.");for(int i=0;i<requested.length();i++){String id=requested.getString(i);if(MediaData.id(id))ids.add(id);}}
        JSONArray programs=new JSONArray();if(!q.optBoolean("indexOnly")&&!ids.isEmpty()){String route="/LiveTv/Programs?UserId="+user+"&ChannelIds="+String.join(",",ids)+"&MinEndDate="+Uri.encode(java.time.Instant.ofEpochMilli(start).toString())+"&MaxStartDate="+Uri.encode(java.time.Instant.ofEpochMilli(end).toString())+"&Fields=Overview&Limit=600";programs=CatalogData.servicePrograms(json(base,route,"GET",token,null).optJSONArray("Items"),start,end);}
        int count=a==null?0:a.length(),total=raw.optInt("TotalRecordCount",count);return new JSONObject().put("channels",channels).put("programs",programs).put("total",total).put("offset",offset).put("next",count>0&&offset+count<total?offset+count:-1).put("start",start).put("end",end);
    }
    private void restoreCache(){try{File file=new File(cache,"library.json");if(!file.exists())return;JSONObject saved=new JSONObject(new String(read(new FileInputStream(file),4000000),"UTF-8"));if(!connection.equals(saved.optString("connection")))return;JSONObject images=saved.getJSONObject("artwork");for(Iterator<String> it=images.keys();it.hasNext();){String key=it.next(),route=images.getString(key);if(key.matches("[a-f0-9]{64}")&&route.startsWith("/Items/")&&key.equals(hash(connection+route)))artwork.put(key,route);}JSONObject data=saved.getJSONObject("data");libraries=data.optJSONArray("libraries");if(libraries==null)libraries=new JSONArray();for(String field:new String[]{"recent","continuing"}){JSONArray array=data.optJSONArray(field);if(array!=null)for(int i=0;i<array.length();i++)items.add(array.getJSONObject(i).getString("nativeId"));}data.put("cached",true);events.send("service",data);}catch(Exception ignored){}}
    private String art(String item,String type,String tag){
        if(!MediaData.id(item)||!Arrays.asList("Primary","Backdrop/0","Logo").contains(type))return "";
        try{
            boolean logo=type.equals("Logo");int target=logo?ImagePolicy.logoWidth(width):type.equals("Primary")?Math.min(640,width):width;
            String route="/Items/"+item+"/Images/"+type+"?maxWidth="+target+(logo?"&maxHeight="+(target/2)+"&format=Png":"&quality=85")+"&tag="+Uri.encode(tag);
            if(logo)route+="&thuisLogoDay="+(System.currentTimeMillis()/86400000);
            String id=hash(connection+route);artwork.put(id,route);return "https://thuis.local/media-art/"+provider+"/"+id;
        }catch(Exception e){return "";}
    }
    synchronized void imagePolicy(int value){width=Math.max(320,Math.min(3840,value));}
    PlexClient.Image image(String id){
        String route=artwork.get(id),url=base,auth=token;boolean logo=route!=null&&route.contains("/Images/Logo?");
        if(!id.matches("[a-f0-9]{64}")||auth.isEmpty())return null;
        try{
            File file=new File(cache,id);boolean cached=file.exists();if(!cached&&(route==null||logo&&logoFailures.blocked(id,System.currentTimeMillis())))return null;
            byte[] b=cached?read(new FileInputStream(file),10000000):bytes(url,route,"GET",auth,null,10000000);
            if(logo&&!cached){b=PlexData.imageMime(b)==null?null:TitleLogoImage.prepare(b,ImagePolicy.logoWidth(width));if(b==null){logoFailures.missing(id,System.currentTimeMillis());return null;}}
            String mime=PlexData.imageMime(b);if(mime==null)return null;
            if(!cached){File temp=File.createTempFile("logo-",".tmp",cache);try(FileOutputStream out=new FileOutputStream(temp)){out.write(b);}if(!temp.renameTo(file))temp.delete();prune();}
            return new PlexClient.Image(b,mime);
        }catch(Exception e){if(logo)logoFailures.missing(id,System.currentTimeMillis());return null;}
    }
    synchronized PreviewStream preview(String id,String itemId,String kind) throws Exception {
        if(!items.contains(id)||!MediaData.id(id)||!itemId.equals(provider+":"+connection+":"+id)||token.isEmpty())return null;
        final String target=base,auth=token,account=user;
        JSONObject raw=json(target,"/Users/"+account+"/Items/"+id,"GET",auth,null);PreviewData.Window window;
        if(kind.equals("continue")){
            if(!Arrays.asList("Movie","Episode").contains(raw.optString("Type")))return null;
            JSONObject data=raw.optJSONObject("UserData");window=PreviewData.recap(data==null?0:data.optLong("PlaybackPositionTicks")/10000,raw.optLong("RunTimeTicks")/10000);
        }else{
            String parent=raw.optString("SeriesId"),trailerId=Arrays.asList("Episode","Season").contains(raw.optString("Type"))&&MediaData.id(parent)?parent:id;
            Object response=parse(bytes(target,PreviewData.localTrailerRoute(provider,account,trailerId),"GET",auth,null,4000000));
            JSONObject trailer=PreviewData.localTrailer(response instanceof JSONArray?(JSONArray)response:((JSONObject)response).optJSONArray("Items"));
            if(trailer==null){String remote=PreviewData.remoteTrailer(raw);if(remote.isEmpty()&&!trailerId.equals(id))remote=PreviewData.remoteTrailer(json(target,"/Users/"+account+"/Items/"+trailerId,"GET",auth,null));if(remote.isEmpty())return null;
                return new PreviewStream(remote,remote.toLowerCase(Locale.ROOT).contains(".m3u8")?"application/x-mpegURL":"video/mp4",remote,Collections.emptyMap(),0,PreviewData.MAX_TRAILER_MS,null);
            }
            raw=trailer;id=raw.getString("Id");window=PreviewData.trailer(raw.optLong("RunTimeTicks")/10000);
        }
        if(window==null)return null;
        String session=UUID.randomUUID().toString().replace("-",""),device=clientId+"-preview";
        Map<String,String> headers=new HashMap<>();headers.put("X-Emby-Token",auth);headers.put("Authorization","MediaBrowser Token=\""+auth+"\", Client=\"Thuis Preview\", Device=\"Android TV\", DeviceId=\""+device+"\", Version=\"0.6\"");
        PreviewMedia.Source original=PreviewMedia.service(raw,source->PreviewCapabilities.supports(context,source));
        if(original!=null){String route="/Videos/"+id+"/stream?Static=true&MediaSourceId="+PreviewData.encode(original.path)+"&PlaySessionId="+session+"&DeviceId="+Uri.encode(device);return new PreviewStream(target+route,original.mime,target,headers,window.start,window.end,null,original.range);}
        // Progressive server transcoding starts at the requested point; the client clips its
        // relative timeline. No /Sessions/Playing or user-data calls are made for previews.
        String route="/Videos/"+id+"/stream.mp4?Static=false&UserId="+account+"&DeviceId="+Uri.encode(device)+"&PlaySessionId="+session+"&VideoCodec=h264&AudioCodec=aac&VideoBitrate=2400000&AudioBitrate=128000&MaxWidth=1280&MaxHeight=720&MaxFramerate=30&TranscodingMaxAudioChannels=2&SubtitleStreamIndex=-1&EnableAutoStreamCopy=false&AllowVideoStreamCopy=false&AllowAudioStreamCopy=false&CopyTimestamps=false&MaxVideoBitDepth=8&StartTimeTicks="+Math.multiplyExact(window.start,10000L);
        JSONArray sources=raw.optJSONArray("MediaSources");JSONObject source=sources==null?null:sources.optJSONObject(0);if(source!=null&&MediaData.id(source.optString("Id")))route+="&MediaSourceId="+source.optString("Id");
        return new PreviewStream(target+route,"video/mp4",target,headers,0,window.length(),()->{try{bytes(target,"/Videos/ActiveEncodings?DeviceId="+Uri.encode(device)+"&PlaySessionId="+session,"DELETE",auth,null,100000);}catch(Exception ignored){}});
    }
    synchronized String deepLink(String id) throws Exception {if(!items.contains(id))return "";if(provider.equals("jellyfin"))return MediaLink.jellyfin(id);if(serverId.isEmpty())serverId=json(base,"/System/Info/Public","GET","",null).optString("Id");return MediaLink.emby(serverId,id);}
    synchronized boolean hasItem(String id){return items.contains(id);}
    synchronized void disconnect(){cancelQuick();String url=base,auth=token;token="";base="";user="";connection="";name="";secrets.remove("media."+provider);items.clear();artwork.clear();clearCache();try{events.send("service",event("disconnected").put("recent",new JSONArray()).put("continuing",new JSONArray()));}catch(Exception ignored){}if(!auth.isEmpty())try{bytes(url,"/Sessions/Logout","POST",auth,new JSONObject(),100000);}catch(Exception ignored){}}
    private void clearCache(){logoFailures.clear();File[] files=cache.listFiles();if(files!=null)for(File f:files)f.delete();}
    private void prune(){File[] files=cache.listFiles(f->f.getName().matches("[a-f0-9]{64}"));if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified));long total=0;for(File f:files)total+=f.length();for(File f:files){if(total<=48L*1024*1024)break;long size=f.length();if(f.delete())total-=size;}}
    private JSONObject json(String url,String route,String method,String auth,JSONObject body) throws Exception {return new JSONObject(new String(bytes(url,route,method,auth,body,4000000),"UTF-8"));}
    private static Object parse(byte[] b) throws Exception {String s=new String(b,"UTF-8").trim();return s.startsWith("[")?new JSONArray(s):new JSONObject(s);}
    private byte[] bytes(String target,String route,String method,String auth,JSONObject body,int max) throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(target+route).openConnection();c.setConnectTimeout(6000);c.setReadTimeout(10000);c.setInstanceFollowRedirects(false);c.setRequestMethod(method);c.setRequestProperty("Accept","application/json");
        String header="MediaBrowser Client=\"Thuis\", Device=\"Android TV\", DeviceId=\""+clientId+"\", Version=\"0.5.0\"";c.setRequestProperty("X-Emby-Authorization",header);c.setRequestProperty("Authorization",header+(auth.isEmpty()?"":", Token=\""+auth+"\""));if(!auth.isEmpty())c.setRequestProperty("X-Emby-Token",auth);
        try{if(body!=null){c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}}int status=c.getResponseCode();if(status<200||status>=300)throw new HttpError(status);return read(c.getInputStream(),max);}finally{c.disconnect();}
    }
    private static byte[] read(InputStream in,int max) throws Exception {try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=input.read(b))!=-1){if(out.size()+n>max)throw new IOException("Response too large");out.write(b,0,n);}return out.toByteArray();}}
    private static String hash(String text) throws Exception {byte[] hash=MessageDigest.getInstance("SHA-256").digest(text.getBytes("UTF-8"));StringBuilder b=new StringBuilder();for(byte value:hash)b.append(String.format(Locale.ROOT,"%02x",value&255));return b.toString();}
    private static final class HttpError extends IOException {final int code;HttpError(int value){code=value;}}
    public void close(){cancelQuick();polling.shutdownNow();}
}
