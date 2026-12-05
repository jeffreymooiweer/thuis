package nl.thuis.launcher;
import java.security.*;import java.security.spec.*;import javax.crypto.*;import javax.crypto.spec.*;import java.util.*;import org.json.*;
final class ManagementCrypto {
 static byte[] unbase(String s){return Base64.getDecoder().decode(s);}
 static String base(byte[] b){return Base64.getEncoder().encodeToString(b);}
 static KeyPair generate() throws Exception {KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(3072);return g.generateKeyPair();}
 static byte[] unwrap(PrivateKey key,String wrapped) throws Exception {Cipher c=Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");c.init(Cipher.DECRYPT_MODE,key,new OAEPParameterSpec("SHA-256","MGF1",MGF1ParameterSpec.SHA256,PSource.PSpecified.DEFAULT));byte[] result=c.doFinal(unbase(wrapped));if(result.length!=32)throw new GeneralSecurityException();return result;}
 static JSONObject decrypt(JSONObject envelope,byte[] key) throws Exception {byte[] iv=unbase(envelope.getString("iv"));if(iv.length!=12)throw new GeneralSecurityException();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,iv));return new JSONObject(new String(c.doFinal(unbase(envelope.getString("data"))),"UTF-8"));}
 static JSONObject encrypt(JSONObject data,byte[] key) throws Exception {Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"));return new JSONObject().put("iv",base(c.getIV())).put("data",base(c.doFinal(data.toString().getBytes("UTF-8"))));}
}
