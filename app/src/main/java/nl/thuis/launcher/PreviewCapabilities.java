package nl.thuis.launcher;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaFormat;
import android.os.Build;
import android.view.Display;
import java.util.Locale;

/** Read-only capability checks. Android's video pipeline owns HDR output. */
final class PreviewCapabilities {
    private static final class Codecs {static final MediaCodecInfo[] ALL=new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos();}
    static boolean supports(Context context,PreviewMedia.Source source){
        try{
            DisplayManager manager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);Display display=manager==null?null:manager.getDisplay(Display.DEFAULT_DISPLAY);if(display==null)return false;
            int required=source.range.equals("dolby-vision")?Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION:source.range.equals("hlg")?Display.HdrCapabilities.HDR_TYPE_HLG:Display.HdrCapabilities.HDR_TYPE_HDR10;
            boolean hdr=false;for(int type:display.getHdrCapabilities().getSupportedHdrTypes())if(type==required)hdr=true;if(!hdr)return false;
            for(MediaCodecInfo info:Codecs.ALL){
                String name=info.getName().toLowerCase(Locale.ROOT);if(info.isEncoder()||(Build.VERSION.SDK_INT>=29?info.isSoftwareOnly():name.startsWith("omx.google.")||name.startsWith("c2.android.")))continue;
                try{MediaCodecInfo.CodecCapabilities caps=info.getCapabilitiesForType(source.codec);MediaCodecInfo.VideoCapabilities video=caps.getVideoCapabilities();if(video==null||!video.isSizeSupported(source.width,source.height)||source.frameRate>0&&!video.areSizeAndRateSupported(source.width,source.height,source.frameRate))continue;
                    MediaFormat format=MediaFormat.createVideoFormat(source.codec,source.width,source.height);
                    if(source.range.equals("dolby-vision"))format.setInteger(MediaFormat.KEY_PROFILE,1<<source.dolbyProfile);
                    else if(source.codec.equals("video/hevc"))format.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10);
                    else if(source.codec.equals("video/av01"))format.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10);
                    else if(source.codec.equals("video/x-vnd.on2.vp9"))format.setInteger(MediaFormat.KEY_PROFILE,MediaCodecInfo.CodecProfileLevel.VP9Profile2);
                    if(caps.isFormatSupported(format))return true;
                }catch(IllegalArgumentException ignored){}
            }
        }catch(Exception ignored){}return false;
    }
}
