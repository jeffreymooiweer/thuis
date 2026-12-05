package nl.thuis.launcher;

import android.content.Context;
import org.json.*;
import java.io.IOException;
import java.util.*;

/** Request-service credentials never enter the WebView or portable backups. */
final class MediaRequests {
    private final SecretStore secrets;
    private final Map<String,RequestApi> clients=new HashMap<>();
    MediaRequests(Context context){secrets=new SecretStore(context);}
    synchronized boolean connected(String provider)throws Exception {return Arrays.asList("overseerr","ombi").contains(provider)&&!secrets.get("requests."+provider).isEmpty();}
    synchronized RequestApi.Transport catalogTransport(String provider)throws Exception {return client(provider).transport;}
    private RequestApi client(String provider)throws Exception {
        if(!Arrays.asList("overseerr","ombi").contains(provider))throw new IOException("Kies een ondersteunde aanvraagdienst.");
        if(!clients.containsKey(provider)){String raw=secrets.get("requests."+provider);if(raw.isEmpty())throw new IOException("Koppel eerst de aanvraagdienst.");JSONObject saved=new JSONObject(raw);RequestApi.Http http=new RequestApi.Http(MediaClient.server(saved.getString("base")),provider);http.credential=saved.getString("credential");http.mode=saved.optString("mode","session");clients.put(provider,new RequestApi(provider,http));}return clients.get(provider);
    }
    synchronized JSONObject handle(JSONObject q)throws Exception {
        String op=q.optString("op"),provider=q.optString("provider");if(op.equals("list")){JSONArray result=new JSONArray();for(String p:new String[]{"overseerr","ombi"})result.put(new JSONObject().put("id",p).put("connected",!secrets.get("requests."+p).isEmpty()));return new JSONObject().put("services",result);}
        if(!Arrays.asList("overseerr","ombi").contains(provider))throw new IOException("Kies een ondersteunde aanvraagdienst.");
        if(op.equals("connect")){String base=MediaClient.server(q.optString("server"));RequestApi.Http http=new RequestApi.Http(base,provider);String apiKey=q.optString("apiKey");if(!apiKey.isEmpty()){if(!apiKey.matches("[A-Za-z0-9_+./=-]{16,512}"))throw new IOException("Ongeldige API-sleutel.");http.mode="key";http.credential=apiKey;}else{JSONObject auth=(JSONObject)http.call("POST",provider.equals("ombi")?"/api/v1/Token":"/api/v1/auth/local",new JSONObject().put(provider.equals("ombi")?"username":"email",q.optString("user")).put("password",q.optString("password")));if(provider.equals("ombi"))http.credential=auth.optString("access_token");}
            if(http.credential.isEmpty())throw new IOException("De dienst gaf geen sessie terug.");http.call("GET",provider.equals("ombi")?"/api/v1/Identity":"/api/v1/auth/me",null);
            secrets.put("requests."+provider,new JSONObject().put("base",base).put("credential",http.credential).put("mode",http.mode).toString());clients.put(provider,new RequestApi(provider,http));return new JSONObject().put("connected",true).put("message","Aanvraagdienst gekoppeld.");}
        if(op.equals("disconnect")){clients.remove(provider);secrets.remove("requests."+provider);return new JSONObject().put("connected",false);}
        RequestApi api=client(provider);switch(op){case"search":return new JSONObject().put("items",api.search(q.optString("query")));case"inspect":return api.inspect(q.optString("id"));case"detail":return api.detail(q.optString("id"));case"prepare":return api.prepare(q.optString("id"),q.optInt("season",0));case"submit":return api.submit(q.optString("ticket"));case"requests":return new JSONObject().put("items",api.requests());default:throw new IOException("Onbekende aanvraagactie.");}
    }
}
