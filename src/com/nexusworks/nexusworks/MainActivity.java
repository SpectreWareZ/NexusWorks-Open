package com.nexusworks.nexusworks;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

/** Minimal shell: the whole UI is built in code so the APK needs no XML resources. */
public final class MainActivity extends Activity {
    private QuadSurface gl;
    private Engine engine;
    private TextView status;
    private final Handler handler = new Handler();
    private int lastMessageSerial = -1;
    private long lastMessageAt = 0L;

    private static final String[] PRIMITIVES = {"Cube", "Sphere", "Cylinder", "Cone", "Wedge", "Torus", "Plane", "Pyramid"};
    private static final int[] PRIMITIVE_TYPES = {Mesh.CUBE, Mesh.SPHERE, Mesh.CYLINDER, Mesh.CONE, Mesh.WEDGE, Mesh.TORUS, Mesh.PLANE, Mesh.PYRAMID};
    private static final String[] BUILDS = {"House", "Tree", "Car", "Person", "Table", "Castle", "Skyscraper", "Road", "Rocket"};
    private static final String[] COLOR_NAMES = {"Red", "Orange", "Yellow", "Green", "Cyan", "Blue", "Purple", "Pink", "White", "Grey", "Black", "Brown"};
    private static final int[] COLORS = {0xd32f2f, 0xf57c00, 0xfbc02d, 0x388e3c, 0x0097a7, 0x1976d2, 0x7b1fa2, 0xd81b60,
            0xf5f5f5, 0x9e9e9e, 0x212121, 0x6d4c41};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);

        gl = new QuadSurface(this);
        engine = gl.engine;
        root.addView(gl, new FrameLayout.LayoutParams(-1, -1));

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(13);
        status.setPadding(18, 10, 18, 10);
        status.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(-2, -2);
        slp.gravity = Gravity.TOP | Gravity.START;
        slp.setMargins(12, 12, 12, 0);
        root.addView(status, slp);

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0xCC101216);

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.addView(button("Camera", new Runnable() { public void run() { engine.mode = Engine.MODE_CAMERA; } }));
        modes.addView(button("Move", new Runnable() { public void run() { engine.mode = Engine.MODE_MOVE; } }));
        modes.addView(button("Rotate", new Runnable() { public void run() { engine.mode = Engine.MODE_ROTATE; } }));
        modes.addView(button("Scale", new Runnable() { public void run() { engine.mode = Engine.MODE_SCALE; } }));
        bottom.addView(modes);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.addView(button("+ Add", new Runnable() { public void run() { showAdd(); } }));
        tools.addView(button("Build", new Runnable() { public void run() { showBuild(); } }));
        tools.addView(button("Colour", new Runnable() { public void run() { showColor(); } }));
        tools.addView(button("Physics", new Runnable() { public void run() { togglePhysics(); } }));
        tools.addView(button("Duplicate", new Runnable() { public void run() { engine.duplicateSelected(); } }));
        tools.addView(button("Delete", new Runnable() { public void run() { engine.deleteSelected(); } }));
        tools.addView(button("Undo", new Runnable() { public void run() { engine.undo(); } }));
        tools.addView(button("Redo", new Runnable() { public void run() { engine.redo(); } }));
        tools.addView(button("New", new Runnable() { public void run() { confirmNew(); } }));
        tools.addView(button("Demo", new Runnable() { public void run() { engine.demo(); } }));
        tools.addView(button("Save", new Runnable() { public void run() { engine.saveScene(); } }));
        tools.addView(button("Load", new Runnable() { public void run() { engine.loadScene(); } }));
        tools.addView(button("Export OBJ", new Runnable() { public void run() { engine.exportObj(); } }));
        tools.addView(button("Play", new Runnable() { public void run() { togglePlay(); } }));
        scroll.addView(tools);
        bottom.addView(scroll);

        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(-1, -2);
        blp.gravity = Gravity.BOTTOM;
        root.addView(bottom, blp);

        setContentView(root);
        engine.demo();
        handler.post(updateStatus);
    }

    private final Runnable updateStatus = new Runnable() {
        @Override
        public void run() {
            String modeName = engine.mode == Engine.MODE_CAMERA ? "Camera"
                    : engine.mode == Engine.MODE_MOVE ? "Move"
                    : engine.mode == Engine.MODE_ROTATE ? "Rotate" : "Scale";
            String sel = engine.selected == null ? "none" : engine.selected.name;
            if (engine.messageSerial != lastMessageSerial) {
                lastMessageSerial = engine.messageSerial;
                lastMessageAt = System.currentTimeMillis();
            }
            String msg = "";
            if (lastMessageAt > 0 && System.currentTimeMillis() - lastMessageAt < 4000) msg = "  |  " + engine.message;
            String text = String.format(Locale.US, "Mode: %s   Selected: %s   Objects: %d%s",
                    modeName, sel, engine.objects.size(), msg);
            status.setText(text);
            handler.postDelayed(this, 250);
        }
    };

    private Button button(String text, final Runnable action) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setPadding(18, 2, 18, 2);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setBackgroundColor(0xFF1e2330);
        b.setTextColor(0xFFdbe3ef);
        b.setOnClickListener(new Button.OnClickListener() {
            public void onClick(android.view.View v) { action.run(); }
        });
        return b;
    }

    private void showAdd() {
        new AlertDialog.Builder(this).setTitle("Add shape")
                .setItems(PRIMITIVES, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { engine.addPrimitive(PRIMITIVE_TYPES[which]); }
                })
                .show();
    }

    private void showBuild() {
        new AlertDialog.Builder(this).setTitle("Build")
                .setItems(BUILDS, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { engine.addPrefab(BUILDS[which]); }
                })
                .show();
    }

    private void showColor() {
        new AlertDialog.Builder(this).setTitle("Colour")
                .setItems(COLOR_NAMES, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) { engine.setColor(COLORS[which]); }
                })
                .show();
    }

    private void togglePhysics() {
        if (engine.selected == null) {
            engine.pushMessage("Select an object first");
            return;
        }
        engine.setPhysics(!engine.selected.physics);
    }

    private void togglePlay() {
        engine.setPlaying(!engine.playing);
    }

    private void confirmNew() {
        new AlertDialog.Builder(this).setTitle("New scene?")
                .setMessage("Unsaved changes will be lost.")
                .setPositiveButton("New", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { engine.newScene(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onPause() {
        super.onPause();
        gl.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        gl.onResume();
    }
}
