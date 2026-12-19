package com.nexusworks.nexusworks;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;

/** A unit-sized, centred mesh with positions + normals interleaved (6 floats per vertex). */
public final class Mesh {
    public static final int CUBE = 0, SPHERE = 1, CYLINDER = 2, CONE = 3,
            WEDGE = 4, TORUS = 5, PLANE = 6, PYRAMID = 7;

    public final float[] verts;
    public final short[] idx;
    public final float minY, maxY, boundRadius;

    private FloatBuffer vb;
    private ShortBuffer ib;

    private Mesh(float[] verts, short[] idx) {
        this.verts = verts;
        this.idx = idx;
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE, r = 0f;
        for (int i = 0; i < verts.length; i += 6) {
            float x = verts[i], y = verts[i + 1], z = verts[i + 2];
            lo = Math.min(lo, y);
            hi = Math.max(hi, y);
            r = Math.max(r, (float) Math.sqrt(x * x + y * y + z * z));
        }
        minY = lo;
        maxY = hi;
        boundRadius = r;
    }

    public void bind() {
        if (vb == null) {
            vb = ByteBuffer.allocateDirect(verts.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            vb.put(verts).position(0);
            ib = ByteBuffer.allocateDirect(idx.length * 2)
                    .order(ByteOrder.nativeOrder()).asShortBuffer();
            ib.put(idx).position(0);
        }
    }

    public FloatBuffer vb() {
        bind();
        return vb;
    }

    public ShortBuffer ib() {
        bind();
        return ib;
    }

    public static Mesh create(int type) {
        switch (type) {
            case CUBE: return cube();
            case SPHERE: return sphere();
            case CYLINDER: return cylinder();
            case CONE: return cone();
            case WEDGE: return wedge();
            case TORUS: return torus();
            case PLANE: return plane();
            case PYRAMID: return pyramid();
            default: return cube();
        }
    }

    public static String typeName(int type) {
        switch (type) {
            case CUBE: return "cube";
            case SPHERE: return "ball";
            case CYLINDER: return "cylinder";
            case CONE: return "cone";
            case WEDGE: return "wedge";
            case TORUS: return "torus";
            case PLANE: return "plane";
            case PYRAMID: return "pyramid";
            default: return "cube";
        }
    }

    public static int typeFromName(String name) {
        switch (name) {
            case "ball": case "sphere": return SPHERE;
            case "cylinder": return CYLINDER;
            case "cone": return CONE;
            case "wedge": return WEDGE;
            case "torus": return TORUS;
            case "plane": return PLANE;
            case "pyramid": return PYRAMID;
            default: return CUBE;
        }
    }

    private static final class B {
        final ArrayList<Float> v = new ArrayList<>();
        final ArrayList<Short> i = new ArrayList<>();

        int vert(float x, float y, float z, float nx, float ny, float nz) {
            int n = v.size() / 6;
            v.add(x); v.add(y); v.add(z);
            v.add(nx); v.add(ny); v.add(nz);
            return n;
        }

        void tri(int a, int b, int c) {
            i.add((short) a); i.add((short) b); i.add((short) c);
        }

        void quad(int a, int b, int c, int d) {
            tri(a, b, c);
            tri(a, c, d);
        }

        Mesh done() {
            float[] vv = new float[v.size()];
            for (int k = 0; k < vv.length; k++) vv[k] = v.get(k);
            short[] ii = new short[i.size()];
            for (int k = 0; k < ii.length; k++) ii[k] = i.get(k);
            return new Mesh(vv, ii);
        }
    }

    private static Mesh cube() {
        B b = new B();
        float h = 0.5f;
        float[][] faces = {
                {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
        };
        for (float[] n : faces) {
            float nx = n[0], ny = n[1], nz = n[2];
            // build the 4 corners of each face
            float[][] c = new float[4][3];
            float ux, uy, uz, vx, vy, vz;
            if (Math.abs(nx) > 0.5f) {
                ux = 0; uy = h; uz = 0; vx = 0; vy = 0; vz = h;
            } else if (Math.abs(ny) > 0.5f) {
                ux = h; uy = 0; uz = 0; vx = 0; vy = 0; vz = h;
            } else {
                ux = h; uy = 0; uz = 0; vx = 0; vy = h; vz = 0;
            }
            float cx = nx * h, cy = ny * h, cz = nz * h;
            // wind so the face is counter-clockwise seen from outside
            float[] signs = {-1, 1, 1, -1};
            for (int k = 0; k < 4; k++) {
                float su = (k == 0 || k == 3) ? -1 : 1;
                float sv = (k < 2) ? -1 : 1;
                c[k][0] = cx + su * ux + sv * vx;
                c[k][1] = cy + su * uy + sv * vy;
                c[k][2] = cz + su * uz + sv * vz;
            }
            int a = b.vert(c[0][0], c[0][1], c[0][2], nx, ny, nz);
            int bb = b.vert(c[1][0], c[1][1], c[1][2], nx, ny, nz);
            int cc = b.vert(c[2][0], c[2][1], c[2][2], nx, ny, nz);
            int dd = b.vert(c[3][0], c[3][1], c[3][2], nx, ny, nz);
            if (nx < -0.5f || ny < -0.5f || nz > 0.5f) {
                b.quad(a, bb, cc, dd);
            } else {
                b.quad(a, dd, cc, bb);
            }
        }
        return b.done();
    }

    private static Mesh sphere() {
        B b = new B();
        int stacks = 14, slices = 22;
        float r = 0.5f;
        int base = b.v.size() / 6;
        for (int s = 0; s <= stacks; s++) {
            double phi = Math.PI * s / stacks;
            float y = (float) Math.cos(phi) * r;
            float rr = (float) Math.sin(phi) * r;
            for (int t = 0; t <= slices; t++) {
                double th = 2 * Math.PI * t / slices;
                float x = (float) (Math.cos(th) * rr);
                float z = (float) (Math.sin(th) * rr);
                float nx = x / r, ny = y / r, nz = z / r;
                b.vert(x, y, z, nx, ny, nz);
            }
        }
        for (int s = 0; s < stacks; s++) {
            for (int t = 0; t < slices; t++) {
                int a = base + s * (slices + 1) + t;
                int c = a + (slices + 1);
                int dd = c + 1;
                int bb = a + 1;
                b.quad(a, c, dd, bb);
            }
        }
        return b.done();
    }

    private static Mesh cylinder() {
        B b = new B();
        int seg = 24;
        float r = 0.5f, h = 0.5f;
        int side = b.v.size() / 6;
        for (int k = 0; k <= seg; k++) {
            double a = 2 * Math.PI * k / seg;
            float x = (float) Math.cos(a), z = (float) Math.sin(a);
            b.vert(x * r, h, z * r, x, 0, z);
            b.vert(x * r, -h, z * r, x, 0, z);
        }
        for (int k = 0; k < seg; k++) {
            int a = side + k * 2;
            b.quad(a, a + 1, a + 3, a + 2);
        }
        // caps
        int topCenter = b.vert(0, h, 0, 0, 1, 0);
        int topRing = b.v.size() / 6;
        for (int k = 0; k < seg; k++) {
            double a = 2 * Math.PI * k / seg;
            b.vert((float) Math.cos(a) * r, h, (float) Math.sin(a) * r, 0, 1, 0);
        }
        for (int k = 0; k < seg; k++) {
            b.tri(topCenter, topRing + k, topRing + (k + 1) % seg);
        }
        int botCenter = b.vert(0, -h, 0, 0, -1, 0);
        int botRing = b.v.size() / 6;
        for (int k = 0; k < seg; k++) {
            double a = 2 * Math.PI * k / seg;
            b.vert((float) Math.cos(a) * r, -h, (float) Math.sin(a) * r, 0, -1, 0);
        }
        for (int k = 0; k < seg; k++) {
            b.tri(botCenter, botRing + (k + 1) % seg, botRing + k);
        }
        return b.done();
    }

    private static Mesh cone() {
        B b = new B();
        int seg = 24;
        float r = 0.5f, h = 0.5f;
        // apex with per-segment normal approximation: build each side quad separately
        for (int k = 0; k < seg; k++) {
            double a0 = 2 * Math.PI * k / seg;
            double a1 = 2 * Math.PI * (k + 1) / seg;
            float x0 = (float) Math.cos(a0), z0 = (float) Math.sin(a0);
            float x1 = (float) Math.cos(a1), z1 = (float) Math.sin(a1);
            float nx = (x0 + x1) * 0.5f, nz = (z0 + z1) * 0.5f;
            float nl = (float) Math.sqrt(nx * nx + nz * nz);
            nx /= nl; nz /= nl;
            float slope = r / (2 * h);
            float nny = slope, nnx = nx, nnz = nz;
            float nlen = (float) Math.sqrt(nnx * nnx + nny * nny + nnz * nnz);
            nnx /= nlen; nny /= nlen; nnz /= nlen;
            int apex = b.vert(0, h, 0, nnx, nny, nnz);
            int p0 = b.vert(x0 * r, -h, z0 * r, nnx, nny, nnz);
            int p1 = b.vert(x1 * r, -h, z1 * r, nnx, nny, nnz);
            b.tri(apex, p1, p0);
        }
        int bc = b.vert(0, -h, 0, 0, -1, 0);
        int ring = b.v.size() / 6;
        for (int k = 0; k < seg; k++) {
            double a = 2 * Math.PI * k / seg;
            b.vert((float) Math.cos(a) * r, -h, (float) Math.sin(a) * r, 0, -1, 0);
        }
        for (int k = 0; k < seg; k++) {
            b.tri(bc, ring + (k + 1) % seg, ring + k);
        }
        return b.done();
    }

    private static Mesh wedge() {
        B b = new B();
        float h = 0.5f;
        // x left/right, y up, z front/back; ramp rises toward +z
        // bottom
        int a = b.vert(-h, -h, -h, 0, -1, 0);
        int c = b.vert(h, -h, -h, 0, -1, 0);
        int d = b.vert(h, -h, h, 0, -1, 0);
        int e = b.vert(-h, -h, h, 0, -1, 0);
        b.quad(a, e, d, c);
        // vertical back (z=-h)
        a = b.vert(-h, -h, -h, 0, 0, -1);
        c = b.vert(h, -h, -h, 0, 0, -1);
        d = b.vert(h, h, -h, 0, 0, -1);
        e = b.vert(-h, h, -h, 0, 0, -1);
        b.quad(a, c, d, e);
        // slanted top from (y=+h,z=-h) down to (y=-h,z=+h)
        float nx = 0, ny = (float) (1 / Math.sqrt(2)), nz = (float) (1 / Math.sqrt(2));
        a = b.vert(-h, h, -h, nx, ny, nz);
        c = b.vert(h, h, -h, nx, ny, nz);
        d = b.vert(h, -h, h, nx, ny, nz);
        e = b.vert(-h, -h, h, nx, ny, nz);
        b.quad(a, c, d, e);
        // side x=+h
        a = b.vert(h, -h, -h, 1, 0, 0);
        c = b.vert(h, -h, h, 1, 0, 0);
        d = b.vert(h, h, -h, 1, 0, 0);
        b.tri(a, c, d);
        // side x=-h
        a = b.vert(-h, -h, -h, -1, 0, 0);
        c = b.vert(-h, -h, h, -1, 0, 0);
        d = b.vert(-h, h, -h, -1, 0, 0);
        b.tri(a, d, c);
        return b.done();
    }

    private static Mesh torus() {
        B b = new B();
        int major = 24, minor = 14;
        float R = 0.38f, r = 0.15f;
        int base = b.v.size() / 6;
        for (int i = 0; i <= major; i++) {
            double u = 2 * Math.PI * i / major;
            float cu = (float) Math.cos(u), su = (float) Math.sin(u);
            for (int j = 0; j <= minor; j++) {
                double v = 2 * Math.PI * j / minor;
                float cv = (float) Math.cos(v), sv = (float) Math.sin(v);
                float x = (R + r * cv) * cu;
                float y = r * sv;
                float z = (R + r * cv) * su;
                float nx = cv * cu, ny = sv, nz = cv * su;
                b.vert(x, y, z, nx, ny, nz);
            }
        }
        for (int i = 0; i < major; i++) {
            for (int j = 0; j < minor; j++) {
                int a = base + i * (minor + 1) + j;
                int c = a + (minor + 1);
                int d = c + 1;
                int e = a + 1;
                b.quad(a, c, d, e);
            }
        }
        return b.done();
    }

    private static Mesh plane() {
        B b = new B();
        float h = 0.5f;
        int a = b.vert(-h, 0, -h, 0, 1, 0);
        int c = b.vert(h, 0, -h, 0, 1, 0);
        int d = b.vert(h, 0, h, 0, 1, 0);
        int e = b.vert(-h, 0, h, 0, 1, 0);
        b.quad(a, e, d, c);
        return b.done();
    }

    private static Mesh pyramid() {
        B b = new B();
        float h = 0.5f;
        // base
        int a = b.vert(-h, -h, -h, 0, -1, 0);
        int c = b.vert(h, -h, -h, 0, -1, 0);
        int d = b.vert(h, -h, h, 0, -1, 0);
        int e = b.vert(-h, -h, h, 0, -1, 0);
        b.quad(a, e, d, c);
        // four side triangles, each with a face normal
        float ny = (float) (1 / Math.sqrt(3));
        float n = (float) (1 / Math.sqrt(3));
        // front (+z)
        a = b.vert(-h, -h, h, 0, ny, n);
        c = b.vert(h, -h, h, 0, ny, n);
        d = b.vert(0, h, 0, 0, ny, n);
        b.tri(a, c, d);
        // back (-z)
        a = b.vert(h, -h, -h, 0, ny, -n);
        c = b.vert(-h, -h, -h, 0, ny, -n);
        d = b.vert(0, h, 0, 0, ny, -n);
        b.tri(a, c, d);
        // right (+x)
        a = b.vert(h, -h, h, n, ny, 0);
        c = b.vert(h, -h, -h, n, ny, 0);
        d = b.vert(0, h, 0, n, ny, 0);
        b.tri(a, c, d);
        // left (-x)
        a = b.vert(-h, -h, -h, -n, ny, 0);
        c = b.vert(-h, -h, h, -n, ny, 0);
        d = b.vert(0, h, 0, -n, ny, 0);
        b.tri(a, c, d);
        return b.done();
    }
}
