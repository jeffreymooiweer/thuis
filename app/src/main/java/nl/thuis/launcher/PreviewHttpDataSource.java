package nl.thuis.launcher;

import android.net.Uri;
import androidx.media3.common.C;
import androidx.media3.datasource.*;
import java.io.*;
import java.net.HttpURLConnection;
import java.util.*;

@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
final class PreviewHttpDataSource extends BaseDataSource {
    private final PreviewStream stream;private HttpURLConnection connection;private InputStream input;private Uri uri;private boolean started;private long left;
    PreviewHttpDataSource(PreviewStream s){super(true);stream=s;}
    @Override public long open(DataSpec spec) throws IOException {
        transferInitializing(spec);Map<String,String> headers=new HashMap<>();headers.put("Accept-Encoding","identity");
        if(spec.position>0||spec.length!=C.LENGTH_UNSET)headers.put("Range","bytes="+spec.position+"-"+(spec.length==C.LENGTH_UNSET?"":spec.position+spec.length-1));
        try{connection=stream.connect(spec.uri.toString(),headers);uri=Uri.parse(connection.getURL().toString());input=connection.getInputStream();
            if(!stream.dynamicRange.equals("sdr")&&spec.position>0&&connection.getResponseCode()!=206)throw new IOException("Original preview requires range seeking");
            if(connection.getResponseCode()==200&&spec.position>0){long skip=spec.position;byte[] b=new byte[8192];while(skip>0){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();int n=input.read(b,0,(int)Math.min(skip,b.length));if(n<0)throw new EOFException();skip-=n;}}
            long length=connection.getContentLengthLong();left=spec.length!=C.LENGTH_UNSET?spec.length:length>=0?Math.max(0,length-(connection.getResponseCode()==200?spec.position:0)):C.LENGTH_UNSET;
            transferStarted(spec);started=true;return left;
        }catch(IOException e){close();throw e;}
    }
    @Override public int read(byte[] buffer,int offset,int length) throws IOException {if(length==0)return 0;if(left==0)return C.RESULT_END_OF_INPUT;if(left!=C.LENGTH_UNSET)length=(int)Math.min(left,length);int n=input.read(buffer,offset,length);if(n<0)return C.RESULT_END_OF_INPUT;if(left!=C.LENGTH_UNSET)left-=n;bytesTransferred(n);return n;}
    @Override public Uri getUri(){return uri;}
    @Override public Map<String,List<String>> getResponseHeaders(){return connection==null?Collections.emptyMap():connection.getHeaderFields();}
    @Override public void close() throws IOException {try{if(input!=null)input.close();}finally{input=null;if(connection!=null)connection.disconnect();connection=null;uri=null;if(started){started=false;transferEnded();}}}
}
