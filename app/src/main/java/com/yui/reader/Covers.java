package com.yui.reader;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.util.zip.*;
import javax.xml.parsers.*;
import org.w3c.dom.*;

final class Covers {
 static Bitmap load(File book,String type,File cache){
  Bitmap b=BitmapFactory.decodeFile(cache.getPath()); if(b!=null)return b;
  try {
   if(type.equals("pdf")) {
    try(PdfRenderer r=new PdfRenderer(ParcelFileDescriptor.open(book,ParcelFileDescriptor.MODE_READ_ONLY)); PdfRenderer.Page p=r.openPage(0)){
     int w=320,h=Math.max(1,Math.min(640,w*p.getHeight()/Math.max(1,p.getWidth())));
     b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);b.eraseColor(Color.WHITE);
     p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
    }
   } else if(type.equals("epub")){
    try(ZipFile z=new ZipFile(book)){
     Document c=parse(z,"META-INF/container.xml");String opf=((Element)c.getElementsByTagNameNS("*","rootfile").item(0)).getAttribute("full-path");
     Document d=parse(z,opf);String id="";NodeList meta=d.getElementsByTagNameNS("*","meta");
     for(int i=0;i<meta.getLength();i++){Element e=(Element)meta.item(i);if(e.getAttribute("name").equals("cover"))id=e.getAttribute("content");}
     NodeList items=d.getElementsByTagNameNS("*","item");String href="";
     for(int i=0;i<items.getLength();i++){Element e=(Element)items.item(i);if(e.getAttribute("properties").contains("cover-image")||(!id.isEmpty()&&e.getAttribute("id").equals(id))){href=e.getAttribute("href");break;}}
     if(href.isEmpty()){for(int i=0;i<items.getLength();i++){Element e=(Element)items.item(i);String h=e.getAttribute("href");if(e.getAttribute("media-type").startsWith("image/")&&h.toLowerCase(java.util.Locale.ROOT).contains("cover")){href=h;break;}}}
     if(!href.isEmpty()){String path=new java.net.URI(null,null,"/"+opf,null).resolve(href).normalize().getPath().substring(1);ZipEntry e=z.getEntry(path);
      if(e!=null){BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;try(InputStream in=z.getInputStream(e)){BitmapFactory.decodeStream(in,null,o);}o.inSampleSize=1;while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>1000)o.inSampleSize*=2;o.inJustDecodeBounds=false;try(InputStream in=z.getInputStream(e)){b=BitmapFactory.decodeStream(in,null,o);}}
     }
    }
   }
   if(b!=null){try(OutputStream out=new FileOutputStream(cache)){b.compress(Bitmap.CompressFormat.PNG,100,out);}}
  }catch(Exception ex){return null;}
  return b;
 }
 static Document parse(ZipFile z,String path)throws Exception{ZipEntry e=z.getEntry(path);if(e==null)throw new IOException("Missing "+path);try(InputStream in=z.getInputStream(e)){return SafeXml.parse(in);}}
}
