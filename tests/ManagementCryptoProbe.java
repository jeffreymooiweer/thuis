package nl.thuis.launcher;
import java.io.*;import java.security.*;import org.json.*;
public class ManagementCryptoProbe {
 public static void main(String[] args)throws Exception{KeyPair pair=ManagementCrypto.generate();System.out.println(ManagementCrypto.base(pair.getPublic().getEncoded()));String line=new BufferedReader(new InputStreamReader(System.in,"UTF-8")).readLine();JSONObject envelope=new JSONObject(line);byte[] key=ManagementCrypto.unwrap(pair.getPrivate(),envelope.getString("key"));JSONObject request=ManagementCrypto.decrypt(envelope,key);System.out.println(ManagementCrypto.encrypt(new JSONObject().put("received",request.getString("action")).put("unicode",request.getJSONObject("data").getString("name")),key));}
}
