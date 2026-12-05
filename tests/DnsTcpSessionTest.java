package nl.thuis.launcher;
import java.util.*;
public class DnsTcpSessionTest {
 static int checks;static void check(boolean b){checks++;if(!b)throw new AssertionError("Check "+checks);}
 static DnsWire.Packet packet(long seq,long ack,int flags,int window,byte[] data){DnsWire.Packet p=new DnsWire.Packet();p.seq=seq;p.ack=ack;p.flags=flags;p.window=window;p.data=data;return p;}
 static byte[] framed(){byte[] b=new byte[14];DnsWire.put16(b,0,12);return b;}
 public static void main(String[] args)throws Exception{
  DnsTcpSession s=new DnsTcpSession(packet(100,0,2,4096,new byte[0]),500,0);check(s.initial().seq==500&&s.initial().ack==101);check(s.tick(999).isEmpty());check(s.tick(1000).get(0).seq==500);
  check(s.receive(packet(101,501,16,4096,new byte[0]),1100).isEmpty());
  byte[] frame=framed();s.receive(packet(101,501,24,4096,Arrays.copyOf(frame,1)),1200);check(s.question()==null);s.receive(packet(102,501,24,4096,Arrays.copyOfRange(frame,1,14)),1201);check(s.question().length==12);check(s.question()==null);
  List<DnsTcpSession.Segment> out=s.answer(new byte[2300],1300);check(out.size()==1&&out.get(0).bytes.length==1000&&out.get(0).seq==501);check(s.tick(2400).get(0).seq==501);
  out=s.receive(packet(115,1501,16,4096,new byte[0]),2500);check(out.get(0).seq==1501&&out.get(0).bytes.length==1000);
  out=s.receive(packet(115,2501,16,4096,new byte[0]),2600);check(out.get(0).bytes.length==302);check(s.receive(packet(115,2803,16,4096,new byte[0]),2700).isEmpty());
  check(s.tick(34000).get(0).flags==20&&s.closed()); // idle close without disabling the VPN
  s=new DnsTcpSession(packet(10,0,2,4096,new byte[0]),100,0);s.receive(packet(11,101,16,4096,new byte[0]),1);
  s.receive(packet(11,101,25,4096,frame),2);check(s.question().length==12);out=s.answer(new byte[12],3);check(out.size()==1&&out.get(0).flags==24);out=s.receive(packet(26,115,16,4096,new byte[0]),4);check(out.get(0).flags==17);s.receive(packet(26,116,16,4096,new byte[0]),5);check(s.closed());
  s=new DnsTcpSession(packet(1,0,2,0,new byte[0]),5,0);s.receive(packet(2,6,16,0,frame),1);s.question();check(s.answer(new byte[20],2).isEmpty());out=s.receive(packet(16,6,16,5,new byte[0]),3);check(out.get(0).bytes.length==5); // respect client window
  s=new DnsTcpSession(packet(0xffffffffL,0,2,4096,new byte[0]),0xffffffffL,0);check(s.initial().ack==0);s.receive(packet(0,0,16,4096,frame),1);check(s.question().length==12);check(s.answer(new byte[12],2).get(0).seq==0);
  s=new DnsTcpSession(packet(100,0,2,4096,new byte[0]),50,0);s.receive(packet(101,51,16,4096,new byte[0]),1);s.receive(packet(101,51,24,4096,frame),2);check(s.question()!=null);out=s.receive(packet(101,51,24,4096,frame),3);check(out.get(0).ack==115);check(s.question()==null); // no replayed query
  s=new DnsTcpSession(packet(1,0,2,4096,new byte[0]),10,0);for(int i=1;i<=4;i++)check(!s.tick(i*1000).isEmpty());boolean failed=false;try{s.tick(5000);}catch(java.io.IOException e){failed=true;}check(failed);
  s=new DnsTcpSession(packet(1,0,2,4096,new byte[0]),10,0);s.receive(packet(2,11,16,4096,new byte[0]),1);s.receive(packet(2,11,25,4096,new byte[]{0}),2);failed=false;try{s.question();}catch(java.io.IOException e){failed=true;}check(failed);
  s=new DnsTcpSession(packet(1,0,2,4096,new byte[0]),10,0);s.receive(packet(2,11,4,4096,new byte[0]),1);check(s.closed()&&s.answer(new byte[12],2).isEmpty());
  System.out.println(checks+" DNS TCP assertions passed.");
 }
}
