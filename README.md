# NexusWorks Open

A from-scratch Android 3D editor and game maker, built to feel like the NexusWorks app:
orbit camera, add primitives, one-tap prefabs (House, Tree, Car, Person, Table, Castle,
Skyscraper, Road, Rocket), Move/Rotate/Scale modes, colours, physics play-test,
undo/redo, JSON save/load and OBJ export — all in pure Java + OpenGL ES 2.0, no native
library and no assets.

## Build

```bash
./build.sh          # needs aapt2, javac, d8, zip, apksigner, keytool and android.jar API 35
```

Output: `dist/nexusworks-open.apk`.

GitHub Actions builds every push and publishes the APK to the rolling
`latest` release.

## Controls

- **Camera**: drag to orbit, pinch to zoom, two-finger drag to pan, tap an object to select.
- **Move / Rotate / Scale**: drag with one finger to edit the selected object
  (in Scale mode, pinch scales the object).
- **+ Add**: Cube, Sphere, Cylinder, Cone, Wedge, Torus, Plane, Pyramid.
- **Build**: prefab models placed at the camera target.
- **Colour / Physics / Duplicate / Delete**: act on the selected object.
- **Play**: physics play-test; objects with Physics enabled fall and bounce,
  Stop restores the scene.
- **Save / Load**: `files/scene.json` inside the app's data folder.
- **Export OBJ**: writes to `Android/data/com.nexusworks.nexusworks/files/export/`.

Select **Ground** in the object list (tap it in the viewport) to keep it from being exported.
