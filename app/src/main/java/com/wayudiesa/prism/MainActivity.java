package com.wayudiesa.prism;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Html;
import android.webkit.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private static final String HOME = "https://prism.local/index.html";
    private WebView web;
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private boolean ready;
    private String pendingQuery = "";
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false); s.setAllowContentAccess(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        web.addJavascriptInterface(new Bridge(), "PrismNative");
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if (!"prism.local".equals(u.getHost())) return null;
                String p = u.getPath();
                if (!Arrays.asList("/index.html", "/app.js", "/style.css").contains(p)) return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found", Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
                try { return new WebResourceResponse(p.endsWith(".js") ? "application/javascript" : p.endsWith(".css") ? "text/css" : "text/html", "UTF-8", getAssets().open(p.substring(1))); }
                catch (IOException e) { return new WebResourceResponse("text/plain", "UTF-8", new ByteArrayInputStream(new byte[0])); }
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !HOME.equals(r.getUrl().toString()); }
            @Override public void onPageFinished(WebView v, String url) { if (HOME.equals(url)) { ready = true; deliverQuery(); } }
        });
        readIntent(getIntent()); web.loadUrl(HOME);
    }
    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); setIntent(i); readIntent(i); deliverQuery(); }
    private void readIntent(Intent i) { Uri u = i.getData(); if (u != null && "prism".equals(u.getScheme()) && "discover".equals(u.getHost())) { String q = u.getQueryParameter("q"); pendingQuery = q == null ? "" : q.substring(0, Math.min(150,q.length())); } }
    private void deliverQuery() { if (ready && !pendingQuery.isEmpty()) { js("window.Prism.deepLink(" + JSONObject.quote(pendingQuery) + ")"); pendingQuery = ""; } }
    private void js(String code) { runOnUiThread(() -> { if (!isFinishing()) web.evaluateJavascript(code,null); }); }
    @Override public void onBackPressed() { js("window.Prism.back()"); }
    @Override protected void onDestroy() { io.shutdownNow(); web.destroy(); super.onDestroy(); }
    private static String enc(String s) throws Exception { return URLEncoder.encode(s,"UTF-8"); }
    private static boolean https(String u) { try { URI p = new URI(u); return "https".equalsIgnoreCase(p.getScheme()) && p.getHost()!=null && p.getUserInfo()==null; } catch(Exception e){return false;} }
    private static HttpURLConnection connect(String url) throws Exception {
        for(int i=0;i<5;i++) {
            if(!https(url)) throw new IOException("Only HTTPS is supported");
            HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
            c.setConnectTimeout(12000); c.setReadTimeout(18000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent","PrismImageDiscovery/1.0 (Android image browser)");
            int status=c.getResponseCode();
            if(status>=300 && status<400) { String loc=c.getHeaderField("Location"); c.disconnect(); if(loc==null) throw new IOException("Invalid redirect"); url=new URL(new URL(url),loc).toString(); continue; }
            if(status!=200){c.disconnect();throw new IOException("Provider HTTP "+status);}
            return c;
        }
        throw new IOException("Too many redirects");
    }
    private static byte[] bytes(String url, int max, boolean image) throws Exception {
        HttpURLConnection c=connect(url);
        try {
            String t=c.getContentType(); if(image && (t==null || !t.startsWith("image/"))) throw new IOException("Not an image");
            try(InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) { byte[] b=new byte[16384]; int n; while((n=in.read(b))!=-1){ if(out.size()+n>max) throw new IOException("Image or response too large");out.write(b,0,n); } return out.toByteArray(); }
        } finally { c.disconnect(); }
    }
    private static JSONObject getJson(String url) throws Exception {return new JSONObject(new String(bytes(url,4*1024*1024,false),java.nio.charset.StandardCharsets.UTF_8));}
    private static String clean(String s) {return Html.fromHtml(s,Html.FROM_HTML_MODE_LEGACY).toString().trim();}
    private static String str(JSONObject o,String k) {return o.isNull(k)?"":o.optString(k,"");}
    private static String meta(JSONObject o,String key) {JSONObject x=o.optJSONObject(key);return x==null?"":clean(str(x,"value"));}
    private static JSONObject item(String id,String title,String thumb,String original,String creator,String license,String licenseUrl,String source,String provider,int w,int h) throws Exception {
        return new JSONObject().put("id",id).put("title",title).put("thumb",thumb).put("url",original).put("creator",creator).put("license",license).put("licenseUrl",licenseUrl).put("source",source).put("provider",provider).put("width",w).put("height",h);
    }
    private JSONObject openverse(String q,int page) throws Exception {
        JSONObject root=getJson("https://api.openverse.org/v1/images/?q="+enc(q)+"&page_size=20&page="+page+"&mature=false&license=cc0,pdm,by,by-sa");
        JSONArray arr=root.optJSONArray("results"), result=new JSONArray(); if(arr==null)throw new IOException("Missing results");
        for(int i=0;i<arr.length();i++){JSONObject a=arr.getJSONObject(i); String lic=str(a,"license").toLowerCase(Locale.ROOT);String thumb=str(a,"thumbnail"), original=str(a,"url"); if(!Arrays.asList("cc0","pdm","by","by-sa").contains(lic)||a.optBoolean("mature")||!https(thumb))continue;
            if(!https(original)) original=thumb;
            result.put(item("ov:"+str(a,"id"),clean(str(a,"title")),thumb,original,clean(str(a,"creator")),lic.toUpperCase(Locale.ROOT)+(str(a,"license_version").isEmpty()?"":" "+str(a,"license_version")),str(a,"license_url"),str(a,"foreign_landing_url"),"Openverse",a.optInt("width"),a.optInt("height")));
        }
        return new JSONObject().put("items",result).put("more",page<root.optInt("page_count",page)).put("provider","openverse");
    }
    private JSONObject commons(String q,int page) throws Exception {
        JSONObject root=getJson("https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrnamespace=6&gsrsearch="+enc(q+" filetype:bitmap")+"&gsrlimit=20&gsroffset="+((page-1)*20)+"&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata&iiurlwidth=640&iiextmetadatafilter=LicenseShortName%7CArtist%7CLicenseUrl%7CImageDescription");
        JSONObject query=root.optJSONObject("query"); JSONArray arr=query==null?null:query.optJSONArray("pages"), result=new JSONArray();
        if(root.has("error"))throw new IOException("Commons search error");
        if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject a=arr.getJSONObject(i);JSONArray ii=a.optJSONArray("imageinfo");if(ii==null||ii.length()==0)continue;JSONObject f=ii.getJSONObject(0),m=f.optJSONObject("extmetadata");if(m==null)continue;String lic=meta(m,"LicenseShortName"), lower=lic.toLowerCase(Locale.ROOT);if(!(lower.startsWith("cc by ")||lower.startsWith("cc by-sa ")||lower.startsWith("cc0")||lower.equals("public domain")))continue;String thumb=str(f,"thumburl"),original=str(f,"url"); if(!https(thumb))continue;if(!https(original))original=thumb;
            result.put(item("wc:"+a.optLong("pageid"),str(a,"title").replaceFirst("^File:",""),thumb,original,meta(m,"Artist"),lic,meta(m,"LicenseUrl"),str(f,"descriptionurl"),"Wikimedia Commons",f.optInt("width"),f.optInt("height")));
        }
        return new JSONObject().put("items",result).put("more",root.has("continue")).put("provider","commons");
    }
    private void result(String id,JSONObject value) {js("window.Prism.result("+JSONObject.quote(id)+","+value.toString()+")");}
    private void fail(String id,Exception e){JSONObject o=new JSONObject();try{o.put("error",e.getMessage()==null?"Request failed":e.getMessage());}catch(Exception ignored){}result(id,o);}
    private Bitmap bitmap(String original,String thumb) throws Exception {
        byte[] raw;try{raw=bytes(original,24*1024*1024,true);}catch(Exception e){if(original.equals(thumb))throw e;raw=bytes(thumb,12*1024*1024,true);}
        BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(raw,0,raw.length,o);if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Unsupported image format");int sample=1;while(o.outWidth/sample>4096||o.outHeight/sample>4096)sample*=2;o.inSampleSize=sample;o.inJustDecodeBounds=false;Bitmap b=BitmapFactory.decodeByteArray(raw,0,raw.length,o);if(b==null)throw new IOException("Unable to decode image");return b;
    }
    public class Bridge {
        @JavascriptInterface public void search(String id,String q,int page,String provider){io.execute(()->{try{if(q.length()>150||page<1||page>50)throw new IOException("Invalid search");JSONObject r;if("commons".equals(provider))r=commons(q,page);else if("openverse".equals(provider))r=openverse(q,page);else{try{r=openverse(q,page);if(r.getJSONArray("items").length()==0)r=commons(q,page);}catch(Exception e){r=commons(q,page);}}result(id,r);}catch(Exception e){fail(id,e);}});}
        @JavascriptInterface public void action(String id,String type,String payload){io.execute(()->{try{JSONObject a=new JSONObject(payload);String original=str(a,"url"),thumb=str(a,"thumb");Bitmap b=bitmap(original,thumb);try{
            if(type.equals("wallpaper")||type.equals("lock")){WallpaperManager wm=WallpaperManager.getInstance(MainActivity.this);if(!wm.isWallpaperSupported()||!wm.isSetWallpaperAllowed())throw new IOException("Wallpaper changes not allowed");wm.setBitmap(b,null,true,type.equals("lock")?WallpaperManager.FLAG_LOCK:WallpaperManager.FLAG_SYSTEM);}
            else if(type.equals("download")){ContentValues v=new ContentValues();v.put(MediaStore.Images.Media.DISPLAY_NAME,"Prism_"+System.currentTimeMillis()+".jpg");v.put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg");v.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/Prism");v.put(MediaStore.Images.Media.DESCRIPTION,str(a,"title")+" — "+str(a,"creator")+" — "+str(a,"license")+" — "+str(a,"source"));v.put(MediaStore.Images.Media.IS_PENDING,1);ContentResolver cr=getContentResolver();Uri u=cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,v);if(u==null)throw new IOException("Could not create image");try{try(OutputStream out=cr.openOutputStream(u)){if(out==null||!b.compress(Bitmap.CompressFormat.JPEG,94,out))throw new IOException("Unable to save image");}v.clear();v.put(MediaStore.Images.Media.IS_PENDING,0);cr.update(u,v,null,null);}catch(Exception e){cr.delete(u,null,null);throw e;}}
            else throw new IOException("Unknown action");
            }finally{b.recycle();}result(id,new JSONObject().put("ok",true));}catch(Exception e){fail(id,e);}});}
        @JavascriptInterface public void open(String url){if(https(url))runOnUiThread(()->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception ignored){}});}
        @JavascriptInterface public void share(String text){runOnUiThread(()->{Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,text);startActivity(Intent.createChooser(i,"Share image credit"));});}
        @JavascriptInterface public void close(){runOnUiThread(()->finish());}
    }
}
