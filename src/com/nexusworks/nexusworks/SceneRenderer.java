package com.nexusworks.nexusworks;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** GLES20 renderer: grid + lit meshes. Draws the Engine scene. */
public final class SceneRenderer implements GLSurfaceView.Renderer {
    private final Engine engine;
    private int program, gridProgram;
    private int aPos, aNormal, uMVP, uModel, uColor, uMetallic, uRoughness, uCamPos, uSelected;
    private int gPos, gMVP, gColor;
    private FloatBuffer grid;
    private int gridVerts;
    private long lastTime = System.nanoTime();

    private final float[] vp = new float[16];
    private final float[] vm = new float[16];
    private final float[] pm = new float[16];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] eye = new float[3];

    private static final String VS =
            "uniform mat4 uMVP;\n" +
            "uniform mat4 uModel;\n" +
            "attribute vec3 aPos;\n" +
            "attribute vec3 aNormal;\n" +
            "varying vec3 vNormal;\n" +
            "varying vec3 vWorld;\n" +
            "void main() {\n" +
            "  vec4 w = uModel * vec4(aPos, 1.0);\n" +
            "  vWorld = w.xyz;\n" +
            "  vNormal = (uModel * vec4(aNormal, 0.0)).xyz;\n" +
            "  gl_Position = uMVP * vec4(aPos, 1.0);\n" +
            "}\n";

    private static final String FS =
            "precision mediump float;\n" +
            "varying vec3 vNormal;\n" +
            "varying vec3 vWorld;\n" +
            "uniform vec3 uColor;\n" +
            "uniform float uMetallic;\n" +
            "uniform float uRoughness;\n" +
            "uniform vec3 uCamPos;\n" +
            "uniform float uSelected;\n" +
            "void main() {\n" +
            "  vec3 n = normalize(vNormal);\n" +
            "  vec3 l = normalize(vec3(0.5, 1.0, 0.35));\n" +
            "  float diff = max(dot(n, l), 0.0);\n" +
            "  vec3 v = normalize(uCamPos - vWorld);\n" +
            "  vec3 h = normalize(l + v);\n" +
            "  float shin = mix(8.0, 128.0, 1.0 - clamp(uRoughness, 0.0, 1.0));\n" +
            "  float spec = pow(max(dot(n, h), 0.0), shin) * (0.15 + uMetallic * 0.85);\n" +
            "  vec3 col = uColor * (0.32 + diff * 0.78) + vec3(spec);\n" +
            "  col += uColor * uSelected * 0.35;\n" +
            "  gl_FragColor = vec4(col, 1.0);\n" +
            "}\n";

    private static final String GVS =
            "uniform mat4 uMVP;\n" +
            "attribute vec3 aPos;\n" +
            "void main() { gl_Position = uMVP * vec4(aPos, 1.0); }\n";

    private static final String GFS =
            "precision mediump float;\n" +
            "uniform vec4 uColor;\n" +
            "void main() { gl_FragColor = uColor; }\n";

    public SceneRenderer(Engine engine) {
        this.engine = engine;
    }

    private static int compile(int type, String src) {
        int sh = GLES20.glCreateShader(type);
        GLES20.glShaderSource(sh, src);
        GLES20.glCompileShader(sh);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(sh, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(sh);
            GLES20.glDeleteShader(sh);
            throw new RuntimeException("Shader compile failed: " + log);
        }
        return sh;
    }

    private static int link(String vs, String fs) {
        int v = compile(GLES20.GL_VERTEX_SHADER, vs);
        int f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        if (ok[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(p);
            GLES20.glDeleteProgram(p);
            throw new RuntimeException("Shader link failed: " + log);
        }
        return p;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.07f, 0.08f, 0.10f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glCullFace(GLES20.GL_BACK);

        program = link(VS, FS);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aNormal = GLES20.glGetAttribLocation(program, "aNormal");
        uMVP = GLES20.glGetUniformLocation(program, "uMVP");
        uModel = GLES20.glGetUniformLocation(program, "uModel");
        uColor = GLES20.glGetUniformLocation(program, "uColor");
        uMetallic = GLES20.glGetUniformLocation(program, "uMetallic");
        uRoughness = GLES20.glGetUniformLocation(program, "uRoughness");
        uCamPos = GLES20.glGetUniformLocation(program, "uCamPos");
        uSelected = GLES20.glGetUniformLocation(program, "uSelected");

        gridProgram = link(GVS, GFS);
        gPos = GLES20.glGetAttribLocation(gridProgram, "aPos");
        gMVP = GLES20.glGetUniformLocation(gridProgram, "uMVP");
        gColor = GLES20.glGetUniformLocation(gridProgram, "uColor");
        buildGrid();
    }

    private void buildGrid() {
        int half = 20;
        int lines = (half * 2 + 1) * 2;
        float[] data = new float[lines * 2 * 3];
        int p = 0;
        for (int i = -half; i <= half; i++) {
            data[p++] = -half; data[p++] = 0.005f; data[p++] = i;
            data[p++] = half; data[p++] = 0.005f; data[p++] = i;
            data[p++] = i; data[p++] = 0.005f; data[p++] = -half;
            data[p++] = i; data[p++] = 0.005f; data[p++] = half;
        }
        grid = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        grid.put(data).position(0);
        gridVerts = data.length / 3;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        engine.viewW = Math.max(1, width);
        engine.viewH = Math.max(1, height);
        GLES20.glViewport(0, 0, width, height);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = (now - lastTime) / 1_000_000_000f;
        lastTime = now;
        engine.update(dt);

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        engine.viewMatrix(vm);
        engine.projMatrix(pm);
        Matrix.multiplyMM(vp, 0, pm, 0, vm, 0);
        float[] e = engine.eye();
        eye[0] = e[0]; eye[1] = e[1]; eye[2] = e[2];

        // grid
        GLES20.glUseProgram(gridProgram);
        GLES20.glUniformMatrix4fv(gMVP, 1, false, vp, 0);
        GLES20.glUniform4f(gColor, 0.22f, 0.24f, 0.27f, 1f);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        grid.position(0);
        GLES20.glVertexAttribPointer(gPos, 3, GLES20.GL_FLOAT, false, 12, grid);
        GLES20.glEnableVertexAttribArray(gPos);
        GLES20.glDrawArrays(GLES20.GL_LINES, 0, gridVerts);
        GLES20.glDisableVertexAttribArray(gPos);

        // objects
        GLES20.glUseProgram(program);
        GLES20.glUniform3f(uCamPos, eye[0], eye[1], eye[2]);
        for (Engine.Obj o : engine.objects) {
            if (o == null || !o.visible) continue;
            engine.buildModel(o, model);
            Matrix.multiplyMM(mvp, 0, vp, 0, model, 0);
            GLES20.glUniformMatrix4fv(uMVP, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
            GLES20.glUniform3f(uColor, o.color[0], o.color[1], o.color[2]);
            GLES20.glUniform1f(uMetallic, o.metallic);
            GLES20.glUniform1f(uRoughness, o.roughness);
            GLES20.glUniform1f(uSelected, o == engine.selected ? 1f : 0f);

            Mesh m = engine.mesh(o.meshType);
            FloatBuffer fb = m.vb();
            ShortBuffer ib = m.ib();
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
            fb.position(0);
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 24, fb);
            GLES20.glEnableVertexAttribArray(aPos);
            fb.position(3);
            GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, 24, fb);
            GLES20.glEnableVertexAttribArray(aNormal);
            ib.position(0);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, m.idx.length, GLES20.GL_UNSIGNED_SHORT, ib);
            GLES20.glDisableVertexAttribArray(aPos);
            GLES20.glDisableVertexAttribArray(aNormal);
        }
    }
}
