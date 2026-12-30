package com.yui.reader;
import android.content.*;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

final class LibraryBackup {
 static void copy(InputStream in,OutputStream out,long max)throws IOException{byte[] b=new byte[65536];long total=0;int n;while((n=in.read(b))!=-1){total+=n;if(total>max)throw new IOException("Backup entry too large");out.write(b,0,n);}}
 static boolean valid(String n){return n.matches("[a-zA-Z0-9_-]+\\.(pdf|epub|txt)");}
 static void exportTo(Context c,Uri uri,JSONArray books)throws Exception{
  try(ZipOutputStream z=new ZipOutputStream(c.getContentResolver().openOutputStream(uri,"w"))){
   z.putNextEntry(new ZipEntry("library.json"));z.write(books.toString().getBytes("UTF-8"));z.closeEntry();
   for(int i=0;i<books.length();i++){String name=books.getJSONObject(i).getString("file");if(!valid(name))throw new IOException("Invalid book filename");z.putNextEntry(new ZipEntry("books/"+name));try(InputStream in=new FileInputStream(new File(c.getFilesDir(),name))){copy(in,z,Long.MAX_VALUE);}z.closeEntry();}
  }
 }
 // Restore merges a validated archive into new filenames. Existing books are not deleted.
 static JSONArray importFrom(Context c,Uri uri,JSONArray existing)throws Exception{
  File stage=new File(c.getCacheDir(),"restore-"+UUID.randomUUID());if(!stage.mkdir())throw new IOException("Cannot create restore directory");
  ArrayList<File> installed=new ArrayList<>();boolean success=false;
  try{
   String json=null;HashSet<String> found=new HashSet<>();long total=0;
   try(ZipInputStream z=new ZipInputStream(c.getContentResolver().openInputStream(uri))){
    ZipEntry e;while((e=z.getNextEntry())!=null){String name=e.getName();if(e.isDirectory())continue;
     if(name.equals("library.json")){if(json!=null)throw new IOException("Duplicate manifest");ByteArrayOutputStream b=new ByteArrayOutputStream();copy(z,b,16L*1024*1024);json=b.toString("UTF-8");}
     else if(name.startsWith("books/")&&valid(name.substring(6))){String f=name.substring(6);if(!found.add(f))throw new IOException("Duplicate file");File dest=new File(stage,f);try(OutputStream out=new FileOutputStream(dest)){copy(z,out,512L*1024*1024);}total+=dest.length();if(total>4L*1024*1024*1024)throw new IOException("Backup too large");}
     else throw new IOException("Unexpected archive entry");z.closeEntry();
    }
   }
   if(json==null)throw new IOException("No library manifest");
   JSONArray source=new JSONArray(json), result=new JSONArray(existing.toString());HashSet<String> used=new HashSet<>();
   for(int i=0;i<source.length();i++){JSONObject b=source.getJSONObject(i);String old=b.getString("file");if(!valid(old)||!found.contains(old)||!used.add(old))throw new IOException("Missing or invalid book");String type=b.getString("type");if(!old.endsWith("."+type)||!Arrays.asList("pdf","epub","txt").contains(type))throw new IOException("Invalid format");
    String name=UUID.randomUUID()+"."+type;File dest=new File(c.getFilesDir(),name);installed.add(dest);try(InputStream in=new FileInputStream(new File(stage,old));OutputStream out=new FileOutputStream(dest)){copy(in,out,Long.MAX_VALUE);}b.put("file",name);result.put(b);
   }
   success=true;return result;
  }finally{File[] files=stage.listFiles();if(files!=null)for(File f:files)f.delete();stage.delete();if(!success)for(File f:installed)f.delete();}
 }
}
