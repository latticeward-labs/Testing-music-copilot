// SPDX-License-Identifier: GPL-3.0-or-later
package com.latticeward.tinyasrprobe;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioRecord;
import android.media.AudioFormat;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.widget.*;
import android.view.Gravity;
import android.view.View;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.*;

public class MainActivity extends Activity {
    static { System.loadLibrary("tinyasrprobe"); }
    private static native long load(byte[] asr, byte[] vad);
    private static native long start(long model);
    private static native byte[] push(long session, short[] samples, int count);
    private static native byte[] finish(long session);
    private static native void freeSession(long session);
    private static native void freeModel(long model);
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private volatile boolean recording, destroyed;
    private long model;
    private Button mic;
    private TextView status, output;
    private final StringBuilder committed = new StringBuilder();
    private String partial = "";
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(24),dp(48),dp(24),dp(24));
        root.setBackgroundColor(0xfffafafa);
        TextView title = new TextView(this);
        title.setText("TinyASR • English");
        title.setTextSize(26); title.setTextColor(0xff151515);
        root.addView(title);
        status = new TextView(this);
        status.setText("Loading offline model…"); status.setTextSize(15);
        root.addView(status);
        mic = new Button(this); mic.setText("🎙 Start recording"); mic.setEnabled(false);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(64));
        bp.topMargin = dp(24); root.addView(mic,bp);
        output = new TextView(this); output.setTextSize(22); output.setTextColor(0xff151515);
        output.setTextIsSelectable(true); output.setPadding(0,dp(20),0,0);
        ScrollView scroll = new ScrollView(this); scroll.addView(output);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
        mic.setOnClickListener(v -> {
            if (recording) {
                recording = false; mic.setEnabled(false); status.setText("Finishing…");
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
            } else begin();
        });
        worker.execute(() -> {
            try {
                model = load(asset("en-ru-uk.tzf"), asset("silero_vad.onnx"));
                if (model == 0) throw new IOException("Model loading failed");
                ui(() -> {status.setText("Ready • English only • Offline"); mic.setEnabled(true);});
            } catch (Throwable e) { ui(() -> status.setText("Load error: " + e.getMessage())); }
        });
    }
    private byte[] asset(String name) throws IOException {
        try (InputStream in = getAssets().open(name); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[65536]; int n;
            while ((n = in.read(buf)) != -1) out.write(buf,0,n);
            return out.toByteArray();
        }
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grant) {
        super.onRequestPermissionsResult(req,p,grant);
        if (req == 1 && grant.length > 0 && grant[0] == PackageManager.PERMISSION_GRANTED && model != 0) begin();
        else if (req == 1) status.setText("Microphone permission denied");
    }
    private void ui(Runnable r) { runOnUiThread(() -> { if (!destroyed) r.run(); }); }
    private void begin() {
        if (recording || destroyed) return;
        recording = true; output.setText(""); mic.setText("■ Stop recording"); status.setText("Listening…");
        worker.execute(this::capture);
    }
    private void capture() {
        AudioRecord audio = null; long session = 0;
        committed.setLength(0); partial = "";
        String finalStatus = "Ready • English only • Offline";
        try {
            int min = AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(min <= 0) throw new IOException("16 kHz microphone unsupported");
            audio = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT,Math.max(min*4,16000*2*8));
            if(audio.getState()!=AudioRecord.STATE_INITIALIZED) throw new IOException("Microphone unavailable");
            session = start(model);
            if(session == 0) throw new IOException("ASR session unavailable");
            audio.startRecording();
            short[] pcm = new short[3200];
            while(recording && !destroyed) {
                int n = audio.read(pcm,0,pcm.length,AudioRecord.READ_BLOCKING);
                if(n < 0) throw new IOException("AudioRecord error " + n);
                if(n > 0) accept(push(session,pcm,n));
            }
            audio.stop();
            if(!destroyed) accept(finish(session));
        } catch(Throwable e) { finalStatus = "Error: " + e.getMessage(); }
        finally {
            recording=false;
            if(audio!=null) audio.release();
            if(session!=0) freeSession(session);
            String msg=finalStatus;
            ui(() -> { mic.setText("🎙 Start recording"); mic.setEnabled(true); status.setText(msg); });
        }
    }
    private static void appendWords(StringBuilder b, JSONArray words) throws JSONException {
        if(words == null) return;
        for(int i=0;i<words.length();i++) {
            JSONObject w=words.getJSONObject(i);
            String t=w.optString("text");
            if(t.isEmpty()) continue;
            if(b.length()>0 && !w.optBoolean("join") && !Character.isWhitespace(b.charAt(b.length()-1))) b.append(' ');
            b.append(t);
        }
    }
    private void accept(byte[] bytes) throws JSONException {
        if(bytes==null) return;
        JSONArray events=new JSONArray(new String(bytes,StandardCharsets.UTF_8));
        for(int i=0;i<events.length();i++) {
            JSONObject event=events.getJSONObject(i);
            switch(event.optString("type")) {
                case "commit": appendWords(committed,event.optJSONArray("words")); partial=""; break;
                case "replace": committed.setLength(0); appendWords(committed,event.optJSONArray("words")); partial=""; break;
                case "partial":
                    StringBuilder tmp=new StringBuilder();
                    appendWords(tmp,event.optJSONArray("open")); appendWords(tmp,event.optJSONArray("tail")); partial=tmp.toString(); break;
            }
        }
        String text=committed.toString()+(committed.length()>0&&!partial.isEmpty()?" ":"")+partial;
        ui(() -> output.setText(text));
    }
    @Override protected void onStop() { recording=false; super.onStop(); }
    @Override protected void onDestroy() {
        destroyed=true; recording=false;
        worker.execute(() -> { if(model!=0) {freeModel(model); model=0;} });
        worker.shutdown(); super.onDestroy();
    }
}
