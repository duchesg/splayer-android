// In-memory fixture. No Android storage, credentials, or media files.
package app.splayer.mobile;
import android.content.*;
import android.content.res.AssetManager;
import android.os.Handler;
import android.widget.ImageView;
import java.io.*;
import java.util.*;
import java.util.concurrent.Executor;
import java.lang.reflect.Proxy;
final class Library extends Context {
    static SharedPreferences memory(){
        Map<String,Object> data=new HashMap<>();
        return (SharedPreferences)Proxy.newProxyInstance(Library.class.getClassLoader(),
            new Class[]{SharedPreferences.class},(instance,method,a)->{
                String name=method.getName();
                if(name.equals("edit"))return Proxy.newProxyInstance(Library.class.getClassLoader(),
                    new Class[]{SharedPreferences.Editor.class},(editor,m,b)->{
                        if(m.getName().equals("apply"))return null;
                        if(m.getName().equals("remove"))data.remove(b[0]);else data.put((String)b[0],b[1]);
                        return editor;
                    });
                if(name.equals("contains"))return data.containsKey(a[0]);
                if(name.equals("getAll"))return new HashMap<>(data);
                return data.getOrDefault(a[0],a[1]);
            });
    }
    SharedPreferences prefs=memory(),sourcePrefs=memory();
    SharedPreferences getSharedPreferences(String name,int mode){return sourcePrefs;}
    final Map<String,Song> songs=new HashMap<>();
    void retain(Collection<Song> list){for(Song s:list)songs.put(s.id,s);}
    File getFilesDir(){throw new AssertionError();}
    AssetManager getAssets(){throw new AssertionError();}
    File artFile(String id){throw new AssertionError();}
    void coverView(ImageView icon,Song song){throw new AssertionError();}
    void message(String message){throw new AssertionError(message);}
    Handler ui;
    Executor io;
}
