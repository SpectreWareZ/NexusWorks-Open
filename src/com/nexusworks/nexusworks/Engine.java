package com.nexusworks.nexusworks;

import android.content.Context;
import android.opengl.Matrix;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.Locale;

/** Scene graph, camera, editing operations, save/load, simple OBJ export and play-test physics. */
public final class Engine {
    public static final int MODE_CAMERA = 0, MODE_MOVE = 1, MODE_ROTATE = 2, MODE_SCALE = 3;

    public static final class Obj {
        String name;
        int meshType;
        float[] pos = {0, 0, 0};
        float[] rot = {0, 0, 0};
        float[] scl = {1, 1, 1};
        float[] color = {0.8f, 0.8f, 0.8f};
        float metallic = 0.15f, roughness = 0.55f;
        boolean physics = false, anchored = true, visible = true;
        float[] vel = {0, 0, 0};
    }

    public final ArrayList<Obj> objects = new ArrayList<>();
    private final Mesh[] meshes = new Mesh[8];
    private final Context context;

    public int mode = MODE_CAMERA;
    public Obj selected;
    public boolean playing = false;
    public String message = "";
    public int messageSerial = 0;

    public final float[] target = {0, 1, 0};
    public float dist = 11f, yaw = 0.55f, pitch = 0.42f;
    public int viewW = 1, viewH = 1;

    private final ArrayList<String> undoStack = new ArrayList<>();
    private final ArrayList<String> redoStack = new ArrayList<>();
    private String playSnapshot = null;

    private static final float FOV_Y = 60f;

    public Engine(Context c) {
        this.context = c;
        for (int i = 0; i < meshes.length; i++) meshes[i] = Mesh.create(i);
        newScene();
    }

    // ---------- scene basics ----------

    public void newScene() {
        objects.clear();
        selected = null;
        undoStack.clear();
        redoStack.clear();
        Obj ground = new Obj();
        ground.name = "Ground";
        ground.meshType = Mesh.PLANE;
        ground.pos[1] = 0;
        ground.scl[0] = 40; ground.scl[1] = 1; ground.scl[2] = 40;
        ground.color[0] = 0.16f; ground.color[1] = 0.18f; ground.color[2] = 0.2f;
        ground.roughness = 0.9f;
        ground.anchored = true;
        objects.add(ground);
        selected = null;
        pushMessage("New scene");
    }

    public void demo() {
        newScene();
        addObject(Mesh.CUBE, "Cube", 0, 0.5f, 0);
        addObject(Mesh.SPHERE, "Ball", 1.6f, 0.5f, 0);
        addObject(Mesh.CYLINDER, "Column", -1.6f, 0.5f, 0);
        addObject(Mesh.TORUS, "Ring", 0, 0.5f, 1.7f);
        pushMessage("Demo scene");
    }

    private Obj addObject(int type, String name, float x, float y, float z) {
        Obj o = new Obj();
        o.name = uniqueName(name);
        o.meshType = type;
        o.pos[0] = x; o.pos[1] = y; o.pos[2] = z;
        float hue = (objects.size() * 0.37f) % 1f;
        int rgb = hsv(hue, 0.55f, 0.85f);
        o.color[0] = ((rgb >> 16) & 255) / 255f;
        o.color[1] = ((rgb >> 8) & 255) / 255f;
        o.color[2] = (rgb & 255) / 255f;
        objects.add(o);
        return o;
    }

    private String uniqueName(String base) {
        int n = 1;
        String candidate = base;
        while (nameExists(candidate)) candidate = base + " " + (++n);
        return candidate;
    }

    private boolean nameExists(String name) {
        for (Obj o : objects) if (o.name.equals(name)) return true;
        return false;
    }

    public Obj addPrimitive(int type) {
        pushUndo();
        Obj o = addObject(type, capital(Mesh.typeName(type)), target[0] + 0.5f, 0.5f, target[2]);
        selected = o;
        pushMessage("Added " + o.name);
        return o;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public void deleteSelected() {
        if (selected == null) return;
        pushUndo();
        objects.remove(selected);
        pushMessage("Deleted " + selected.name);
        selected = null;
    }

    public void duplicateSelected() {
        if (selected == null) return;
        pushUndo();
        Obj c = copy(selected);
        c.name = uniqueName(selected.name + " copy");
        c.pos[0] += 1;
        objects.add(c);
        selected = c;
        pushMessage("Duplicated");
    }

    private Obj copy(Obj o) {
        Obj c = new Obj();
        c.name = o.name;
        c.meshType = o.meshType;
        c.pos = o.pos.clone(); c.rot = o.rot.clone(); c.scl = o.scl.clone();
        c.color = o.color.clone(); c.vel = o.vel.clone();
        c.metallic = o.metallic; c.roughness = o.roughness;
        c.physics = o.physics; c.anchored = o.anchored; c.visible = o.visible;
        return c;
    }

    public void setColor(int rgb) {
        if (selected == null) return;
        pushUndo();
        selected.color[0] = ((rgb >> 16) & 255) / 255f;
        selected.color[1] = ((rgb >> 8) & 255) / 255f;
        selected.color[2] = (rgb & 255) / 255f;
        pushMessage("Colour changed");
    }

    public void setPhysics(boolean on) {
        if (selected == null) return;
        pushUndo();
        selected.physics = on;
        selected.anchored = !on;
        pushMessage(on ? "Physics on: " + selected.name : "Physics off");
    }

    // ---------- prefabs ----------

    public void addPrefab(String kind) {
        pushUndo();
        float bx = target[0], bz = target[2];
        switch (kind) {
            case "House": {
                part(Mesh.CUBE, "House/Body", bx, 1.5f, bz, 6, 3, 5, 0xd8cfc0, 0, 0, 0);
                part(Mesh.PYRAMID, "House/Roof", bx, 3.9f, bz, 6.4f, 1.8f, 5.4f, 0x8b3a2a, 0, 45, 0);
                part(Mesh.CUBE, "House/Door", bx, 1.05f, bz + 2.56f, 1.2f, 2.1f, 0.12f, 0x4a2c1a, 0, 0, 0);
                part(Mesh.CUBE, "House/WindowL", bx - 1.9f, 1.8f, bz + 2.53f, 1.1f, 1.1f, 0.1f, 0x7fc7e8, 0, 0, 0);
                part(Mesh.CUBE, "House/WindowR", bx + 1.9f, 1.8f, bz + 2.53f, 1.1f, 1.1f, 0.1f, 0x7fc7e8, 0, 0, 0);
                part(Mesh.CUBE, "House/Chimney", bx + 1.8f, 4.3f, bz - 1.2f, 0.7f, 1.5f, 0.7f, 0x7a3b2f, 0, 0, 0);
                break;
            }
            case "Tree": {
                part(Mesh.CYLINDER, "Tree/Trunk", bx, 1.2f, bz, 0.55f, 2.4f, 0.55f, 0x6b4a2b, 0, 0, 0);
                part(Mesh.SPHERE, "Tree/Leaves", bx, 3.3f, bz, 2.4f, 2.2f, 2.4f, 0x3f7d3a, 0, 0, 0);
                part(Mesh.SPHERE, "Tree/Top", bx + 0.6f, 4.5f, bz - 0.3f, 1.5f, 1.4f, 1.5f, 0x4a8f44, 0, 0, 0);
                break;
            }
            case "Car": {
                part(Mesh.CUBE, "Car/Body", bx, 0.75f, bz, 1.8f, 0.55f, 4.0f, 0xa32b2b, 0, 0, 0);
                part(Mesh.CUBE, "Car/Cabin", bx, 1.3f, bz - 0.2f, 1.55f, 0.65f, 2.0f, 0x2b3a52, 0, 0, 0);
                float wy = 0.35f;
                part(Mesh.CYLINDER, "Car/WheelFL", bx - 0.95f, wy, bz + 1.3f, 0.7f, 0.5f, 0.7f, 0x151515, 0, 0, 90);
                part(Mesh.CYLINDER, "Car/WheelFR", bx + 0.95f, wy, bz + 1.3f, 0.7f, 0.5f, 0.7f, 0x151515, 0, 0, 90);
                part(Mesh.CYLINDER, "Car/WheelRL", bx - 0.95f, wy, bz - 1.3f, 0.7f, 0.5f, 0.7f, 0x151515, 0, 0, 90);
                part(Mesh.CYLINDER, "Car/WheelRR", bx + 0.95f, wy, bz - 1.3f, 0.7f, 0.5f, 0.7f, 0x151515, 0, 0, 90);
                break;
            }
            case "Person": {
                part(Mesh.SPHERE, "Person/Head", bx, 1.65f, bz, 0.45f, 0.45f, 0.45f, 0xd9a066, 0, 0, 0);
                part(Mesh.CUBE, "Person/Torso", bx, 1.05f, bz, 0.55f, 0.75f, 0.32f, 0x2f6fb3, 0, 0, 0);
                part(Mesh.CUBE, "Person/LegL", bx - 0.16f, 0.38f, bz, 0.22f, 0.78f, 0.25f, 0x30343a, 0, 0, 0);
                part(Mesh.CUBE, "Person/LegR", bx + 0.16f, 0.38f, bz, 0.22f, 0.78f, 0.25f, 0x30343a, 0, 0, 0);
                part(Mesh.CUBE, "Person/ArmL", bx - 0.4f, 1.05f, bz, 0.16f, 0.7f, 0.2f, 0xd9a066, 0, 0, 0);
                part(Mesh.CUBE, "Person/ArmR", bx + 0.4f, 1.05f, bz, 0.16f, 0.7f, 0.2f, 0xd9a066, 0, 0, 0);
                break;
            }
            case "Table": {
                part(Mesh.CUBE, "Table/Top", bx, 0.75f, bz, 1.6f, 0.1f, 0.9f, 0x8a5a33, 0, 0, 0);
                part(Mesh.CUBE, "Table/LegFL", bx - 0.7f, 0.375f, bz - 0.35f, 0.1f, 0.75f, 0.1f, 0x6d4526, 0, 0, 0);
                part(Mesh.CUBE, "Table/LegFR", bx + 0.7f, 0.375f, bz - 0.35f, 0.1f, 0.75f, 0.1f, 0x6d4526, 0, 0, 0);
                part(Mesh.CUBE, "Table/LegBL", bx - 0.7f, 0.375f, bz + 0.35f, 0.1f, 0.75f, 0.1f, 0x6d4526, 0, 0, 0);
                part(Mesh.CUBE, "Table/LegBR", bx + 0.7f, 0.375f, bz + 0.35f, 0.1f, 0.75f, 0.1f, 0x6d4526, 0, 0, 0);
                break;
            }
            case "Castle": {
                part(Mesh.CUBE, "Castle/Keep", bx, 2f, bz, 4, 4, 4, 0x9a9a95, 0, 0, 0);
                part(Mesh.CUBE, "Castle/WallN", bx, 1.25f, bz - 3.5f, 7, 2.5f, 1, 0x8c8c86, 0, 0, 0);
                part(Mesh.CUBE, "Castle/WallS", bx, 1.25f, bz + 3.5f, 7, 2.5f, 1, 0x8c8c86, 0, 0, 0);
                part(Mesh.CUBE, "Castle/WallW", bx - 3.5f, 1.25f, bz, 1, 2.5f, 7, 0x8c8c86, 0, 0, 0);
                part(Mesh.CUBE, "Castle/WallE", bx + 3.5f, 1.25f, bz, 1, 2.5f, 7, 0x8c8c86, 0, 0, 0);
                part(Mesh.CYLINDER, "Castle/TowerNW", bx - 3.5f, 2.5f, bz - 3.5f, 1.6f, 5, 1.6f, 0x80807a, 0, 0, 0);
                part(Mesh.CYLINDER, "Castle/TowerNE", bx + 3.5f, 2.5f, bz - 3.5f, 1.6f, 5, 1.6f, 0x80807a, 0, 0, 0);
                part(Mesh.CYLINDER, "Castle/TowerSW", bx - 3.5f, 2.5f, bz + 3.5f, 1.6f, 5, 1.6f, 0x80807a, 0, 0, 0);
                part(Mesh.CYLINDER, "Castle/TowerSE", bx + 3.5f, 2.5f, bz + 3.5f, 1.6f, 5, 1.6f, 0x80807a, 0, 0, 0);
                part(Mesh.CONE, "Castle/RoofNW", bx - 3.5f, 6.3f, bz - 3.5f, 2f, 2.5f, 2f, 0x7a2f28, 0, 0, 0);
                part(Mesh.CONE, "Castle/RoofNE", bx + 3.5f, 6.3f, bz - 3.5f, 2f, 2.5f, 2f, 0x7a2f28, 0, 0, 0);
                part(Mesh.CONE, "Castle/RoofSW", bx - 3.5f, 6.3f, bz + 3.5f, 2f, 2.5f, 2f, 0x7a2f28, 0, 0, 0);
                part(Mesh.CONE, "Castle/RoofSE", bx + 3.5f, 6.3f, bz + 3.5f, 2f, 2.5f, 2f, 0x7a2f28, 0, 0, 0);
                break;
            }
            case "Skyscraper": {
                part(Mesh.CUBE, "Skyscraper/Body", bx, 7f, bz, 3.5f, 14, 3.5f, 0x4c5a6e, 0, 0, 0);
                part(Mesh.CUBE, "Skyscraper/Base", bx, 0.5f, bz, 5, 1, 5, 0x333b46, 0, 0, 0);
                part(Mesh.CYLINDER, "Skyscraper/Antenna", bx, 15f, bz, 0.2f, 3, 0.2f, 0xdddddd, 0, 0, 0);
                break;
            }
            case "Road": {
                part(Mesh.PLANE, "Road/Surface", bx, 0.02f, bz, 8, 1, 30, 0x2a2a2c, 0, 0, 0);
                for (int i = -6; i <= 6; i++) {
                    part(Mesh.CUBE, "Road/Dash" + (i + 6), bx, 0.03f, bz + i * 2.2f, 0.25f, 0.02f, 1.2f, 0xe8e8e8, 0, 0, 0);
                }
                break;
            }
            case "Rocket": {
                part(Mesh.CYLINDER, "Rocket/Body", bx, 2.4f, bz, 1.2f, 4.2f, 1.2f, 0xf0f0f0, 0, 0, 0);
                part(Mesh.CONE, "Rocket/Nose", bx, 5.1f, bz, 1.2f, 1.8f, 1.2f, 0xd23b2f, 0, 0, 0);
                part(Mesh.WEDGE, "Rocket/FinFL", bx - 0.75f, 0.8f, bz, 0.5f, 1.2f, 1.4f, 0xd23b2f, 0, 0, 0);
                part(Mesh.WEDGE, "Rocket/FinFR", bx + 0.75f, 0.8f, bz, 0.5f, 1.2f, 1.4f, 0xd23b2f, 0, 0, 0);
                break;
            }
            default:
                pushMessage("Unknown build: " + kind);
                return;
        }
        if (!objects.isEmpty()) selected = objects.get(objects.size() - 1);
        pushMessage("Built " + kind);
    }

    private void part(int type, String name, float x, float y, float z,
                      float sx, float sy, float sz, int rgb,
                      float rx, float ry, float rz) {
        Obj o = new Obj();
        o.name = uniqueName(name);
        o.meshType = type;
        o.pos[0] = x; o.pos[1] = y; o.pos[2] = z;
        o.scl[0] = sx; o.scl[1] = sy; o.scl[2] = sz;
        o.rot[0] = rx; o.rot[1] = ry; o.rot[2] = rz;
        o.color[0] = ((rgb >> 16) & 255) / 255f;
        o.color[1] = ((rgb >> 8) & 255) / 255f;
        o.color[2] = (rgb & 255) / 255f;
        objects.add(o);
    }

    // ---------- camera & touch ----------

    public float[] eye() {
        float cp = (float) Math.cos(pitch);
        return new float[]{
                target[0] + dist * (float) Math.sin(yaw) * cp,
                target[1] + dist * (float) Math.sin(pitch),
                target[2] + dist * (float) Math.cos(yaw) * cp
        };
    }

    public void viewMatrix(float[] out) {
        float[] e = eye();
        Matrix.setLookAtM(out, 0, e[0], e[1], e[2], target[0], target[1], target[2], 0, 1, 0);
    }

    public void projMatrix(float[] out) {
        float aspect = viewW / (float) Math.max(1, viewH);
        Matrix.perspectiveM(out, 0, FOV_Y, aspect, 0.05f, 300f);
    }

    public void orbit(float dx, float dy) {
        yaw -= dx * 0.006f;
        pitch = clamp(pitch - dy * 0.006f, -1.45f, 1.45f);
    }

    public void zoom(float factor) {
        dist = clamp(dist * factor, 1.2f, 120f);
    }

    public void pan(float dx, float dy) {
        float[] e = eye();
        float fx = target[0] - e[0], fy = target[1] - e[1], fz = target[2] - e[2];
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= fl; fy /= fl; fz /= fl;
        float rx = fz, ry = 0, rz = -fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl > 1e-5f) { rx /= rl; rz /= rl; } else { rx = 1; rz = 0; }
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;
        float s = dist * 0.0015f;
        target[0] += (-dx * rx + dy * ux) * s;
        target[1] += (dy * uy) * s;
        target[2] += (-dx * rz + dy * uz) * s;
        target[1] = clamp(target[1], -5f, 40f);
    }

    public void moveSelected(float dx, float dy) {
        if (selected == null) return;
        float[] e = eye();
        float fx = target[0] - e[0], fz = target[2] - e[2];
        float fl = (float) Math.sqrt(fx * fx + fz * fz);
        if (fl < 1e-5f) return;
        fx /= fl; fz /= fl;
        float rx = fz, rz = -fx;
        float s = dist * 0.0018f;
        selected.pos[0] += (dx * rx - dy * fx) * s;
        selected.pos[2] += (dx * rz - dy * fz) * s;
    }

    public void rotateSelected(float dx, float dy) {
        if (selected == null) return;
        selected.rot[1] += dx * 0.5f;
        selected.rot[0] += dy * 0.5f;
    }

    public void scaleSelected(float dy) {
        if (selected == null) return;
        float f = (float) Math.exp(-dy * 0.008);
        for (int i = 0; i < 3; i++) selected.scl[i] = clamp(selected.scl[i] * f, 0.05f, 100f);
    }

    /** Picks an object with a ray through the screen point. */
    public void pick(float sx, float sy) {
        float[] e = eye();
        float fx = target[0] - e[0], fy = target[1] - e[1], fz = target[2] - e[2];
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= fl; fy /= fl; fz /= fl;
        float rx = fz, ry = 0, rz = -fx;
        float rl = (float) Math.sqrt(rx * rx + rz * rz);
        if (rl > 1e-5f) { rx /= rl; rz /= rl; } else { rx = 1; rz = 0; }
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;
        float aspect = viewW / (float) Math.max(1, viewH);
        float tanHalf = (float) Math.tan(Math.toRadians(FOV_Y / 2));
        float ndcX = (2f * sx / viewW - 1f) * aspect * tanHalf;
        float ndcY = (1f - 2f * sy / viewH) * tanHalf;
        float dx = fx + rx * ndcX + ux * ndcY;
        float dy = fy + ry * ndcX + uy * ndcY;
        float dz = fz + rz * ndcX + uz * ndcY;
        float dl = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        dx /= dl; dy /= dl; dz /= dl;

        Obj best = null;
        float bestT = Float.MAX_VALUE;
        for (Obj o : objects) {
            if (o == null || !o.visible) continue;
            float r = meshes[o.meshType].boundRadius * Math.max(o.scl[0], Math.max(o.scl[1], o.scl[2]));
            float ox = e[0] - o.pos[0], oy = e[1] - o.pos[1], oz = e[2] - o.pos[2];
            float b = ox * dx + oy * dy + oz * dz;
            float c = ox * ox + oy * oy + oz * oz - r * r;
            float disc = b * b - c;
            if (disc < 0) continue;
            float t = -b - (float) Math.sqrt(disc);
            if (t > 0 && t < bestT) { bestT = t; best = o; }
        }
        selected = best;
        if (best != null) pushMessage("Selected " + best.name);
    }

    // ---------- play / physics ----------

    public void setPlaying(boolean on) {
        playing = on;
        if (on) {
            playSnapshot = toJson().toString();
            pushMessage("Play test - physics on");
        } else {
            if (playSnapshot != null) {
                fromJson(playSnapshot);
                playSnapshot = null;
            }
            pushMessage("Stopped");
        }
    }

    public void update(float dt) {
        if (!playing) return;
        dt = Math.min(dt, 0.05f);
        for (Obj o : objects) {
            if (!o.physics || o.anchored) continue;
            o.vel[1] -= 9.8f * dt;
            o.pos[0] += o.vel[0] * dt;
            o.pos[1] += o.vel[1] * dt;
            o.pos[2] += o.vel[2] * dt;
            float bottom = o.pos[1] + meshes[o.meshType].minY * o.scl[1];
            if (bottom < 0) {
                o.pos[1] -= bottom;
                if (o.vel[1] < 0) o.vel[1] = -o.vel[1] * 0.35f;
                if (Math.abs(o.vel[1]) < 0.6f) o.vel[1] = 0;
                o.vel[0] *= 0.92f;
                o.vel[2] *= 0.92f;
            }
        }
    }

    // ---------- undo / redo ----------

    public void pushUndo() {
        String snap = toJson().toString();
        undoStack.add(snap);
        if (undoStack.size() > 60) undoStack.remove(0);
        redoStack.clear();
    }

    public void undo() {
        if (undoStack.isEmpty()) { pushMessage("Nothing to undo"); return; }
        redoStack.add(toJson().toString());
        fromJson(undoStack.remove(undoStack.size() - 1));
        pushMessage("Undo");
    }

    public void redo() {
        if (redoStack.isEmpty()) { pushMessage("Nothing to redo"); return; }
        undoStack.add(toJson().toString());
        fromJson(redoStack.remove(redoStack.size() - 1));
        pushMessage("Redo");
    }

    // ---------- save / load / export ----------

    public JSONObject toJson() {
        JSONObject root = new JSONObject();
        JSONArray arr = new JSONArray();
        try {
            for (Obj o : objects) {
                JSONObject j = new JSONObject();
                j.put("name", o.name);
                j.put("mesh", Mesh.typeName(o.meshType));
                j.put("pos", new JSONArray().put(o.pos[0]).put(o.pos[1]).put(o.pos[2]));
                j.put("rot", new JSONArray().put(o.rot[0]).put(o.rot[1]).put(o.rot[2]));
                j.put("scale", new JSONArray().put(o.scl[0]).put(o.scl[1]).put(o.scl[2]));
                j.put("color", new JSONArray().put(o.color[0]).put(o.color[1]).put(o.color[2]));
                j.put("metallic", o.metallic);
                j.put("roughness", o.roughness);
                j.put("physics", o.physics);
                j.put("anchored", o.anchored);
                j.put("visible", o.visible);
                arr.put(j);
            }
            root.put("objects", arr);
        } catch (JSONException e) {
            pushMessage("Save encode error");
        }
        return root;
    }

    public void fromJson(String text) {
        try {
            JSONObject root = new JSONObject(text);
            JSONArray arr = root.getJSONArray("objects");
            objects.clear();
            selected = null;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject j = arr.getJSONObject(i);
                Obj o = new Obj();
                o.name = j.optString("name", "Object");
                o.meshType = Mesh.typeFromName(j.optString("mesh", "cube"));
                o.pos = vec3(j.optJSONArray("pos"), o.pos);
                o.rot = vec3(j.optJSONArray("rot"), o.rot);
                o.scl = vec3(j.optJSONArray("scale"), o.scl);
                o.color = vec3(j.optJSONArray("color"), o.color);
                o.metallic = (float) j.optDouble("metallic", 0.15);
                o.roughness = (float) j.optDouble("roughness", 0.55);
                o.physics = j.optBoolean("physics", false);
                o.anchored = j.optBoolean("anchored", true);
                o.visible = j.optBoolean("visible", true);
                objects.add(o);
            }
        } catch (JSONException e) {
            pushMessage("Load failed: bad scene data");
        }
    }

    private static float[] vec3(JSONArray a, float[] fallback) {
        if (a == null || a.length() < 3) return fallback;
        return new float[]{(float) a.optDouble(0, fallback[0]),
                (float) a.optDouble(1, fallback[1]),
                (float) a.optDouble(2, fallback[2])};
    }

    public File sceneFile() {
        return new File(context.getFilesDir(), "scene.json");
    }

    public void saveScene() {
        try {
            File f = sceneFile();
            try (FileWriter w = new FileWriter(f)) {
                w.write(toJson().toString(2));
            }
            pushMessage("Saved " + f.getName());
        } catch (Exception e) {
            pushMessage("Save failed: " + e.getMessage());
        }
    }

    public void loadScene() {
        try {
            File f = sceneFile();
            if (!f.exists()) { pushMessage("No saved scene"); return; }
            byte[] buf = java.nio.file.Files.readAllBytes(f.toPath());
            pushUndo();
            fromJson(new String(buf, "UTF-8"));
            pushMessage("Loaded " + f.getName());
        } catch (Exception e) {
            pushMessage("Load failed: " + e.getMessage());
        }
    }

    public void exportObj() {
        try {
            File dir = new File(context.getExternalFilesDir(null), "export");
            if (!dir.exists() && !dir.mkdirs()) { pushMessage("Export dir unavailable"); return; }
            File f = new File(dir, "model_" + System.currentTimeMillis() + ".obj");
            float[] model = new float[16];
            int vertexOffset = 1;
            StringBuilder sb = new StringBuilder();
            sb.append("# Exported by NexusWorks Open\n");
            for (Obj o : objects) {
                if (!o.visible || o.name.equals("Ground")) continue;
                Mesh m = meshes[o.meshType];
                buildModel(o, model);
                sb.append("o ").append(o.name.replace(' ', '_')).append('\n');
                for (int i = 0; i < m.verts.length; i += 6) {
                    float x = m.verts[i], y = m.verts[i + 1], z = m.verts[i + 2];
                    float wx = model[0] * x + model[4] * y + model[8] * z + model[12];
                    float wy = model[1] * x + model[5] * y + model[9] * z + model[13];
                    float wz = model[2] * x + model[6] * y + model[10] * z + model[14];
                    sb.append(String.format(Locale.US, "v %.4f %.4f %.4f\n", wx, wy, wz));
                }
                for (int i = 0; i < m.verts.length; i += 6) {
                    float nx = m.verts[i + 3], ny = m.verts[i + 4], nz = m.verts[i + 5];
                    float wx = model[0] * nx + model[4] * ny + model[8] * nz;
                    float wy = model[1] * nx + model[5] * ny + model[9] * nz;
                    float wz = model[2] * nx + model[6] * ny + model[10] * nz;
                    float l = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
                    if (l > 1e-5f) { wx /= l; wy /= l; wz /= l; }
                    sb.append(String.format(Locale.US, "vn %.4f %.4f %.4f\n", wx, wy, wz));
                }
                for (int i = 0; i + 2 < m.idx.length; i += 3) {
                    int a = m.idx[i] + vertexOffset, b = m.idx[i + 1] + vertexOffset, c = m.idx[i + 2] + vertexOffset;
                    sb.append("f ").append(a).append("//").append(a)
                            .append(' ').append(b).append("//").append(b)
                            .append(' ').append(c).append("//").append(c).append('\n');
                }
                vertexOffset += m.verts.length / 6;
            }
            try (FileWriter w = new FileWriter(f)) {
                w.write(sb.toString());
            }
            pushMessage("OBJ exported: " + f.getAbsolutePath());
        } catch (Exception e) {
            pushMessage("Export failed: " + e.getMessage());
        }
    }

    public void buildModel(Obj o, float[] out) {
        Matrix.setIdentityM(out, 0);
        Matrix.translateM(out, 0, o.pos[0], o.pos[1], o.pos[2]);
        Matrix.rotateM(out, 0, o.rot[1], 0, 1, 0);
        Matrix.rotateM(out, 0, o.rot[0], 1, 0, 0);
        Matrix.rotateM(out, 0, o.rot[2], 0, 0, 1);
        Matrix.scaleM(out, 0, o.scl[0], o.scl[1], o.scl[2]);
    }

    public Mesh mesh(int type) {
        return meshes[type];
    }

    // ---------- helpers ----------

    public void pushMessage(String m) {
        message = m;
        messageSerial++;
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int hsv(float h, float s, float v) {
        int i = (int) (h * 6);
        float f = h * 6 - i;
        float p = v * (1 - s), q = v * (1 - f * s), t = v * (1 - (1 - f) * s);
        float r, g, b;
        switch (i % 6) {
            case 0: r = v; g = t; b = p; break;
            case 1: r = q; g = v; b = p; break;
            case 2: r = p; g = v; b = t; break;
            case 3: r = p; g = q; b = v; break;
            case 4: r = t; g = p; b = v; break;
            default: r = v; g = p; b = q; break;
        }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }
}
