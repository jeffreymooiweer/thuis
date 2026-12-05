package nl.thuis.launcher;
import java.util.*;import java.io.*;
public final class DnsWireTest {
 static int count=0;static void check(boolean value){count++;if(!value)throw new AssertionError("DNS assertion "+count);}
 static byte[] query(String name) throws Exception {ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(new byte[]{1,2,1,0,0,1,0,0,0,0,0,0});for(String s:name.split("\\.")){byte[] b=s.getBytes("US-ASCII");out.write(b.length);out.write(b);}out.write(new byte[]{0,0,1,0,1});return out.toByteArray();}
 public static void main(String[] args) throws Exception {byte[] q=query("ads.example.com");check(DnsWire.domain(q).equals("ads.example.com"));byte[] denied=DnsWire.answer(q,3,false);check((denied[3]&15)==3);check((denied[2]&128)!=0);check(DnsWire.u16(denied,10)==0);check((DnsWire.answer(q,0,true)[2]&2)!=0);
 Set<String> block=new HashSet<>(Arrays.asList("example.com")),allow=new HashSet<>(Arrays.asList("media.example.com"));check(DnsWire.blocked("ads.example.com",block,allow));check(!DnsWire.blocked("video.media.example.com",block,allow));check(!DnsWire.blocked("notexample.com",block,allow));check(DnsWire.normalize("*.EXAMPLE.com.").equals("example.com"));try{DnsWire.normalize("https://example.com/a");throw new AssertionError();}catch(IllegalArgumentException expected){count++;}
 for(int version:new int[]{4,6})for(int protocol:new int[]{6,17}){DnsWire.Packet fake=new DnsWire.Packet();fake.version=version;fake.protocol=protocol;fake.source=new byte[version==4?4:16];fake.dest=new byte[fake.source.length];fake.source[0]=10;fake.dest[0]=11;fake.sourcePort=53;fake.destPort=50000;byte[] bytes=DnsWire.reply(fake,q,24,1234,5678);DnsWire.Packet parsed=DnsWire.parse(bytes,bytes.length);check(parsed.version==version);check(parsed.destPort==53);check(parsed.sourcePort==50000);check(Arrays.equals(parsed.data,q));if(version==4)check(DnsWire.checksum(bytes,0,20,0)==0);if(protocol==6){check(parsed.seq==1234);check(parsed.ack==5678);}byte[] reply=DnsWire.reply(parsed,denied,24,4,5);int ip=version==4?20:40;long sum=protocol+reply.length-ip;for(byte[] a:new byte[][]{fake.source,fake.dest})for(int i=0;i<a.length;i+=2)sum+=((a[i]&255)<<8)|(a[i+1]&255);check(DnsWire.checksum(reply,ip,reply.length-ip,sum)==0);}
 byte[] loop=q.clone();loop[12]=(byte)0xc0;loop[13]=12;try{DnsWire.domain(loop);throw new AssertionError();}catch(IOException expected){count++;}for(int i=0;i<20;i++)try{DnsWire.parse(new byte[i],i);throw new AssertionError();}catch(IOException expected){count++;}
 // Android sends unrelated packets to the synthetic resolver, including TLS probes.
 for(int version:new int[]{4,6}){
  DnsWire.Packet fake=new DnsWire.Packet();fake.version=version;fake.protocol=6;fake.source=new byte[version==4?4:16];fake.dest=new byte[fake.source.length];fake.sourcePort=53;fake.destPort=50000;
  byte[] valid=DnsWire.reply(fake,q,2,1,0);check(DnsWire.dnsPacket(valid,valid.length)!=null);
  byte[] tls=valid.clone();DnsWire.put16(tls,(version==4?20:40)+2,853);check(DnsWire.dnsPacket(tls,tls.length)==null);
  byte[] control=valid.clone();control[version==4?9:6]=(byte)(version==4?1:58);check(DnsWire.dnsPacket(control,control.length)==null);
 }
 check(DnsWire.dnsPacket(new byte[4],4)==null);
 System.out.println("DNS: "+count+" assertions passed");}
}
