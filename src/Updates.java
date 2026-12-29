package ink.scan;

import java.io.IOException;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;

final class Updates {
    static final String PROFILE="https://github.com/Ark-Ash";
    static final String REPO=PROFILE+"/InkScan";
    static final String LATEST=REPO+"/releases/latest";
    private static final String TAG=REPO+"/releases/tag/";

    // The only network entry point. Never follow a redirect or download an asset.
    static String check() throws IOException {
        HttpsURLConnection c=(HttpsURLConnection)new URL(LATEST).openConnection();
        try{
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(7000);
            c.setReadTimeout(7000);
            c.setRequestMethod("HEAD");
            return release(c.getResponseCode(),c.getHeaderField("Location"));
        }finally{c.disconnect();}
    }
    static String release(int status,String location)throws IOException{
        if((status!=302&&status!=301&&status!=307&&status!=308)||location==null||!location.startsWith(TAG))
            throw new IOException("Release unavailable");
        String version=location.substring(TAG.length()).replaceFirst("^[vV]","");
        if(!version.matches("[0-9]{1,8}(\\.[0-9]{1,8}){1,2}"))throw new IOException("Unknown tag");
        return version;
    }
    static boolean newer(String published,String installed){
        String[] l=published.split("\\."),r=installed.split("-",2)[0].split("\\.");
        for(int i=0;i<3;i++){
            int a=i<l.length?Integer.parseInt(l[i]):0,b=i<r.length?Integer.parseInt(r[i]):0;
            if(a!=b)return a>b;
        }
        return installed.contains("-");
    }
}
