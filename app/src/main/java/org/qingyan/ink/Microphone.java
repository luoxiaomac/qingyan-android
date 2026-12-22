// SPDX-License-Identifier: LicenseRef-MITNC-1.0
package org.qingyan.ink;

import android.app.Activity;
import android.media.*;
import android.os.Bundle;
import java.io.*;

public final class Microphone extends Activity {
    private android.app.AlertDialog notice;
    private boolean denied;
    private void showDenied() {
        denied=true;
        if(notice!=null) notice.dismiss();
        notice=new android.app.AlertDialog.Builder(this).setTitle("麦克风权限已关闭")
            .setMessage("要使用听写，请在应用权限中允许使用麦克风。")
            .setPositiveButton("打开设置",(d,w)->startActivity(new android.content.Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName()))))
            .setNegativeButton("取消",null)
            .setOnDismissListener(d->{ if(notice==d) notice=null; if(!isChangingConfigurations()) finish(); })
            .show();
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if(state==null) requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO},1);
        else if(state.getBoolean("denied")) showDenied();
    }
    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("denied",denied);
    }
    @Override protected void onDestroy() {
        if(notice!=null) { notice.dismiss(); notice=null; }
        super.onDestroy();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] grants) {
        super.onRequestPermissionsResult(code,names,grants);
        if(grants.length>0 && grants[0]!=0 && !shouldShowRequestPermissionRationale(android.Manifest.permission.RECORD_AUDIO)) {
            showDenied();
            return;
        }
        android.widget.Toast.makeText(this,grants.length>0 && grants[0]==0 ?
                "已授权，请重新长按说话" : "未授权录音",0).show();
        finish();
    }

    static final class RouteError extends IOException {}
    static final class Clip {
        SpeechText.Pauses pauses;
        volatile boolean released, cancelled;
        boolean fromSpace,ready,cancelHint;
        volatile LiveSpeech live;
        int language;
        final Dictation edits=new Dictation();
        void cancel() {
            cancelled=true;
            LiveSpeech stream=live;
            if(stream!=null) stream.abort();
        }
        private static boolean inCall(AudioManager manager) {
            int mode=manager.getMode();
            return mode==AudioManager.MODE_IN_CALL || mode==AudioManager.MODE_IN_COMMUNICATION;
        }
        byte[] capture(android.content.Context context,java.util.function.IntConsumer meter) throws IOException {
            if(cancelled || released) throw new IOException();
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            AudioManager manager=context.getSystemService(AudioManager.class);
            AudioDeviceInfo mic=null;
            for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_INPUTS))
                if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC) { mic=d; break; }
            if(inCall(manager)) throw new IOException();
            int channel=AudioFormat.CHANNEL_IN_MONO, format=AudioFormat.ENCODING_PCM_16BIT;
            int min=AudioRecord.getMinBufferSize(16000,channel,format);
            if(min<=0) throw new IOException();
            AudioRecord record=new AudioRecord(MediaRecorder.AudioSource.MIC,16000,channel,format,Math.max(min*2,8192));
            try {
                // A routing preference can be declined by USB or wired headsets.
                if(mic!=null) record.setPreferredDevice(mic);
                if(cancelled || released) throw new IOException();
                record.startRecording();
                SpeechFrames bytes=new SpeechFrames();
                byte[] block=new byte[640];
                int tick=0;
                while(!cancelled && !released) {
                    // Report readiness after 10 ms of real PCM. Two half reads keep
                    // the following 40 ms streaming frames aligned.
                    int n=record.read(block,0,tick<2?block.length/2:block.length);
                    AudioDeviceInfo route=record.getRoutedDevice();
                    // Android can report no route during startup. Keep those initial samples.
                    if(route!=null && route.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
                        throw new RouteError();
                    if(n<=0 || inCall(manager)) throw new IOException();
                    bytes.write(block,0,n);
                    if(live!=null && !cancelled) bytes.drain(live::feed,false);
                    if(tick++%4==0) {
                        int peak=0;
                        for(int i=1;i<n;i+=2) peak=Math.max(peak,Math.abs((block[i]<<8)|(block[i-1]&255)));
                        meter.accept(peak);
                    }
                    if(bytes.size()>=32000*60) released=true;
                }
                if(cancelled || bytes.size()<3840) throw new IOException();
                if(live!=null) bytes.drain(live::feed,true);
                return bytes.toByteArray();
            } finally {
                try {
                    if(record.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING) record.stop();
                } catch(IllegalStateException ignored) {
                    // Hardware may have gone away during capture.
                } finally { record.release(); }
            }
        }
    }
}
