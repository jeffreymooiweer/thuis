package nl.thuis.launcher;

import org.junit.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class ApkArchiveTest {
    File root,source,staging;
    @Before public void setup()throws Exception{root=Files.createTempDirectory("home-installer-test").toFile();source=new File(root,"source.apkm");staging=new File(root,"stage");}
    @After public void cleanup(){ApkArchive.clean(staging);source.delete();root.delete();}
    byte[] apk(String text)throws Exception{ByteArrayOutputStream b=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(b)){z.putNextEntry(new ZipEntry("AndroidManifest.xml"));z.write(text.getBytes("UTF-8"));z.closeEntry();}return b.toByteArray();}
    void bundle(String... names)throws Exception{try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(source))){for(String name:names){z.putNextEntry(new ZipEntry(name));z.write(apk(name));z.closeEntry();}}}
    @Test public void keepsAllSignedPartsByteForByteWithBaseFirst()throws Exception{
        bundle("split_config.nl.apk","split_config.arm64_v8a.apk","base.apk","split_config.armeabi_v7a.apk");
        List<File> files=ApkArchive.unpack(source,staging,256L*1024*1024,()->false);assertEquals(4,files.size());assertEquals("base.apk",files.get(0).getName());
        try(ZipFile z=new ZipFile(source)){String[] expected={"base.apk","split_config.nl.apk","split_config.arm64_v8a.apk","split_config.armeabi_v7a.apk"};for(int i=0;i<4;i++)assertArrayEquals(z.getInputStream(z.getEntry(expected[i])).readAllBytes(),Files.readAllBytes(files.get(i).toPath()));}
    }
    @Test public void rejectsMissingAndDuplicateBase()throws Exception{for(String[] names:new String[][]{{"config.apk"},{"base.apk","nested/base.apk"}}){bundle(names);fails("archive",128L*1024*1024);}}
    @Test public void rejectsTraversalInsteadOfWritingOutsideStaging()throws Exception{bundle("base.apk","../outside.apk");fails("archive",128L*1024*1024);assertFalse(new File(root,"outside.apk").exists());}
    @Test public void enforcesExpandedBudgetAndCleansPartialFiles()throws Exception{bundle("base.apk","split.apk");fails("space",32L*1024*1024+2);assertFalse(staging.exists());}
    @Test public void cancellationRemovesPartialStaging()throws Exception{bundle("base.apk","split.apk");try{ApkArchive.unpack(source,staging,128L*1024*1024,()->true);fail();}catch(ApkArchive.Failure e){assertEquals("cancelled",e.code);}assertFalse(staging.exists());}
    @Test public void rejectsNonApkPayloadInsideBundle()throws Exception{try(ZipOutputStream z=new ZipOutputStream(new FileOutputStream(source))){z.putNextEntry(new ZipEntry("base.apk"));z.write(new byte[]{1,2,3});z.closeEntry();}try{ApkArchive.unpack(source,staging,128L*1024*1024,()->false);fail();}catch(IOException expected){}assertFalse(staging.exists());}
    void fails(String code,long size)throws Exception{try{ApkArchive.unpack(source,staging,size,()->false);fail();}catch(ApkArchive.Failure e){assertEquals(code,e.code);}}
}
