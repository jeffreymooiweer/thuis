package nl.thuis.launcher;

import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/** Single-flight XMLTV import, encrypted compressed disk cache, and bounded parsed schedules. */
final class XmlTvGuide {
    interface Download {InputStream open() throws Exception;}
    private static final long MAX_XML=128L*1024*1024,MAX_FILE=20L*1024*1024,MAX_AGE=7L*86400000;
    private final File file;private final LiveTvDiskCache.Codec codec;
    private final LinkedHashMap<String,JSONArray> schedules=new LinkedHashMap<>(16,.75f,true);
    private XmlTvStations stations;
    private long attempted,parsedAt;volatile long updated;volatile String warning="";
    XmlTvGuide(File directory,String scope,LiveTvDiskCache.Codec codec){directory.mkdirs();file=new File(directory,LiveTvData.hash(scope)+".epg");this.codec=codec;updated=file.lastModified();}
    synchronized void invalidate(){attempted=0;updated=0;parsedAt=0;stations=null;schedules.clear();}
    synchronized void remove(){file.delete();invalidate();}
    synchronized JSONArray guide(List<LiveTvData.Channel> channels,long refresh,boolean force,Download download)throws Exception {
        return guide(channels,refresh,force,download,false);
    }
    synchronized XmlTvStations stations(long refresh, Download download) throws Exception {
        guide(Collections.emptyList(),refresh,false,download,true);
        if(stations==null || !file.exists() || System.currentTimeMillis()-file.lastModified()>MAX_AGE)throw new IOException("The programme guide is unavailable. Check the guide address and source settings.");
        return stations;
    }
    private JSONArray guide(List<LiveTvData.Channel> channels,long refresh,boolean force,Download download,boolean needStations)throws Exception {
        long now=System.currentTimeMillis();boolean stale=now-updated>=refresh,fetch=(force||stale||!file.exists())&&now-attempted>=30000;
        if(now-parsedAt>3600000){schedules.clear();parsedAt=now;}
        List<LiveTvData.Channel> wanted=new ArrayList<>();for(LiveTvData.Channel c:channels)if(wanted.size()<192&&(fetch||!schedules.containsKey(c.id)))wanted.add(c);
        if(fetch){attempted=now;File temporary=File.createTempFile(file.getName(),".part",file.getParentFile());
            try(InputStream raw=download.open();OutputStream packed=new GZIPOutputStream(encryptedOutput(temporary))){
                InputStream tee=new FilterInputStream(bounded(raw,MAX_XML,now+60000)){
                    public int read()throws IOException{byte[] one=new byte[1];int n=read(one,0,1);return n<0?-1:one[0]&255;}
                    public int read(byte[] b,int o,int l)throws IOException{int n=in.read(b,o,l);if(n>0)packed.write(b,o,n);return n;}
                    public void close(){} // The download and compressor are owned by this transaction.
                };
                XmlTvStations index=needStations?new XmlTvStations():null;
                JSONArray rows=LiveTvData.xmltv(tee,wanted,now-64800000,now+219600000,index);
                // SAX can stop at the root end; drain to validate limits and finish the gzip cache.
                byte[] rest=new byte[8192];while(tee.read(rest)!=-1){}
                packed.close();Files.move(temporary.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);updated=now;stations=index;file.setLastModified(now);schedules.clear();store(wanted,rows);warning="";prune();
            }catch(Exception e){temporary.delete();warning="The guide could not be refreshed. Available saved programmes are still shown.";if(!file.exists()||now-file.lastModified()>MAX_AGE)throw new IOException("The programme guide is unavailable. Check the guide address and source settings.");}
        }
        wanted.clear();for(LiveTvData.Channel c:channels)if(wanted.size()<192&&!schedules.containsKey(c.id))wanted.add(c);
        if((!wanted.isEmpty()||(needStations&&stations==null))&&file.exists()&&now-file.lastModified()<=MAX_AGE){
            try(InputStream in=new GZIPInputStream(encryptedInput())){
                XmlTvStations index=needStations&&stations==null?new XmlTvStations():null;
                store(wanted,LiveTvData.xmltv(bounded(in,MAX_XML,now+60000),wanted,now-64800000,now+219600000,index));
                if(index!=null)stations=index;}
            catch(Exception e){warning="The programme guide is unavailable. Check the guide address and source settings.";}
        }
        JSONArray out=new JSONArray();for(LiveTvData.Channel c:channels){JSONArray rows=schedules.get(c.id);if(rows!=null)for(int i=0;i<rows.length();i++)out.put(rows.optJSONObject(i));}return out;
    }
    private void store(List<LiveTvData.Channel> channels,JSONArray rows){for(LiveTvData.Channel c:channels)if(rows.length()<LiveTvData.MAX_PROGRAMS)schedules.put(c.id,new JSONArray());for(int i=0;i<rows.length();i++){JSONObject p=rows.optJSONObject(i);if(p!=null){String id=p.optString("channel");JSONArray list=schedules.get(id);if(list==null){list=new JSONArray();schedules.put(id,list);}if(list.length()<512)list.put(p);}}while(schedules.size()>256)schedules.remove(schedules.keySet().iterator().next());}
    static InputStream bounded(InputStream in,long maximum,long deadline){return new FilterInputStream(in){long count;private void checked(int n)throws IOException{if(n>0)count+=n;if(count>maximum)throw new IOException("The programme guide exceeds the size limit.");if(Thread.currentThread().isInterrupted()||System.currentTimeMillis()>deadline)throw new IOException("The programme guide took too long to load.");}public int read()throws IOException{int n=in.read();checked(n<0?0:1);return n;}public int read(byte[] b,int o,int l)throws IOException{int n=in.read(b,o,l);checked(n);return n;}};}
    // Encrypt small independent chunks so AES-GCM never buffers the full guide on a TV.
    private OutputStream encryptedOutput(File target)throws IOException {
        DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(target)));
        return new OutputStream(){final byte[] chunk=new byte[65536];int size;long total;boolean closed;
            void flushChunk()throws IOException{if(size==0)return;try{byte[] sealed=codec.seal(Arrays.copyOf(chunk,size));total+=sealed.length+4;if(total>MAX_FILE)throw new IOException("The compressed guide exceeds the cache limit.");out.writeInt(sealed.length);out.write(sealed);size=0;}catch(Exception e){throw new IOException("Could not save the guide cache.",e);}}
            public void write(int b)throws IOException{chunk[size++]=(byte)b;if(size==chunk.length)flushChunk();}
            public void write(byte[] b,int o,int l)throws IOException{while(l>0){int n=Math.min(l,chunk.length-size);System.arraycopy(b,o,chunk,size,n);size+=n;o+=n;l-=n;if(size==chunk.length)flushChunk();}}
            public void close()throws IOException{if(closed)return;closed=true;try{flushChunk();out.writeInt(0);}finally{out.close();}}
        };
    }
    private InputStream encryptedInput()throws IOException {
        DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)));
        return new InputStream(){byte[] chunk=new byte[0];int position;boolean ended;
            boolean next()throws IOException{if(position<chunk.length)return true;if(ended)return false;int size=in.readInt();if(size==0){ended=true;return false;}if(size<1||size>131072)throw new IOException("Invalid guide cache.");byte[] sealed=new byte[size];in.readFully(sealed);try{chunk=codec.open(sealed);position=0;if(chunk.length==0)throw new IOException("Invalid guide cache.");return true;}catch(Exception e){throw new IOException("Invalid guide cache.",e);}}
            public int read()throws IOException{return next()?chunk[position++]&255:-1;}
            public int read(byte[] b,int o,int l)throws IOException{if(l==0)return 0;if(!next())return -1;int n=Math.min(l,chunk.length-position);System.arraycopy(chunk,position,b,o,n);position+=n;return n;}
            public void close()throws IOException{in.close();}
        };
    }
    private void prune(){File[] files=file.getParentFile().listFiles((d,n)->n.endsWith(".epg"));if(files==null)return;Arrays.sort(files,Comparator.comparingLong(File::lastModified).reversed());long size=0;for(File f:files){size+=f.length();if(!f.equals(file)&&(size>64L*1024*1024||System.currentTimeMillis()-f.lastModified()>MAX_AGE))f.delete();}}
}
