package com.yui.reader

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import org.readium.navigator.media.tts.AndroidTtsNavigator
import org.readium.navigator.media.tts.AndroidTtsNavigatorFactory
import org.readium.navigator.media.tts.TtsNavigator
import org.readium.navigator.media.tts.android.AndroidTtsPreferences
import org.readium.r2.navigator.Decoration
import org.json.JSONArray
import kotlinx.coroutines.flow.collect
import org.json.JSONObject
import org.readium.r2.navigator.epub.*
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.*
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.DelicateReadiumApi
import org.readium.r2.shared.publication.*
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

@OptIn(ExperimentalReadiumApi::class, DelicateReadiumApi::class)
class EpubActivity : FragmentActivity() {
    private var publication: Publication? = null
    private var navigator: EpubNavigatorFragment? = null
    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var key: String
    private lateinit var status: TextView
    private var preferences = EpubPreferences()
    private var speech: AndroidTtsNavigator?=null
    private var speechJob:Job?=null
    private var playbackJob:Job?=null
    private var playButton:ImageButton?=null
    private var seek:SeekBar?=null
    private fun columns():ColumnCount=when(prefs.getString("layout","Auto")){"Single"->ColumnCount.ONE;"Double"->ColumnCount.TWO;else->if(resources.configuration.orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE)ColumnCount.TWO else ColumnCount.ONE}
    override fun onConfigurationChanged(config:android.content.res.Configuration){super.onConfigurationChanged(config);preferences=preferences.copy(columnCount=columns());navigator?.submitPreferences(preferences)}
    private val containerId = 0x710020
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    override fun onCreate(savedInstanceState: Bundle?) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFragment.createDummyFactory()
        super.onCreate(null)
        key = intent.getStringExtra("file") ?: ""
        if (!key.matches(Regex("[a-zA-Z0-9._-]+")) || key == "." || key == "..") { finish(); return }
        prefs = getSharedPreferences("epub_locations", MODE_PRIVATE)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(0xff142936.toInt()) }
        val heading=TextView(this).apply { text=intent.getStringExtra("title") ?: "EPUB";textSize=24f;setTextColor(0xff9be0cf.toInt());setPadding(dp(12),dp(8),dp(12),0);maxLines=1;ellipsize=android.text.TextUtils.TruncateAt.END };root.addView(heading)
        val bar = LinearLayout(this).apply{gravity=android.view.Gravity.CENTER_VERTICAL}
        fun icon(parent:LinearLayout,res:Int,label:String,primary:Boolean=false,action:()->Unit):ImageButton{
            val b=ImageButton(this).apply{setImageResource(res);contentDescription=label;setColorFilter(if(primary)0xff142936.toInt() else 0xff9be0cf.toInt());setPadding(dp(12),dp(12),dp(12),dp(12));background=android.graphics.drawable.GradientDrawable().apply{setColor(if(primary)0xff9be0cf.toInt() else android.graphics.Color.TRANSPARENT);cornerRadius=dp(24).toFloat()};setOnClickListener{action()}}
            parent.addView(b,LinearLayout.LayoutParams(dp(48),dp(48)));return b
        }
        icon(bar,android.R.drawable.ic_menu_revert,"Library"){finish()}
        bar.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
        icon(bar,android.R.drawable.ic_menu_agenda,"Contents"){contents()}
        icon(bar,android.R.drawable.ic_menu_save,"Bookmark"){navigator?.currentLocator?.value?.let{prefs.edit().putString(key+":bookmark",it.toJSON().toString()).apply();Toast.makeText(this,"Bookmark saved",Toast.LENGTH_SHORT).show()}}
        icon(bar,android.R.drawable.ic_menu_edit,"Notes"){annotationsDialog()}
        icon(bar,android.R.drawable.ic_menu_more,"More"){AlertDialog.Builder(this).setItems(arrayOf("Appearance","Contents","Go to bookmark","Text / voice")){_,i->when(i){0->appearance();1->contents();2->loadLocator(key+":bookmark")?.let{navigator?.go(it)};3->returnToText()}}.show()}
        root.addView(bar)
        val frame = FrameLayout(this).apply { id = containerId }
        root.addView(frame, LinearLayout.LayoutParams(-1,0,1f))
        status = TextView(this).apply { text = "Opening EPUB…"; setTextColor(0xff9be0cf.toInt()); gravity = android.view.Gravity.CENTER }
        root.addView(status)
        seek=SeekBar(this).apply{max=1000;setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(b:SeekBar,p:Int,u:Boolean){};override fun onStartTrackingTouch(b:SeekBar){};override fun onStopTrackingTouch(b:SeekBar){stopSpeech();lifecycleScope.launch{publication?.locateProgression(b.progress/1000.0)?.let{navigator?.go(it)}}}})};root.addView(seek)
        val nav=LinearLayout(this).apply{gravity=android.view.Gravity.CENTER}
        icon(nav,android.R.drawable.ic_media_previous,"Previous page"){navigator?.goBackward(false)}
        playButton=icon(nav,android.R.drawable.ic_media_play,"Play / pause",true){toggleSpeech()}
        icon(nav,android.R.drawable.ic_menu_close_clear_cancel,"Stop"){stopSpeech()}
        icon(nav,android.R.drawable.ic_media_next,"Next page"){navigator?.goForward(false)}
        root.addView(nav)
        setContentView(root)
        preferences = EpubPreferences(fontSize=prefs.getFloat("size",1f).toDouble(), pageMargins=prefs.getFloat("margins",1f).toDouble(), lineHeight=prefs.getFloat("line",1.5f).toDouble(), publisherStyles=prefs.getBoolean("publisher",true), columnCount=columns(), scroll=prefs.getBoolean("scroll",false), theme=if(prefs.getBoolean("dark",false)) Theme.DARK else Theme.LIGHT)
        lifecycleScope.launch {
            try {
                val http = DefaultHttpClient()
                val retriever = AssetRetriever(contentResolver,http)
                val asset = retriever.retrieve(File(filesDir,key)).getOrElse { error(it.message) }
                val pub = PublicationOpener(DefaultPublicationParser(this@EpubActivity,http,retriever,null)).open(asset,allowUserInteraction=false).getOrElse { error(it.message) }
                publication = pub
                try { val cover=pub.cover(); if(cover!=null){File(cacheDir,"cover-"+key+".png").outputStream().use{cover.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}} }catch(e:Exception){android.util.Log.w("YuiReader","Cover extraction failed",e)}
                if(isFinishing) return@launch
                val factory = EpubNavigatorFactory(pub)
                supportFragmentManager.fragmentFactory=factory.createFragmentFactory(initialLocator=loadLocator(key),initialPreferences=preferences,configuration=EpubNavigatorFragment.Configuration(selectionActionModeCallback=selectionCallback()))
                supportFragmentManager.beginTransaction().replace(containerId,EpubNavigatorFragment::class.java,Bundle()).commitNow()
                val n=supportFragmentManager.findFragmentById(containerId) as EpubNavigatorFragment
                navigator=n
                applyAnnotations()
                n.addInputListener(object:InputListener { override fun onTap(event:TapEvent):Boolean { val width=n.view?.width ?: 0; if(width<=0)return false; val x=event.point.x/width; if(x<0.28f)n.goBackward(false) else if(x>0.72f)n.goForward(false) else {val visible=bar.visibility!=View.VISIBLE;bar.visibility=if(visible)View.VISIBLE else View.GONE;nav.visibility=bar.visibility;status.visibility=bar.visibility;heading.visibility=bar.visibility;seek?.visibility=bar.visibility};return true } })
                n.currentLocator.collect { loc ->
                    prefs.edit().putString(key,loc.toJSON().toString()).apply()
                    val progress=loc.locations.totalProgression
                    if(progress!=null)seek?.progress=(progress*1000).toInt()
                    status.text=(loc.title ?: "Reading") + (progress?.let { " · ${(it*100).toInt()}%" } ?: "")
                    if(progress!=null) prefs.edit().putFloat(key+":progress",progress.toFloat()).putString(key+":chapter",loc.title ?: "Reading").apply()
                }
            } catch(e: kotlinx.coroutines.CancellationException){throw e}
            catch(e: Exception){status.text="Cannot open formatted EPUB";AlertDialog.Builder(this@EpubActivity).setMessage(e.message ?: "EPUB error").setPositiveButton("Text mode"){_,_->returnToText()}.setNegativeButton("Library"){_,_->finish()}.show()}
        }
    }
    private fun returnToText(){stopSpeech();val loc=navigator?.currentLocator?.value;setResult(RESULT_OK,Intent().putExtra("file",key).putExtra("href",loc?.href?.toString() ?: "").putExtra("resourceProgress",loc?.locations?.progression ?: 0.0));finish()}
    private fun loadLocator(k:String):Locator?=try{prefs.getString(k,null)?.let{Locator.fromJSON(JSONObject(it))}}catch(e:Exception){null}
    private fun contents(){
        val pub=publication ?: return
        val entries=mutableListOf<Pair<String,Link>>()
        fun append(links:List<Link>,depth:Int){links.forEach{entries.add(("  ".repeat(depth)+(it.title ?: it.href.toString())) to it);append(it.children,depth+1)}}
        append(pub.tableOfContents.ifEmpty{pub.readingOrder},0)
        AlertDialog.Builder(this).setTitle("Contents").setItems(entries.map{it.first}.toTypedArray()){_,i->pub.locatorFromLink(entries[i].second)?.let{navigator?.go(it)}}.show()
    }
    private fun appearance(){
        val choices=arrayOf("Font size +","Font size −","Wider margins","Narrower margins","More line spacing","Less line spacing","Toggle publisher styles","Page layout","Toggle vertical scroll","Toggle dark pages")
        AlertDialog.Builder(this).setTitle("EPUB appearance").setItems(choices){_,i->
            preferences=when(i){
                0->preferences.copy(fontSize=((preferences.fontSize?:1.0)+0.1).coerceAtMost(3.0),publisherStyles=false)
                1->preferences.copy(fontSize=((preferences.fontSize?:1.0)-0.1).coerceAtLeast(0.5),publisherStyles=false)
                2->preferences.copy(pageMargins=((preferences.pageMargins?:1.0)+0.2).coerceAtMost(3.0),publisherStyles=false)
                3->preferences.copy(pageMargins=((preferences.pageMargins?:1.0)-0.2).coerceAtLeast(0.2),publisherStyles=false)
                4->preferences.copy(lineHeight=((preferences.lineHeight?:1.5)+0.1).coerceAtMost(2.5),publisherStyles=false)
                5->preferences.copy(lineHeight=((preferences.lineHeight?:1.5)-0.1).coerceAtLeast(1.0),publisherStyles=false)
                6->preferences.copy(publisherStyles=preferences.publisherStyles!=true)
                7->{layoutDialog();preferences}
                8->preferences.copy(scroll=preferences.scroll!=true)
                else->preferences.copy(theme=if(preferences.theme==Theme.DARK) Theme.LIGHT else Theme.DARK)
            }
            navigator?.submitPreferences(preferences)
            prefs.edit().putFloat("size",(preferences.fontSize?:1.0).toFloat()).putFloat("margins",(preferences.pageMargins?:1.0).toFloat()).putFloat("line",(preferences.lineHeight?:1.5).toFloat()).putBoolean("publisher",preferences.publisherStyles==true).putBoolean("two",preferences.columnCount==ColumnCount.TWO).putBoolean("scroll",preferences.scroll==true).putBoolean("dark",preferences.theme==Theme.DARK).apply()
        }.show()
    }
    private fun layoutDialog(){val modes=arrayOf("Auto","Single","Double");AlertDialog.Builder(this).setTitle("Page layout").setItems(modes){_,i->prefs.edit().putString("layout",modes[i]).apply();preferences=preferences.copy(columnCount=columns(),scroll=false);navigator?.submitPreferences(preferences)}.show()}
    private fun toggleSpeech(){
        val existing=speech
        if(existing!=null){if(existing.playback.value.playWhenReady)existing.pause() else existing.play();return}
        if(speechJob?.isActive==true)return
        val pub=publication ?: return
        val visual=navigator ?: return
        speechJob=lifecycleScope.launch{
            try{
                val factory=AndroidTtsNavigatorFactory(application,pub) ?: error("No readable text")
                val settings=getSharedPreferences("MainActivity",MODE_PRIVATE)
                val t=factory.createNavigator(object:TtsNavigator.Listener{override fun onStopRequested(){runOnUiThread{stopSpeech()}}},initialLocator=visual.firstVisibleElementLocator(),initialPreferences=AndroidTtsPreferences(speed=settings.getFloat("speed",1f).toDouble(),pitch=settings.getFloat("pitch",1f).toDouble())).getOrElse{error(it.message)}
                speech=t
                playbackJob=lifecycleScope.launch{t.playback.collect{p->playButton?.setImageResource(if(p.playWhenReady)android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play);if(p.state is TtsNavigator.State.Ended || p.state is TtsNavigator.State.Failure){stopSpeech()}}}
                t.play()
                var previous:Locator?=null
                t.location.collect{location->
                    val sentence=location.utteranceLocator
                    if(previous!=sentence){previous=sentence;visual.go(sentence,false)}
                    visual.applyDecorations(listOf(Decoration("spoken",location.tokenLocator ?: sentence,Decoration.Style.Highlight(0xff64d8cf.toInt()))),"speech")
                }
            }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){stopSpeech();Toast.makeText(this@EpubActivity,e.message ?: "Speech unavailable",Toast.LENGTH_LONG).show()}
        }
    }
    private fun stopSpeech(){speechJob?.cancel();speechJob=null;playbackJob?.cancel();playbackJob=null;speech?.close();speech=null;playButton?.setImageResource(android.R.drawable.ic_media_play);lifecycleScope.launch{navigator?.applyDecorations(emptyList(),"speech")}}
    private fun marks():JSONArray=try{JSONArray(prefs.getString(key+":marks","[]"))}catch(e:Exception){JSONArray()}
    private fun applyAnnotations(){lifecycleScope.launch{val arr=marks();val list=mutableListOf<Decoration>();for(i in 0 until arr.length()){val item=arr.optJSONObject(i) ?: continue;val loc=Locator.fromJSON(item.optJSONObject("locator")) ?: continue;list.add(Decoration(item.optString("id"),loc,Decoration.Style.Highlight(item.optInt("color",0xffffd54f.toInt()))))};navigator?.applyDecorations(list,"annotations")}}
    private fun addMark(loc:Locator,note:String){val arr=marks();arr.put(JSONObject().put("id",java.util.UUID.randomUUID().toString()).put("locator",loc.toJSON()).put("note",note).put("color",if(note.isEmpty())0xffffd54f.toInt() else 0xffab91ed.toInt()));prefs.edit().putString(key+":marks",arr.toString()).apply();navigator?.clearSelection();applyAnnotations()}
    private fun selectionCallback()=object:android.view.ActionMode.Callback{
        override fun onCreateActionMode(mode:android.view.ActionMode,menu:android.view.Menu):Boolean{menu.add(0,100,0,"Highlight");menu.add(0,101,1,"Note");return true}
        override fun onPrepareActionMode(mode:android.view.ActionMode,menu:android.view.Menu)=false
        override fun onActionItemClicked(mode:android.view.ActionMode,item:android.view.MenuItem):Boolean{
            if(item.itemId!=100&&item.itemId!=101)return false
            lifecycleScope.launch{val loc=navigator?.currentSelection()?.locator ?: return@launch;mode.finish();if(item.itemId==100)addMark(loc,"") else {val input=EditText(this@EpubActivity);AlertDialog.Builder(this@EpubActivity).setTitle("Note").setView(input).setPositiveButton("Save"){_,_->addMark(loc,input.text.toString())}.setNegativeButton("Cancel",null).show()}};return true}
        override fun onDestroyActionMode(mode:android.view.ActionMode){}
    }
    private fun annotationsDialog(){val arr=marks();val names=(0 until arr.length()).map{val item=arr.getJSONObject(it);val loc=Locator.fromJSON(item.optJSONObject("locator"));(item.optString("note").ifEmpty{loc?.text?.highlight ?: "Highlight"})};AlertDialog.Builder(this).setTitle("Highlights and notes").setItems(names.toTypedArray()){_,i->val item=arr.getJSONObject(i);AlertDialog.Builder(this).setMessage(names[i]).setPositiveButton("Go to"){_,_->Locator.fromJSON(item.optJSONObject("locator"))?.let{navigator?.go(it)}}.setNeutralButton("Remove"){_,_->arr.remove(i);prefs.edit().putString(key+":marks",arr.toString()).apply();applyAnnotations()}.setNegativeButton("Close",null).show()}.setNegativeButton("Close",null).show()}
    override fun onDestroy(){speechJob?.cancel();playbackJob?.cancel();speech?.close();super.onDestroy();publication?.close()}

}
