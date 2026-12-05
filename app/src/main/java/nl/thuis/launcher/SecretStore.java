package nl.thuis.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Device-bound encryption. Neither tokens nor decrypted preferences are sent to the WebView. */
final class SecretStore {
    private static final String ALIAS="thuis.plex.tokens.v1";
    private final SharedPreferences prefs;
    SecretStore(Context context){prefs=context.getSharedPreferences("secrets",Context.MODE_PRIVATE);}
    private SecretKey key() throws Exception {synchronized(SecretStore.class){
        KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
        if(!ks.containsAlias(ALIAS)){
            KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());g.generateKey();
        }
        return (SecretKey)ks.getKey(ALIAS,null);
    }}
    synchronized void put(String name,String value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        String v=Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(value.getBytes("UTF-8")),Base64.NO_WRAP);
        if(!prefs.edit().putString(name,v).commit())throw new Exception("Could not save the connection.");
    }
    synchronized String get(String name) throws Exception {
        String v=prefs.getString(name,"");if(v.isEmpty())return "";
        String[] parts=v.split(":",2);if(parts.length!=2)throw new Exception("Invalid local connection.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new String(c.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)),"UTF-8");
    }
    // Binary cache encryption uses the same device-bound key, without large SharedPreferences values.
    byte[] seal(byte[] value) throws Exception {
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
        byte[] iv=c.getIV(),encrypted=c.doFinal(value),out=new byte[1+iv.length+encrypted.length];
        out[0]=(byte)iv.length;System.arraycopy(iv,0,out,1,iv.length);System.arraycopy(encrypted,0,out,1+iv.length,encrypted.length);return out;
    }
    byte[] open(byte[] value) throws Exception {
        if(value.length<30||value[0]!=12)throw new java.io.IOException("Invalid encrypted cache.");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,value,1,12));
        return c.doFinal(value,13,value.length-13);
    }
    synchronized void remove(String name){prefs.edit().remove(name).commit();}
    synchronized void clear(){prefs.edit().remove("account").remove("server").commit();}
}
