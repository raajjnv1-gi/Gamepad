package com.raajjnv1.gamepad;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    static final String LOG = "/data/local/tmp/gp.log";
    static final String PID = "/data/local/tmp/gp.pid";
    SharedPreferences sp;
    TextView status, logv;
    SeekBar sSens, sDz, sSm;
    Spinner spTrig, spMove, spId;
    CheckBox cbInv;
    Handler ui = new Handler(Looper.getMainLooper());

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("gp", MODE_PRIVATE);
        ScrollView sv = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(p, p, p, p);
        sv.addView(root);
        setContentView(sv);

        TextView title = tv("Gamepad Bridge");
        title.setTextSize(24);
        root.addView(title);
        status = tv("");
        root.addView(status);

        root.addView(btn("1. Check / allow Shizuku", new View.OnClickListener() { public void onClick(View v) { check(true); } }));
        root.addView(btn("Open Shizuku app", new View.OnClickListener() { public void onClick(View v) {
            Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i != null) startActivity(i); else status.setText("Shizuku is not installed. Install it first.");
        } }));
        root.addView(btn("2. START gamepad", new View.OnClickListener() { public void onClick(View v) { start(); } }));
        root.addView(btn("STOP gamepad", new View.OnClickListener() { public void onClick(View v) {
            run("[ -f " + PID + " ] && kill $(cat " + PID + ") && echo Stopped || echo 'Not running'"); } }));
        root.addView(btn("Refresh log", new View.OnClickListener() { public void onClick(View v) { run("cat " + LOG); } }));

        root.addView(tv("\nSettings (saved automatically)"));
        sSens = seek(root, "Look sensitivity", 60, sp.getInt("sens", 12), 200.0, "sens");
        sDz = seek(root, "Stick deadzone boost", 50, sp.getInt("dz", 12), 100.0, "dz");
        sSm = seek(root, "Look smoothing", 90, sp.getInt("sm", 50), 100.0, "sm");

        root.addView(tv("Shoot/Aim mode (try the others if the game ignores L2/R2)"));
        spTrig = spin(root, new String[]{"Both (default)", "Analog axis only", "Button only"}, "trig");
        root.addView(tv("WASD acts as"));
        spMove = spin(root, new String[]{"Left stick (gameplay)", "D-pad (menus)"}, "move");
        root.addView(tv("Controller identity (try the other one if the game ignores it)"));
        spId = spin(root, new String[]{"Copy CX dongle identity", "Generic VirtualPad"}, "id");
        cbInv = new CheckBox(this);
        cbInv.setText("Invert vertical look");
        cbInv.setChecked(sp.getBoolean("inv", false));
        cbInv.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton c, boolean v) { sp.edit().putBoolean("inv", v).apply(); } });
        root.addView(cbInv);

        root.addView(tv("\nLog"));
        logv = tv("");
        logv.setTextIsSelectable(true);
        root.addView(logv);
        check(false);
    }

    @Override protected void onResume() { super.onResume(); if (status != null) check(false); }

    TextView tv(String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(15); return t; }

    Button btn(String s, View.OnClickListener l) { Button b = new Button(this); b.setText(s); b.setOnClickListener(l); return b; }

    SeekBar seek(LinearLayout root, final String name, int max, int val, final double div, final String key) {
        final TextView t = tv(name + ": " + (val / div));
        root.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max);
        s.setProgress(val);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int v, boolean u) {
                t.setText(name + ": " + (v / div));
                sp.edit().putInt(key, v).apply();
            }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        root.addView(s);
        return s;
    }

    Spinner spin(LinearLayout root, String[] items, final String key) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(sp.getInt(key, 0));
        s.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            public void onItemSelected(android.widget.AdapterView<?> a, View v, int pos, long id) { sp.edit().putInt(key, pos).apply(); }
            public void onNothingSelected(android.widget.AdapterView<?> a) { }
        });
        root.addView(s);
        return s;
    }

    boolean running() { try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; } }

    boolean allowed() {
        try { return Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; } catch (Throwable t) { return false; }
    }

    void check(boolean ask) {
        if (!running()) {
            status.setText("Shizuku is NOT running. Open Shizuku, tap 'Start via Wireless debugging', then come back.");
            return;
        }
        if (!allowed()) {
            status.setText("Shizuku is running. Permission needed.");
            if (ask) { try { Shizuku.requestPermission(1); } catch (Throwable t) { status.setText("Error: " + t); } }
            return;
        }
        status.setText("Ready. Plug in your dongle, then tap START.");
    }

    String args() {
        String[] trig = {"both", "axis", "button"};
        return "sens=" + (sSens.getProgress() / 200.0)
            + " dz=" + (sDz.getProgress() / 100.0)
            + " smooth=" + (sSm.getProgress() / 100.0)
            + " trig=" + trig[spTrig.getSelectedItemPosition()]
            + " move=" + (spMove.getSelectedItemPosition() == 1 ? "dpad" : "stick")
            + " invy=" + (cbInv.isChecked() ? 1 : 0) + " id=" + (spId.getSelectedItemPosition() == 1 ? "generic" : "clone");
    }

    void start() {
        if (!running() || !allowed()) { check(true); return; }
        String apk = getApplicationInfo().sourceDir;
        String cmd = "[ -f " + PID + " ] && kill $(cat " + PID + ") 2>/dev/null; sleep 1; "
            + "CLASSPATH='" + apk + "' nohup app_process /system/bin Gp " + args()
            + " >" + LOG + " 2>&1 </dev/null & echo $! >" + PID + "; sleep 2; cat " + LOG;
        run(cmd);
    }

    void run(final String cmd) {
        logv.setText("Working...");
        new Thread(new Runnable() { public void run() {
            String res;
            try {
                Method m = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
                m.setAccessible(true);
                Process pr = (Process) m.invoke(null, new Object[]{new String[]{"sh", "-c", "exec 2>&1; " + cmd}, null, null});
                StringBuilder sb = new StringBuilder();
                BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()));
                String l;
                while ((l = r.readLine()) != null) sb.append(l).append('\n');
                pr.waitFor();
                res = sb.length() == 0 ? "(no output)" : sb.toString();
            } catch (Throwable e) {
                res = "Error: " + e + (e.getCause() != null ? " / " + e.getCause() : "");
            }
            final String out = res;
            ui.post(new Runnable() { public void run() { logv.setText(out); } });
        } }).start();
    }
}
