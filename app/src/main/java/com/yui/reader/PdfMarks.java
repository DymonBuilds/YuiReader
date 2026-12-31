package com.yui.reader;
import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.*;
import java.io.IOException;

final class PdfMarks extends View {
 interface Tap {void tap(float fraction);}
 interface ReadHere {void read(int offset);}
 final Bitmap bitmap; final JSONObject book; final int page; final Runnable save; final Tap toggle; final ReadHere readHere; final Paint paint=new Paint(3);
 final ArrayList<Word> words=new ArrayList<>(); final GestureDetector gestures; float scale=1; int first=-1,last=-1; boolean selecting=false;
 int spokenStart=-1,spokenEnd=-1; void setSpoken(int a,int b){spokenStart=a;spokenEnd=b;invalidate();}
 static class Word {String text; RectF rect; int offset; Word(String t,RectF r,int o){text=t;rect=r;offset=o;}}
 PdfMarks(Activity a,Bitmap bm,JSONObject b,int p,Runnable save,Tap toggle,ReadHere readHere,PDDocument pdf){
  super(a);bitmap=bm;book=b;page=p;this.save=save;this.toggle=toggle;this.readHere=readHere;
  try{
   PDFTextStripper stripper=new PDFTextStripper(){
    int cursor=0;
    @Override protected void writePageStart()throws IOException{super.writePageStart();cursor+=getPageStart().length();}
    @Override protected void writeString(String text,List<TextPosition> positions)throws IOException{
     int local=0;for(TextPosition x:positions){String u=x.getUnicode();if(u==null||u.isEmpty())continue;int match=text.indexOf(u,local);if(match<0)match=local;local=Math.min(text.length(),match+u.length());if(u.trim().isEmpty())continue;
      float w=Math.max(1,x.getPageWidth()),h=Math.max(1,x.getPageHeight());
      float left=x.getXDirAdj()/w, bottom=x.getYDirAdj()/h;
      RectF rect=new RectF(left,Math.max(0,bottom-x.getHeightDir()/h),left+x.getWidthDirAdj()/w,Math.min(1,bottom+.003f));
      words.add(new Word(u,rect,cursor+match));
     }
     cursor+=text.length();super.writeString(text,positions);
    }
    @Override protected void writeWordSeparator()throws IOException{cursor+=getWordSeparator().length();super.writeWordSeparator();}
    @Override protected void writeLineSeparator()throws IOException{cursor+=getLineSeparator().length();super.writeLineSeparator();}
   };
   stripper.setStartPage(page+1);stripper.setEndPage(page+1);stripper.getText(pdf);
  }catch(Exception ignored){}
  gestures=new GestureDetector(a,new GestureDetector.SimpleOnGestureListener(){
   public boolean onDown(android.view.MotionEvent e){return true;}
   public boolean onSingleTapConfirmed(android.view.MotionEvent e){toggle.tap(e.getX()/Math.max(1,getWidth()));return true;}
   public void onLongPress(android.view.MotionEvent e){int idx=nearest(e.getX(),e.getY());if(idx<0){Toast.makeText(a,"No selectable PDF text here",Toast.LENGTH_SHORT).show();return;}first=last=idx;selecting=true;getParent().requestDisallowInterceptTouchEvent(true);invalidate();}
  });
 }
 @Override protected void onMeasure(int w,int h){int width=MeasureSpec.getSize(w);setMeasuredDimension(width,Math.max(1,Math.round((float)width*bitmap.getHeight()/bitmap.getWidth())));}
 RectF screen(RectF r){return new RectF(r.left*getWidth(),r.top*getHeight(),r.right*getWidth(),r.bottom*getHeight());}
 int nearest(float x,float y){int best=-1;float distance=Float.MAX_VALUE;for(int i=0;i<words.size();i++){RectF r=screen(words.get(i).rect);float dx=Math.max(0,Math.max(r.left-x,x-r.right)),dy=Math.max(0,Math.max(r.top-y,y-r.bottom));float d=dx*dx+dy*dy;if(d<distance){distance=d;best=i;}}return distance<Math.pow(getResources().getDisplayMetrics().density*32,2)?best:-1;}
 @Override protected void onDraw(Canvas c){super.onDraw(c);int mode=book.optInt("pdfColors",0);paint.setColor(Color.WHITE);if(mode==1)paint.setColorFilter(new ColorMatrixColorFilter(new float[]{-.85f,0,0,0,235,0,-.85f,0,0,0,235,0,0,-.85f,0,235,0,0,0,1,0}));else if(mode==2)paint.setColorFilter(new ColorMatrixColorFilter(new float[]{.393f,.769f,.189f,0,0,.349f,.686f,.168f,0,0,.272f,.534f,.131f,0,0,0,0,0,1,0}));c.drawBitmap(bitmap,null,new RectF(0,0,getWidth(),getHeight()),paint);paint.setColorFilter(null);JSONArray arr=book.optJSONArray("pdfMarks");if(arr!=null)for(int i=0;i<arr.length();i++){JSONObject m=arr.optJSONObject(i);if(m==null||m.optInt("page",-1)!=page)continue;paint.setColor(m.optInt("color",0x66ffcc00));JSONArray rs=m.optJSONArray("rects");if(rs!=null)for(int j=0;j<rs.length();j++){JSONArray q=rs.optJSONArray(j);if(q!=null&&q.length()==4)c.drawRect(screen(new RectF((float)q.optDouble(0),(float)q.optDouble(1),(float)q.optDouble(2),(float)q.optDouble(3))),paint);}}
 if(spokenStart>=0&&spokenEnd>spokenStart){paint.setColor(0x8864D8CF);for(Word w:words)if(w.offset<spokenEnd&&w.offset+w.text.length()>spokenStart)c.drawRect(screen(w.rect),paint);}
 if(first>=0&&last>=0){paint.setColor(0x8859a5ff);for(int i=Math.min(first,last);i<=Math.max(first,last);i++)c.drawRect(screen(words.get(i).rect),paint);}
 paint.setColor(Color.WHITE);}
 @Override public boolean onTouchEvent(MotionEvent e){if(selecting){if(e.getActionMasked()==MotionEvent.ACTION_MOVE){int i=nearest(e.getX(),e.getY());if(i>=0){last=i;invalidate();}return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){selecting=false;getParent().requestDisallowInterceptTouchEvent(false);menu();return true;}if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){selecting=false;first=last=-1;invalidate();return true;}}return gestures.onTouchEvent(e);}
 void menu(){int a=Math.min(first,last),b=Math.max(first,last);if(a<0)return;StringBuilder quote=new StringBuilder();JSONArray rects=new JSONArray();for(int i=a;i<=b;i++){Word w=words.get(i);quote.append(w.text);try{rects.put(new JSONArray().put((double)w.rect.left).put((double)w.rect.top).put((double)w.rect.right).put((double)w.rect.bottom));}catch(Exception ignored){}}
 Activity activity=(Activity)getContext();new AlertDialog.Builder(activity).setTitle("PDF selection").setItems(new String[]{"Highlight yellow","Highlight green","Highlight blue","Add note / pin","Read from here"},(d,w)->{if(w==4){readHere.read(words.get(a).offset);}else if(w==3){EditText input=new EditText(activity);input.setMinLines(3);new AlertDialog.Builder(activity).setTitle("Page "+(page+1)+" note").setView(input).setPositiveButton("Save",(x,y)->{try{JSONObject n=new JSONObject().put("page",page).put("quote",quote.toString()).put("text",input.getText().toString());JSONArray notes=book.optJSONArray("notes");if(notes==null){notes=new JSONArray();book.put("notes",notes);}notes.put(n);store(rects,quote.toString(),0x667e57c2);save.run();invalidate();}catch(Exception ignored){}}).setNegativeButton("Cancel",null).show();}else{store(rects,quote.toString(),new int[]{0x66ffcf33,0x6666cc77,0x6666aaff}[w]);save.run();invalidate();}}).setOnDismissListener(d->{first=last=-1;invalidate();}).show();}
 void store(JSONArray rects,String quote,int color){try{JSONArray marks=book.optJSONArray("pdfMarks");if(marks==null){marks=new JSONArray();book.put("pdfMarks",marks);}marks.put(new JSONObject().put("page",page).put("rects",rects).put("quote",quote).put("color",color));}catch(Exception ignored){}}
}
