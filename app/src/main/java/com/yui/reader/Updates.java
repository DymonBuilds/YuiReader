package com.yui.reader;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import org.json.*;
import java.net.*;
import java.io.*;
import java.util.regex.*;

final class Updates {
    private static final String API="https://api.github.com/repos/DymonBuilds/YuiReader/releases?per_page=100";
    private static final String REPO="https://github.com/DymonBuilds/YuiReader/releases";
    private final Activity activity;
    Updates(Activity a){activity=a;}
    static int[] version(String s){
        Matcher m=Pattern.compile("^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-(dev|alpha|beta|rc)\\.(\\d+))?$").matcher(s);
        if(!m.matches())return null;
        try {String stage=m.group(4); int rank=stage==null?4:stage.equals("dev")?0:stage.equals("alpha")?1:stage.equals("beta")?2:3;
            return new int[]{Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)),rank,stage==null?0:Integer.parseInt(m.group(5))};
        }catch(NumberFormatException e){return null;}
    }
    static int compare(int[] a,int[] b){for(int i=0;i<a.length;i++){int c=Integer.compare(a[i],b[i]);if(c!=0)return c;}return 0;}
    void check(){
        Toast.makeText(activity,"Checking GitHub releases…",Toast.LENGTH_SHORT).show();
        new Thread(()->{HttpURLConnection c=null;try{
            String installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0).versionName;
            int[] current=version(installed);if(current==null)throw new IOException("Unknown installed version");
            c=(HttpURLConnection)new URL(API).openConnection();c.setConnectTimeout(12000);c.setReadTimeout(15000);c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","YuiReader-Android");
            if(c.getResponseCode()!=200)throw new IOException("GitHub HTTP "+c.getResponseCode());
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){bytes.write(b,0,n);if(bytes.size()>8*1024*1024)throw new IOException("Release response too large");}}
            JSONArray releases=new JSONArray(bytes.toString("UTF-8"));JSONObject best=null;String url=null;int[] top=current;
            for(int i=0;i<releases.length();i++){JSONObject r=releases.optJSONObject(i);if(r==null||r.optBoolean("draft"))continue;int[] v=version(r.optString("tag_name"));if(v==null||compare(v,top)<=0)continue;JSONArray assets=r.optJSONArray("assets");if(assets==null)continue;
                for(int j=0;j<assets.length();j++){JSONObject a=assets.optJSONObject(j);if(a==null||!a.optString("name").equals("YuiReader.apk"))continue;String u=a.optString("browser_download_url");if(!u.startsWith(REPO+"/download/"))continue;best=r;top=v;url=u;break;}}
            JSONObject result=best;String download=url;
            activity.runOnUiThread(()->{if(activity.isFinishing()||activity.isDestroyed())return;if(result==null){new AlertDialog.Builder(activity).setTitle("No newer APK found").setMessage("Installed: "+installed+"\nNo newer compatible release APK is published.").setPositiveButton("OK",null).show();return;}
                new AlertDialog.Builder(activity).setTitle("Update available: "+result.optString("tag_name")).setMessage("Installed: "+installed+"\n\n"+result.optString("body","No release notes")+"\n\nDownload the APK, then open it to install the update. Do not uninstall Yui Reader.").setNegativeButton("Later",null).setPositiveButton("Download APK",(d,w)->open(download)).setNeutralButton("Release page",(d,w)->open(REPO)).show();});
        }catch(Exception e){activity.runOnUiThread(()->{if(!activity.isFinishing()&&!activity.isDestroyed())new AlertDialog.Builder(activity).setTitle("Update check failed").setMessage(e.getMessage()).setPositiveButton("OK",null).setNeutralButton("GitHub releases",(d,w)->open(REPO)).show();});}finally{if(c!=null)c.disconnect();}}).start();
    }
    private void open(String url){try{activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(ActivityNotFoundException e){Toast.makeText(activity,"No browser available",Toast.LENGTH_LONG).show();}}
}
