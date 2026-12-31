package com.yui.reader;
import android.app.*;
import android.content.*;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.media.MediaMetadata;
import android.os.IBinder;
import android.os.Build;

public final class PlaybackNotice extends Service {
 static final String CHANNEL="yui_read_aloud", UPDATE="com.yui.reader.UPDATE", TOGGLE="com.yui.reader.TOGGLE", STOP="com.yui.reader.STOP";
 static final int ID=716;
 interface Controls{void toggle();void stop();}
 static Controls controls;
 static boolean running=false;
 MediaSession session; android.media.AudioManager audio; android.media.AudioFocusRequest focus; boolean focused=false;
 String title="Yui Reader"; boolean playing=true;
 @Override public void onCreate(){super.onCreate();NotificationManager nm=getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Reading aloud",NotificationManager.IMPORTANCE_LOW));audio=getSystemService(android.media.AudioManager.class);focus=new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build()).setOnAudioFocusChangeListener(change->{if(change<0&&playing&&controls!=null)controls.toggle();}).build();session=new MediaSession(this,"Yui Reader");Intent media=new Intent(this,PlaybackNotice.class).setAction(Intent.ACTION_MEDIA_BUTTON);session.setMediaButtonReceiver(PendingIntent.getService(this,17,media,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_MUTABLE));session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS|MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);session.setPlaybackToLocal(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());session.setCallback(new MediaSession.Callback(){@Override public boolean onMediaButtonEvent(Intent intent){android.view.KeyEvent e=intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT);if(e!=null&&(e.getKeyCode()==android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||e.getKeyCode()==android.view.KeyEvent.KEYCODE_HEADSETHOOK)){if(e.getAction()==android.view.KeyEvent.ACTION_DOWN&&e.getRepeatCount()==0&&controls!=null)controls.toggle();return true;}return super.onMediaButtonEvent(intent);}@Override public void onPlay(){if(!playing&&controls!=null)controls.toggle();}@Override public void onPause(){if(playing&&controls!=null)controls.toggle();}@Override public void onStop(){if(controls!=null)controls.stop();else stopSelf();}});session.setActive(true);}
 PendingIntent action(String a,int n){return PendingIntent.getService(this,n,new Intent(this,PlaybackNotice.class).setAction(a),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 @Override public int onStartCommand(Intent in,int flags,int startId){
  if(in==null||controls==null){stopSelf();return START_NOT_STICKY;}
  if(Intent.ACTION_MEDIA_BUTTON.equals(in.getAction())){android.view.KeyEvent key=in.getParcelableExtra(Intent.EXTRA_KEY_EVENT);if(key!=null&&key.getAction()==android.view.KeyEvent.ACTION_DOWN&&key.getRepeatCount()==0){int code=key.getKeyCode();if(code==android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE||code==android.view.KeyEvent.KEYCODE_HEADSETHOOK||(code==android.view.KeyEvent.KEYCODE_MEDIA_PLAY&&!playing)||(code==android.view.KeyEvent.KEYCODE_MEDIA_PAUSE&&playing))controls.toggle();else if(code==android.view.KeyEvent.KEYCODE_MEDIA_STOP)controls.stop();}return START_NOT_STICKY;}
  if(TOGGLE.equals(in.getAction())){controls.toggle();return START_NOT_STICKY;}
  if(STOP.equals(in.getAction())){controls.stop();return START_NOT_STICKY;}
  title=in.getStringExtra("title");if(title==null)title="Yui Reader";playing=in.getBooleanExtra("playing",true);
  session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE,title).putString(MediaMetadata.METADATA_KEY_ARTIST,"Yui Reader").build());
  session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY|PlaybackState.ACTION_PAUSE|PlaybackState.ACTION_PLAY_PAUSE|PlaybackState.ACTION_STOP).setState(playing?PlaybackState.STATE_PLAYING:PlaybackState.STATE_PAUSED,PlaybackState.PLAYBACK_POSITION_UNKNOWN,playing?1f:0f).build());
  PendingIntent open=PendingIntent.getActivity(this,7,new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  Notification n=new Notification.Builder(this,CHANNEL).setContentTitle(title).setContentText(playing?"Reading aloud":"Paused").setSmallIcon(android.R.drawable.ic_media_play).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(playing).addAction(new Notification.Action.Builder(playing?android.R.drawable.ic_media_pause:android.R.drawable.ic_media_play,playing?"Pause":"Play",action(TOGGLE,8)).build()).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Stop",action(STOP,9)).build()).setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0,1)).build();
  startForeground(ID,n);running=true;if(playing&&!focused){focused=audio.requestAudioFocus(focus)==android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED;}return START_NOT_STICKY;
 }
 @Override public IBinder onBind(Intent i){return null;}
 @Override public void onDestroy(){running=false;if(focused&&audio!=null){audio.abandonAudioFocusRequest(focus);focused=false;}if(session!=null){session.setActive(false);session.release();}stopForeground(true);super.onDestroy();}
}
