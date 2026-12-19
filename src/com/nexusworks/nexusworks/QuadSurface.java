package com.nexusworks.nexusworks;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.view.MotionEvent;

/** GL view + touch handling: camera orbit/pinch/pan, edit modes, tap-to-select. */
public final class QuadSurface extends GLSurfaceView {
    public final Engine engine;
    private final SceneRenderer renderer;

    private float lastX, lastY, downX, downY;
    private float lastPinch = 0f, lastMidX = 0f, lastMidY = 0f;
    private boolean moved = false;
    private boolean multiWasActive = false;
    private int activeMode = Engine.MODE_CAMERA;

    public QuadSurface(Context context) {
        super(context);
        engine = new Engine(context);
        renderer = new SceneRenderer(engine);
        setEGLContextClientVersion(2);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getX();
                lastY = e.getY();
                downX = lastX;
                downY = lastY;
                moved = false;
                multiWasActive = false;
                activeMode = engine.mode;
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() >= 2) {
                    multiWasActive = true;
                    moved = true;
                    lastPinch = pinch(e);
                    lastMidX = (e.getX(0) + e.getX(1)) / 2f;
                    lastMidY = (e.getY(0) + e.getY(1)) / 2f;
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (e.getPointerCount() >= 2) {
                    float p = pinch(e);
                    float mx = (e.getX(0) + e.getX(1)) / 2f;
                    float my = (e.getY(0) + e.getY(1)) / 2f;
                    if (lastPinch > 0f) {
                        float ratio = p / lastPinch;
                        if (activeMode == Engine.MODE_SCALE && engine.selected != null) {
                            float f = 1f + (p - lastPinch) * 0.004f;
                            scaleSel(f);
                        } else {
                            engine.zoom(1f / ratio);
                        }
                    }
                    if (activeMode != Engine.MODE_SCALE || engine.selected == null) {
                        engine.pan(mx - lastMidX, my - lastMidY);
                    }
                    lastPinch = p;
                    lastMidX = mx;
                    lastMidY = my;
                    multiWasActive = true;
                    return true;
                }
                float x = e.getX();
                float y = e.getY();
                float dx = x - lastX;
                float dy = y - lastY;
                if (!moved && Math.hypot(x - downX, y - downY) > 8f) moved = true;
                if (moved) {
                    switch (activeMode) {
                        case Engine.MODE_MOVE: engine.moveSelected(dx, dy); break;
                        case Engine.MODE_ROTATE: engine.rotateSelected(dx, dy); break;
                        case Engine.MODE_SCALE: engine.scaleSelected(dy); break;
                        default: engine.orbit(dx, dy); break;
                    }
                }
                lastX = x;
                lastY = y;
                return true;
            case MotionEvent.ACTION_UP:
                if (!moved && !multiWasActive && activeMode == Engine.MODE_CAMERA) {
                    engine.pick(e.getX(), e.getY());
                }
                lastPinch = 0f;
                return true;
            case MotionEvent.ACTION_POINTER_UP:
            case MotionEvent.ACTION_CANCEL:
                lastPinch = 0f;
                multiWasActive = false;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void scaleSel(float f) {
        for (int i = 0; i < 3; i++) engine.selected.scl[i] *= f;
    }

    private static float pinch(MotionEvent e) {
        float dx = e.getX(0) - e.getX(1);
        float dy = e.getY(0) - e.getY(1);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }
}
