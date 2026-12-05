package nl.thuis.launcher;
import java.util.*;
import java.io.*;
import java.net.IDN;

/** Small packet codec for a tunnel that routes only its two synthetic DNS addresses. */
final class DnsWire {
 static int u16(byte[] b,int p){return ((b[p]&255)<<8)|(b[p+1]&255);}
 static long u32(byte[] b,int p){return ((long)u16(b,p)<<16)|u16(b,p+2);}
 static void put16(byte[] b,int p,int n){b[p]=(byte)(n>>8);b[p+1]=(byte)n;}
 static void put32(byte[] b,int p,long n){put16(b,p,(int)(n>>16));put16(b,p+2,(int)n);}
 static final class Packet {int version,protocol,sourcePort,destPort,flags,window;long seq,ack;byte[] source,dest,data;String key(){return Arrays.toString(source)+":"+sourcePort+":"+Arrays.toString(dest);}}
 // A TUN can also receive IPv6 control traffic and Android's non-DNS probes.
 // An unrelated or malformed packet must not tear down all DNS forwarding.
 static Packet dnsPacket(byte[] data,int length){try{return parse(data,length);}catch(IOException ignored){return null;}}
 static Packet parse(byte[] data,int length) throws IOException {
  if(length<20)throw new IOException("Short IP packet");Packet p=new Packet();p.version=(data[0]>>4)&15;int header,total;
  if(p.version==4){header=(data[0]&15)*4;total=u16(data,2);if(header<20||header>length||total>length||total<header||(u16(data,6)&0x3fff)!=0)throw new IOException("IP-fragment");p.protocol=data[9]&255;p.source=Arrays.copyOfRange(data,12,16);p.dest=Arrays.copyOfRange(data,16,20);}
  else if(p.version==6){header=40;if(length<40)throw new IOException("Short IPv6 packet");total=40+u16(data,4);if(total>length)throw new IOException("Short IPv6 packet");p.protocol=data[6]&255;p.source=Arrays.copyOfRange(data,8,24);p.dest=Arrays.copyOfRange(data,24,40);}
  else throw new IOException("Unknown IP version");
  int transport=p.protocol==17?8:p.protocol==6?20:0;if(transport==0||header+transport>total)throw new IOException("No DNS transport");p.sourcePort=u16(data,header);p.destPort=u16(data,header+2);if(p.destPort!=53)throw new IOException("No DNS port");
  if(p.protocol==6){transport=((data[header+12]>>4)&15)*4;if(transport<20||header+transport>total)throw new IOException("Invalid TCP packet");p.seq=u32(data,header+4);p.ack=u32(data,header+8);p.flags=data[header+13]&255;p.window=u16(data,header+14);}else if(u16(data,header+4)!=total-header)throw new IOException("Invalid UDP length");
  p.data=Arrays.copyOfRange(data,header+transport,total);return p;
 }
 static int checksum(byte[] data,int start,int length,long sum){for(int i=start;i<start+length;i+=2)sum+=((data[i]&255)<<8)+(i+1<start+length?(data[i+1]&255):0);while((sum>>16)!=0)sum=(sum&65535)+(sum>>16);return (int)(~sum)&65535;}
 static byte[] reply(Packet p,byte[] payload,int flags,long seq,long ack){int ip=p.version==4?20:40,tcp=p.protocol==6?20:8,n=tcp+payload.length;byte[] b=new byte[ip+n];b[0]=(byte)(p.version<<4);if(p.version==4){b[0]|=5;put16(b,2,b.length);b[8]=64;b[9]=(byte)p.protocol;System.arraycopy(p.dest,0,b,12,4);System.arraycopy(p.source,0,b,16,4);put16(b,10,checksum(b,0,20,0));}else{put16(b,4,n);b[6]=(byte)p.protocol;b[7]=64;System.arraycopy(p.dest,0,b,8,16);System.arraycopy(p.source,0,b,24,16);}put16(b,ip,p.destPort);put16(b,ip+2,p.sourcePort);
  if(p.protocol==6){put32(b,ip+4,seq);put32(b,ip+8,ack);b[ip+12]=0x50;b[ip+13]=(byte)flags;put16(b,ip+14,65535);}else put16(b,ip+4,n);System.arraycopy(payload,0,b,ip+tcp,payload.length);
  long sum=p.protocol+n;for(byte[] a:new byte[][]{p.source,p.dest})for(int i=0;i<a.length;i+=2)sum+=((a[i]&255)<<8)|(a[i+1]&255);int check=checksum(b,ip,n,sum);put16(b,ip+(p.protocol==6?16:6),check==0?65535:check);return b;
 }
 static String domain(byte[] q) throws IOException {if(q.length<17||u16(q,4)!=1||(q[2]&0x80)!=0)throw new IOException("Invalid DNS query");int pos=12,jumps=0;StringBuilder name=new StringBuilder();Set<Integer> seen=new HashSet<>();while(true){if(pos>=q.length||!seen.add(pos)||++jumps>128)throw new IOException("Invalid DNS name");int len=q[pos++]&255;if(len==0)break;if((len&0xc0)==0xc0){if(pos>=q.length)throw new IOException();pos=((len&63)<<8)|(q[pos]&255);continue;}if(len>63||pos+len>q.length)throw new IOException();if(name.length()>0)name.append('.');for(int i=0;i<len;i++){int c=q[pos++]&255;if(c<33||c>126)throw new IOException();name.append((char)c);}if(name.length()>253)throw new IOException();}return name.toString().toLowerCase(Locale.ROOT);}
 static int questionEnd(byte[] q) throws IOException {int p=12;while(p<q.length){int n=q[p++]&255;if(n==0){if(p+4>q.length)throw new IOException();return p+4;}if((n&0xc0)==0xc0){if(p+5>q.length)throw new IOException();return p+5;}if(n>63||p+n>q.length)throw new IOException();p+=n;}throw new IOException();}
 static byte[] answer(byte[] query,int rcode,boolean truncated) throws IOException {byte[] b=Arrays.copyOf(query,questionEnd(query));b[2]=(byte)(0x80|(query[2]&1)|(truncated?2:0));b[3]=(byte)(0x80|rcode);put16(b,6,0);put16(b,8,0);put16(b,10,0);return b;}
 static String normalize(String raw){String s=raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\.$","");if(s.startsWith("*."))s=s.substring(2);try{s=IDN.toASCII(s);}catch(Exception e){throw new IllegalArgumentException("Invalid domain");}if(s.length()>253||!s.contains(".")||!s.matches("[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?")||s.contains(".."))throw new IllegalArgumentException("Use a domain name without a URL or path.");for(String part:s.split("\\."))if(part.length()>63||part.startsWith("-")||part.endsWith("-"))throw new IllegalArgumentException("Invalid domain");return s;}
 static boolean matches(Set<String> list,String domain){String current=domain;while(true){if(list.contains(current))return true;int dot=current.indexOf('.');if(dot<0)return false;current=current.substring(dot+1);}}
 static boolean blocked(String domain,Set<String> blocked,Set<String> allowed){return !matches(allowed,domain)&&matches(blocked,domain);}
}
