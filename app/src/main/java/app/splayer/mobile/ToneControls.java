// Session-scoped Equalizer. Does not attach to the global output.
package app.splayer.mobile;
import android.content.*;
import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;

public final class ToneControls {
    private final SharedPreferences prefs;
    Equalizer eq;
    int session;
    ToneControls(SharedPreferences store){prefs=store;}
    boolean on(){return prefs.getBoolean("tone.enabled",false);}
    void close(){
        if(eq!=null)try{eq.release();}catch(RuntimeException ignored){}
        eq=null;session=0;
    }
    String key(short band){return "tone.hz."+eq.getCenterFreq(band);}
    short level(short band){return (short)prefs.getInt(key(band),0);}
    void set(short band,short value){
        if(eq==null)return;
        try{eq.setBandLevel(band,value);prefs.edit().putInt(key(band),value).apply();}catch(RuntimeException ignored){}
    }
    boolean attach(MediaPlayer player){
        if(!on()){close();return true;}
        if(player==null)return false;
        try{return attachSession(player.getAudioSessionId());}catch(RuntimeException e){close();return false;}
    }
    boolean attachSession(int id){
        if(!on()){close();return true;}
        try{
            if(id<=0)return false;
            if(session==id&&eq!=null)return true;
            close();
            eq=new Equalizer(0,id);
            session=id;
            short[] range=eq.getBandLevelRange();
            for(short i=0;i<eq.getNumberOfBands();i++)
                eq.setBandLevel(i,(short)Math.min(range[1],Math.max(range[0],level(i))));
            if(eq.setEnabled(true)!=0)throw new IllegalStateException();
            return true;
        }catch(RuntimeException e){close();return false;}
    }
}
