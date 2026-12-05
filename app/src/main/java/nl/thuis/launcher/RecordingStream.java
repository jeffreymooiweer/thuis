package nl.thuis.launcher;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Records unencrypted MPEG-TS, directly or in a muxed HLS playlist. Never decrypts DRM. */
final class RecordingStream {
    interface Control { boolean running(); void bytes(long total)throws Exception; }
    interface Fetch { HttpURLConnection open(String url)throws IOException; }
    static final long MAX_BYTES=32L*1024*1024*1024;
    final Fetch fetch;final Control control;long bytes;volatile HttpURLConnection active;
    RecordingStream(Fetch f,Control c){fetch=f;control=c;}
    void cancel(){HttpURLConnection c=active;if(c!=null)c.disconnect();}
    private HttpURLConnection open(String url)throws IOException{HttpURLConnection c=fetch.open(url);active=c;if(!control.running()){c.disconnect();throw new IOException("Recording stopped.");}return c;}
    void record(String address,OutputStream out)throws Exception{
        HttpURLConnection c=open(address);
        try{String type=String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);PushbackInputStream in=new PushbackInputStream(c.getInputStream(),1024);byte[] head=new byte[512];int n=readHead(in,head);if(n>0)in.unread(head,0,n);
            if(type.contains("mpegurl")||new String(head,0,Math.max(0,n),StandardCharsets.UTF_8).trim().startsWith("#EXTM3U")){String url=c.getURL().toString();in.close();c.disconnect();hls(url,out);}
            else{checkTs(head,n);copy(in,out);if(control.running())throw new IOException("The stream ended before the programme finished.");}
        }finally{c.disconnect();active=null;}
    }
    private static int readHead(InputStream in,byte[] buffer)throws IOException{int total=0,n;while(total<buffer.length&&(n=in.read(buffer,total,buffer.length-total))>0)total+=n;return total;}
    static void checkTs(byte[] head,int n)throws IOException{if(n<376||(head[0]&255)!=0x47||(head[188]&255)!=0x47)throw new IOException("Recording supports unencrypted MPEG-TS and MPEG-TS HLS. This stream uses another format.");}
    private void copy(InputStream in,OutputStream out)throws Exception{byte[] b=new byte[65536];int n;while(control.running()&&(n=in.read(b))!=-1){bytes+=n;if(bytes>MAX_BYTES)throw new IOException("The recording reached its 32 GB safety limit.");out.write(b,0,n);control.bytes(bytes);}out.flush();}
    static final class Segment {final long sequence;final String url;Segment(long n,String u){sequence=n;url=u;}}
    static final class Playlist {final List<Segment> segments=new ArrayList<>();String child="";boolean ended;int target=4;}
    static Playlist parse(String body,String base)throws Exception{
        if(!body.trim().startsWith("#EXTM3U"))throw new IOException("The HLS playlist is invalid.");
        Playlist p=new Playlist();long sequence=0;boolean variant=false;
        for(String raw:body.split("\\r?\\n")){String line=raw.trim();if(line.startsWith("#EXT-X-KEY:")&&!line.matches(".*(?:^|[:,])METHOD=NONE(?:,.*)?$"))throw new IOException("Encrypted streams cannot be recorded here.");
            if(line.startsWith("#EXT-X-MAP:")||line.startsWith("#EXT-X-BYTERANGE:")||line.startsWith("#EXT-X-MEDIA:"))throw new IOException("This HLS format requires a network recorder.");
            if(line.startsWith("#EXT-X-MEDIA-SEQUENCE:"))sequence=Long.parseLong(line.substring(22).trim());
            if(line.startsWith("#EXT-X-TARGETDURATION:"))p.target=Math.max(1,Math.min(30,Integer.parseInt(line.substring(22).trim())));
            if(line.startsWith("#EXT-X-STREAM-INF:"))variant=true;
            else if(!line.isEmpty()&&!line.startsWith("#")){String url=LiveTvData.url(new URI(base).resolve(line).toString());if(variant){if(p.child.isEmpty())p.child=url;variant=false;}else{if(p.segments.size()>=500)throw new IOException("The HLS playlist is too large.");p.segments.add(new Segment(sequence++,url));}}
            if(line.equals("#EXT-X-ENDLIST"))p.ended=true;
        }return p;
    }
    private String text(HttpURLConnection c)throws Exception{try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[4096];int n;while(control.running()&&(n=in.read(b))!=-1){if(out.size()+n>1000000)throw new IOException("The HLS playlist is too large.");out.write(b,0,n);}return out.toString("UTF-8");}}
    private void hls(String address,OutputStream out)throws Exception{
        String url=address;int depth=0;long last=-1,lastData=System.currentTimeMillis();
        while(control.running()){
            HttpURLConnection c=open(url);Playlist p;try{p=parse(text(c),c.getURL().toString());}finally{c.disconnect();active=null;}
            if(!p.child.isEmpty()){if(++depth>3)throw new IOException("The HLS playlist redirects too many times.");url=p.child;continue;}
            if(last<0&&!p.segments.isEmpty())last=p.segments.get(Math.max(0,p.segments.size()-2)).sequence-1;
            for(Segment segment:p.segments){if(!control.running())return;if(segment.sequence<=last)continue;
                if(last>=0&&segment.sequence>last+1)throw new IOException("Part of the broadcast was missed. The saved portion has been kept.");
                HttpURLConnection part=open(segment.url);try(InputStream raw=part.getInputStream();PushbackInputStream in=new PushbackInputStream(raw,512)){byte[] head=new byte[512];int n=readHead(in,head);checkTs(head,n);in.unread(head,0,n);copy(in,out);}finally{part.disconnect();active=null;}
                last=segment.sequence;lastData=System.currentTimeMillis();
            }
            if(p.ended&&control.running())throw new IOException("The stream ended before the programme finished.");
            if(System.currentTimeMillis()-lastData>60000)throw new IOException("The broadcast stopped sending video.");
            long until=System.currentTimeMillis()+Math.min(5000,p.target*500L);while(control.running()&&System.currentTimeMillis()<until)Thread.sleep(100);
        }
    }
}
