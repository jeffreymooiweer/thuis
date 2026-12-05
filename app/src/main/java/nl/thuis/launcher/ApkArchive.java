package nl.thuis.launcher;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.zip.*;

/** APK/APKM staging adapted from the owner's APK Installer 1.0.1.
 * Original signed APK bytes are retained; Android chooses resources/ABIs during installation. */
final class ApkArchive {
    static final long MAX_EXPANDED=1024L*1024*1024;
    static final int MAX_PARTS=512;
    static final class Failure extends IOException {
        final String code;
        Failure(String code){super(code);this.code=code;}
    }
    static List<File> unpack(File source,File staging,long available,BooleanSupplier cancelled)throws IOException {
        if(!staging.isDirectory()&&!staging.mkdirs())throw new Failure("space");
        long budget=Math.min(MAX_EXPANDED,Math.max(0,(available-32L*1024*1024)/2));
        List<File> files=new ArrayList<>();
        try(ZipFile zip=new ZipFile(source)){
            List<ZipEntry> entries=new ArrayList<>();ZipEntry base=null;Set<String> names=new HashSet<>();
            for(Enumeration<? extends ZipEntry> e=zip.entries();e.hasMoreElements();){
                ZipEntry entry=e.nextElement();String name=entry.getName();
                if(entry.isDirectory()||!name.toLowerCase(Locale.ROOT).endsWith(".apk"))continue;
                if(entries.size()>=MAX_PARTS||name.startsWith("/")||name.contains("\\")||Arrays.asList(name.split("/")).contains("..")||!names.add(name))throw new Failure("archive");
                if(new File(name).getName().equals("base.apk")){if(base!=null)throw new Failure("archive");base=entry;}
                entries.add(entry);
            }
            if(base==null)throw new Failure("archive");entries.remove(base);entries.add(0,base);
            long total=0;
            for(int i=0;i<entries.size();i++){
                ZipEntry entry=entries.get(i);if(entry.getSize()>budget-total)throw new Failure("space");
                File part=new File(staging,i==0?"base.apk":String.format(Locale.ROOT,"split-%03d.apk",i));files.add(part);
                CRC32 crc=new CRC32();long written=0;
                try(InputStream in=zip.getInputStream(entry);FileOutputStream out=new FileOutputStream(part)){
                    byte[] buffer=new byte[65536];int n;
                    while((n=in.read(buffer))!=-1){if(cancelled.getAsBoolean())throw new Failure("cancelled");if(n>budget-total)throw new Failure("space");out.write(buffer,0,n);crc.update(buffer,0,n);total+=n;written+=n;}
                    out.getFD().sync();
                }
                if(written==0||entry.getSize()>=0&&entry.getSize()!=written||entry.getCrc()>=0&&crc.getValue()!=entry.getCrc())throw new Failure("archive");
                try(ZipFile apk=new ZipFile(part)){if(apk.getEntry("AndroidManifest.xml")==null)throw new Failure("archive");}
            }
            return files;
        }catch(IOException e){for(File f:files)f.delete();staging.delete();throw e;}
    }
    static void clean(File staging){File[] files=staging.listFiles();if(files!=null)for(File file:files)if(file.isFile())file.delete();staging.delete();}
}
