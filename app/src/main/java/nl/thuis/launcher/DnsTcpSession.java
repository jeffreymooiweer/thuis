package nl.thuis.launcher;
import java.io.*;import java.util.*;
/** Bounded stop-and-wait TCP endpoint for DNS over the local TUN. No external TCP routing. */
final class DnsTcpSession {
 static final class Segment {final int flags;final long seq,ack;final byte[] bytes;Segment(int f,long s,long a,byte[] b){flags=f;seq=s;ack=a;bytes=b;}}
 final DnsWire.Packet packet;private long client,server,lastSent,lastUsed;private int window=65535,retries;private boolean established,clientFin,finSent,closed,working;private Segment flight;private byte[] received=new byte[0],pending=new byte[0];
 DnsTcpSession(DnsWire.Packet first,long initial,long now){packet=first;client=add(first.seq,1);server=initial&0xffffffffL;window=first.window;lastUsed=now;flight=new Segment(18,server,client,new byte[0]);server=add(server,1);lastSent=now;}
 static long add(long a,long b){return (a+b)&0xffffffffL;}
 synchronized Segment initial(){return flight;}
 synchronized List<Segment> receive(DnsWire.Packet p,long now)throws IOException{
  lastUsed=now;List<Segment> out=new ArrayList<>();if(closed)return out;if((p.flags&4)!=0){closed=true;return out;}
  if((p.flags&2)!=0){if(!established){lastSent=now;out.add(flight);}else out.add(ack());return out;}
  window=p.window;
  if((p.flags&16)!=0&&flight!=null&&p.ack==server){boolean wasFin=(flight.flags&1)!=0;flight=null;retries=0;established=true;if(wasFin){closed=true;return out;}}
  if(!established){out.add(initial());return out;}
  if(p.seq!=client){out.add(ack());return out;}
  if(clientFin&&p.data.length>0)throw new IOException("TCP data after FIN");
  if(p.data.length>0){if(received.length+p.data.length>65537)throw new IOException("DNS query too large");received=concat(received,p.data);client=add(client,p.data.length);out.add(ack());}
  if((p.flags&1)!=0&&!clientFin){clientFin=true;client=add(client,1);out.add(ack());}
  Segment next=next(now);if(next!=null)out.add(next);return out;
 }
 synchronized byte[] question()throws IOException{
  if(closed||working)return null;if(received.length<2){if(clientFin&&received.length>0)throw new IOException("Incomplete DNS query");return null;}int size=DnsWire.u16(received,0);if(size<12)throw new IOException("Invalid DNS query");if(received.length<size+2){if(clientFin)throw new IOException("Incomplete DNS query");return null;}byte[] q=Arrays.copyOfRange(received,2,size+2);received=Arrays.copyOfRange(received,size+2,received.length);working=true;return q;
 }
 synchronized List<Segment> answer(byte[] value,long now)throws IOException{
  working=false;if(closed)return Collections.emptyList();if(value.length>65535||pending.length+value.length+2>131074)throw new IOException("DNS buffer full");byte[] framed=new byte[value.length+2];DnsWire.put16(framed,0,value.length);System.arraycopy(value,0,framed,2,value.length);pending=concat(pending,framed);lastUsed=now;Segment s=next(now);return s==null?Collections.emptyList():Collections.singletonList(s);
 }
 synchronized List<Segment> tick(long now)throws IOException{
  if(closed)return Collections.emptyList();if(now-lastUsed>30000){if(flight==null&&!working&&pending.length==0&&received.length==0){closed=true;return Collections.singletonList(new Segment(20,server,client,new byte[0]));}throw new IOException("DNS TCP timeout");}
  if(flight!=null&&now-lastSent>=1000){if(++retries>4)throw new IOException("DNS TCP response not acknowledged");lastSent=now;return Collections.singletonList(flight);}Segment s=next(now);return s==null?Collections.emptyList():Collections.singletonList(s);
 }
 synchronized boolean closed(){return closed;}
 private Segment ack(){return new Segment(16,server,client,new byte[0]);}
 private Segment next(long now){if(!established||closed||flight!=null)return null;if(pending.length>0&&window>0){int size=Math.min(pending.length,Math.min(window,1000));byte[] bytes=Arrays.copyOf(pending,size);pending=Arrays.copyOfRange(pending,size,pending.length);flight=new Segment(24,server,client,bytes);server=add(server,size);}else if(clientFin&&!working&&received.length==0&&pending.length==0&&!finSent){flight=new Segment(17,server,client,new byte[0]);server=add(server,1);finSent=true;}if(flight!=null){lastSent=now;retries=0;}return flight;}
 private static byte[] concat(byte[] a,byte[] b){byte[] out=Arrays.copyOf(a,a.length+b.length);System.arraycopy(b,0,out,a.length,b.length);return out;}
}
