package ink.scan;

import android.app.Application;
import android.content.SharedPreferences;

public final class Ink extends Application {
    private SharedPreferences prefs;
    @Override public void onCreate(){
        super.onCreate();
        prefs=getSharedPreferences("language",MODE_PRIVATE);
        Lang.configure(prefs.getBoolean("english",false),prefs.getBoolean("englishOcr",false));
    }
    void languages(boolean english,boolean englishOcr){
        prefs.edit().putBoolean("english",english).putBoolean("englishOcr",englishOcr).apply();
        Lang.configure(english,englishOcr);
    }
}
