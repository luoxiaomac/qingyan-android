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

    static final class ShortClip extends IOException {}
    static final class RouteError extends IOException {}
    static class Clip {
        SpeechText.Pauses pauses;
        volatile boolean released, cancelled;
        boolean fromSpace,ready,cancelHint,offline;
        java.util.function.Consumer<byte[]> localFrames;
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
        // Access only on ink-mic. Only explicit pre-roll starts capture here.
        private AudioRecord prepared;
        void prepare(android.content.Context context,boolean preRoll) {
            if(cancelled) return;
            try {
                prepared=open(context.getSystemService(AudioManager.class),preRoll);
                // The platform PCM buffer holds the opening syllable until handoff.
                // No stream, upload, or intermediate file exists at this stage.
                if(preRoll && !cancelled && !released) prepared.startRecording();
            } catch(IOException | RuntimeException ignored) {
                discard(); // Retry on confirmed hold.
            }
        }
        void discard() {
            AudioRecord old=prepared;
            prepared=null;
            if(old!=null) close(old);
        }
        private static void close(AudioRecord record) {
            try {
                if(record.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING) record.stop();
            } catch(IllegalStateException ignored) {
                // Hardware may have gone away during capture.
            } finally { record.release(); }
        }
        private static AudioDeviceInfo preferredInput(AudioManager manager) {
            AudioDeviceInfo wired=null, builtin=null;
            for(AudioDeviceInfo d:manager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
                int t=d.getType();
                if(t==AudioDeviceInfo.TYPE_WIRED_HEADSET || t==AudioDeviceInfo.TYPE_USB_HEADSET
                        || t==AudioDeviceInfo.TYPE_USB_DEVICE) {
                    if(wired==null) wired=d;
                } else if(t==AudioDeviceInfo.TYPE_BUILTIN_MIC) {
                    if(builtin==null) builtin=d;
                }
            }
            // Prefer zero-latency wired/USB-C mic if plugged in; otherwise built-in phone mic.
            // Never pick Bluetooth SCO so car head units never switch into "In Call" mode
            // and TWS earbuds keep A2DP music intact without 1s HFP switch delay.
            return wired!=null ? wired : builtin;
        }
        private static AudioRecord createRecord(int source,int bufSize) {
            try {
                AudioRecord r=new AudioRecord(source,16000,AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,bufSize);
                if(r.getState()==AudioRecord.STATE_INITIALIZED) return r;
                r.release();
            } catch(RuntimeException ignored) {}
            return null;
        }
        private AudioRecord open(AudioManager manager,boolean preRoll) throws IOException {
            if(inCall(manager)) throw new IOException();
            int min=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0) throw new IOException();
            int bufSize=Math.max(min*2,preRoll?24000:8192);
            // Prefer VOICE_RECOGNITION (OEM dual-mic/beamforming HAL path, never triggers call mode);
            // fall back cleanly to MIC if a device rejects VOICE_RECOGNITION.
            AudioRecord record=createRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,bufSize);
            if(record==null) record=createRecord(MediaRecorder.AudioSource.MIC,bufSize);
            if(record==null) throw new IOException();
            try {
                AudioDeviceInfo mic=preferredInput(manager);
                if(mic!=null) record.setPreferredDevice(mic);
                return record;
            } catch(RuntimeException failure) {
                record.release();
                throw failure;
            }
        }
        // Gentle 75Hz 1st-order high-pass filter (16kHz PCM16) removes DC bias,
        // thumb handling thumps and car cabin rumble without touching speech (85Hz-8kHz).
        private float hpfPrevIn, hpfPrevOut;
        private void highPass(byte[] pcm,int len) {
            final float alpha=0.971f;
            float prevIn=hpfPrevIn, prevOut=hpfPrevOut;
            for(int i=0;i+1<len;i+=2) {
                int s=(short)((pcm[i+1]<<8)|(pcm[i]&255));
                float y=alpha*(prevOut+s-prevIn);
                prevIn=s;
                prevOut=y;
                int out=Math.round(y);
                if(out>32767) out=32767; else if(out<-32768) out=-32768;
                pcm[i]=(byte)(out&255);
                pcm[i+1]=(byte)((out>>8)&255);
            }
            hpfPrevIn=prevIn;
            hpfPrevOut=prevOut;
        }
        byte[] capture(android.content.Context context,java.util.function.IntConsumer meter,
                       java.util.function.IntConsumer countdown) throws IOException {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
            AudioManager manager=context.getSystemService(AudioManager.class);
            AudioRecord record=prepared;
            prepared=null;
            if(record==null) {
                if(cancelled || released) throw new ShortClip();
                record=open(manager,false);
            }
            // Gently duck background music/podcasts only during confirmed capture (never pre-roll).
            // USAGE_ASSISTANT + MAY_DUCK stays on media/assistant path and never triggers car call mode.
            AudioFocusRequest focus=null;
            try {
                if(cancelled || released) throw new ShortClip();
                if(inCall(manager)) throw new IOException();
                focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setOnAudioFocusChangeListener(change -> {})
                        .build();
                try { manager.requestAudioFocus(focus); } catch(RuntimeException ignored) { focus=null; }
                if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING) record.startRecording();
                AudioRecord active=record;
                return stream((block,limit)->{
                    int n=active.read(block,0,limit,AudioRecord.READ_NON_BLOCKING);
                    if(n==0)return 0;
                    AudioDeviceInfo route=active.getRoutedDevice();
                    // Android can report no route during startup. Keep those initial samples.
                    if(route!=null && route.getType()==AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
                        throw new RouteError();
                    if(n<0 || inCall(manager)) throw new IOException();
                    return n;
                },meter,countdown);
            } finally {
                if(focus!=null) {
                    try { manager.abandonAudioFocusRequest(focus); } catch(RuntimeException ignored) {}
                }
                close(record);
            }
        }

        interface Input { int read(byte[] block,int limit) throws IOException; }

        final byte[] stream(Input input,java.util.function.IntConsumer meter,
                            java.util.function.IntConsumer countdown) throws IOException {
            SpeechFrames bytes=new SpeechFrames();
            byte[] block=new byte[640];
            int nextMeter=320;
            int lastRemain=-1;
            long releaseTailEnd=0;
            long lastData=android.os.SystemClock.elapsedRealtime();
            while(!cancelled) {
                long now=android.os.SystemClock.elapsedRealtime();
                if(released) {
                    if(releaseTailEnd==0) {
                        // Tail padding prevents cutting off the final syllable when the thumb lifts early.
                        int tailMs=fromSpace ? 180 : 100;
                        releaseTailEnd=now+tailMs;
                    } else if(now>=releaseTailEnd) {
                        break;
                    }
                }
                // Signal readiness after 10 ms of PCM, even if the driver
                // returns partial blocks. SpeechFrames handles 40 ms framing.
                // Never wait for a stalled route to complete a blocking read on UP.
                int n=input.read(block,bytes.size()<320?320-bytes.size():block.length);
                if(n==0) {
                    if(now-lastData>1500) throw new IOException();
                    android.os.SystemClock.sleep(5);
                    continue;
                }
                lastData=now;
                if(offline) n=Math.min(n,OfflineStream.LIMIT-bytes.size());
                highPass(block,n);
                bytes.write(block,0,n);
                if(offline && !cancelled) bytes.drain(localFrames,false);
                if(live!=null && !cancelled) bytes.drain(live::feed,false);
                if(bytes.size()>=nextMeter && !released) {
                    nextMeter=bytes.size()+2560;
                    int peak=0;
                    for(int i=1;i<n;i+=2) peak=Math.max(peak,Math.abs((block[i]<<8)|(block[i-1]&255)));
                    meter.accept(peak);
                }
                if(!released && bytes.size()>=32000*50 && countdown!=null) {
                    int remain=Math.max(1,60-bytes.size()/32000);
                    if(remain!=lastRemain) { lastRemain=remain; countdown.accept(remain); }
                }
                if(bytes.size()>=32000*60) { released=true; break; }
            }
            if(cancelled || bytes.size()<3840) throw new ShortClip();
            if(offline) {
                if(SpaceHold.silent(bytes.toByteArray())) throw new ShortClip();
                bytes.drain(localFrames,true);
                return null; // Delivery is already ordered on the IME thread.
            }
            if(live!=null) bytes.drain(live::feed,true);
            return bytes.toByteArray();
        }
    }
}
