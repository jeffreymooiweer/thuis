package nl.thuis.launcher;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Native-only stream descriptor; credentials never appear in a WebView event or URL. */
final class PreviewStream implements AutoCloseable {
    final String url,mime,origin,dynamicRange;final Map<String,String> headers;final long startMs,endMs;
    private final Runnable cleanup;private final AtomicBoolean closed=new AtomicBoolean();
    PreviewStream(String url,String mime,String origin,Map<String,String> headers,long start,long end,Runnable cleanup){
        this(url,mime,origin,headers,start,end,cleanup,"sdr");
    }
    PreviewStream(String url,String mime,String origin,Map<String,String> headers,long start,long end,Runnable cleanup,String range){
        this.url=url;this.mime=mime;this.origin=origin;this.headers=Collections.unmodifiableMap(new HashMap<>(headers));startMs=start;endMs=end;this.cleanup=cleanup;dynamicRange=range;
        if(!Arrays.asList("sdr","hdr10","hlg","dolby-vision").contains(range))throw new IllegalArgumentException("Invalid dynamic range");
        if(start<0||end<=start||end-start>PreviewData.MAX_TRAILER_MS)throw new IllegalArgumentException("Invalid preview window");
    }
    HttpURLConnection connect(String address,Map<String,String> requestHeaders) throws IOException {
        String current=address;
        for(int i=0;i<5;i++){
            // Server streams and every nested playlist/key/segment stay on the authenticated origin.
            URI parsed;try{parsed=new URI(current);}catch(Exception e){throw new IOException("Invalid preview URL");}
            if(!PreviewData.sameOrigin(origin,current)||parsed.getUserInfo()!=null||parsed.getFragment()!=null||!("http".equals(parsed.getScheme())||"https".equals(parsed.getScheme())))throw new IOException("Preview origin changed");
            HttpURLConnection c=(HttpURLConnection)parsed.toURL().openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(6000);c.setReadTimeout(9000);c.setRequestProperty("User-Agent","Thuis Preview/0.6");
            for(Map.Entry<String,String> h:requestHeaders.entrySet())if(h.getKey().equalsIgnoreCase("Range")||h.getKey().equalsIgnoreCase("Accept-Encoding"))c.setRequestProperty(h.getKey(),h.getValue());
            for(Map.Entry<String,String> h:headers.entrySet())c.setRequestProperty(h.getKey(),h.getValue());
            int code;try{code=c.getResponseCode();}catch(IOException e){c.disconnect();throw new IOException("Preview connection failed");}
            if(code==301||code==302||code==303||code==307||code==308){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Preview redirect missing");current=parsed.resolve(location).toString();continue;}
            if(code!=200&&code!=206){c.disconnect();throw new IOException("Preview HTTP "+code);}return c;
        }throw new IOException("Too many preview redirects");
    }
    @Override public void close(){if(closed.compareAndSet(false,true)&&cleanup!=null)cleanup.run();}
}
