package com.strada.game.graphics;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.opengl.GLES30;
import android.opengl.GLSurfaceView;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;

import com.strada.game.engine.GameEngine;
import com.strada.game.ui.HUD;
import com.strada.game.vehicle.VehicleState;
import com.strada.game.world.Route;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * OpenGL ES 3.0 backend. Draws the analytic road and streamed terrain, the sky,
 * and the player's car (loaded from the original STR1 vehicle format) with the
 * fixed-step simulation advanced in the same callback.
 */
public final class GlesRenderer implements GLSurfaceView.Renderer, Renderer {
    private static final String TAG = "StradaGLES";

    private final Context context;
    private final GameEngine engine;
    private final HUD hud;
    private final Camera camera = new Camera();
    private final float[] identity = Mat4.identity();
    private final double[] scratch = new double[3];

    private ShaderProgram colorProgram;
    private ShaderProgram carProgram;
    private ShaderProgram terrainProgram;
    private ShaderProgram alphaProgram;
    private Mesh blobMesh;
    private final com.strada.game.world.SmokeSystem smoke = new com.strada.game.world.SmokeSystem();
    private TextureManager textures;
    private int groundTexture;
    private int rockTexture;
    private int beadsTexture;
    private int carFieldsTexture;
    private int slateTexture;
    private int terrainChipTexture;
    private int boscoTex;
    private ModelLoader.CarModel car;
    private int carId = -1;
    private long lastFrame;
    private volatile boolean paused;
    private int width, height;
    // Post-processing targets: multisampled scene FBO blitted to a texture,
    // then a fullscreen ACES/vignette pass. Falls back to direct rendering
    // if FBO creation fails on a driver.
    private int sceneFboMs, sceneFboTex, sceneColorRb, sceneDepthRb, sceneTexture;
    private ShaderProgram postProgram;
    private Mesh postQuad;
    private boolean postReady;
    // Shadow mapping: player-following depth map from the sun (size by fidelity).
    private static final int SHADOW_SIZE = 2048;
    private int shadowSize = SHADOW_SIZE;
    private int effWidth, effHeight;
    private float blurAmount, thermalScale = 1f;
    private int thermalFrameCounter;
    private int shadowFbo, shadowTexture;
    private ShaderProgram depthProgram;
    private boolean shadowReady;
    private final float[] lightView = Mat4.identity();
    private final float[] lightProj = Mat4.identity();
    final float[] lightVP = Mat4.identity();
    private volatile boolean photoMode;
    private volatile boolean captureRequested;
    private int cameraModeBeforePhoto;

    private static final float[][] PAINT = {
        {.384f, .416f, .463f}, {.671f, .118f, .039f}, {.055f, .318f, .282f},
        {.72f, .68f, .62f}, {.25f, .38f, .58f}, {.55f, .48f, .30f},
        {.55f, .85f, 1f}, // trial ghost
    };

    private com.strada.game.save.SettingsManager settings;

    public GlesRenderer(Context context, GameEngine engine, HUD hud) {
        this.context = context;
        this.engine = engine;
        this.hud = hud;
        settings = new com.strada.game.save.SettingsManager(context);
        if (engine.trial) loadGhost();
    }

    // rolling.js wheel profile table (lip, half-width, spoke count) by variant.
    private static final float[][] WHEEL_PROFILE = {
            {.262f, .145f, 5}, {.273f, .147f, 7}, {.221f, .128f, 5},
            {.235f, .126f, 5}, {.243f, .139f, 6}, {.188f, .111f, 12}};
    private static final int[][] GRID_DESIGNS = {
            {0, 0, 0}, {2, 0, 2}, {1, 2, 1}, {3, 0, 2}, {1, 0, 3}, {3, 2, 3}};

    /** Spoke-coverage blur from rolling.js coverage(). */
    private static float wheelCoverage(double speed, double radius, double count, boolean split) {
        double half = .00364 * Math.abs(speed) * count / Math.max(.01, radius);
        if (half < .04) return 0;
        if (half >= Math.PI) return .93f;
        double fundamental = Math.sin(half) / half;
        double forks = split ? .64 + .36 * Math.max(0, Math.cos(half)) : 1;
        return (float) (.93 * (1 - fundamental * forks));
    }

    private void loadGhost() {
        try {
            java.io.File file = new File(context.getFilesDir(), "ghost.csv");
            if (!file.exists()) return;
            java.util.List<double[]> samples = new java.util.ArrayList<>();
            for (String line : java.nio.file.Files.readAllLines(file.toPath())) {
                String[] parts = line.split(",");
                if (parts.length == 4) {
                    samples.add(new double[]{
                            Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                            Double.parseDouble(parts[2]), Double.parseDouble(parts[3])});
                }
            }
            if (!samples.isEmpty()) engine.setGhost(samples);
        } catch (Exception e) {
            Log.w(TAG, "Ghost load failed", e);
        }
    }

    private void saveGhost() {
        try {
            java.nio.file.Files.write(
                    new File(context.getFilesDir(), "ghost.csv").toPath(),
                    engine.recordingCsv().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            engine.setGhost(engine.recordingCopy());
        } catch (Exception e) {
            Log.w(TAG, "Ghost save failed", e);
        }
    }

    @Override public String backend() { return "OpenGL ES 3.0"; }
    @Override public boolean available() { return true; }

    public void setPaused(boolean paused) {
        this.paused = paused;
        if (!paused) lastFrame = 0;
    }

    public void cycleCamera() { camera.cycle(); }

    /** Enters/leaves photo mode: orbit camera, frozen simulation. */
    public void setPhotoMode(boolean on) {
        if (on == photoMode) return;
        photoMode = on;
        if (on) {
            cameraModeBeforePhoto = camera.mode();
            camera.setMode(Camera.PHOTO_ORBIT);
        } else {
            camera.setMode(cameraModeBeforePhoto);
        }
    }

    public boolean photoMode() { return photoMode; }

    /** Requests a still capture on the next rendered frame. */
    public void requestCapture() { captureRequested = true; }

    private void capturePhoto() {
        if (width <= 0 || height <= 0) return;
        IntBuffer buffer = IntBuffer.allocate(width * height);
        GLES30.glReadPixels(0, 0, width, height, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buffer);
        byte[] pixels = new byte[width * height * 4];
        buffer.rewind();
        byte[] raw = new byte[width * height * 4];
        java.nio.ByteBuffer.wrap(raw).asIntBuffer().put(buffer.array());
        int rowBytes = width * 4;
        for (int y = 0; y < height; y++) {
            System.arraycopy(raw, y * rowBytes, pixels, (height - 1 - y) * rowBytes, rowBytes);
        }
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels));

        String name = "strada-photo-" + System.currentTimeMillis() + ".jpg";
        boolean saved = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
                values.put(MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_DCIM + "/Strada");
                android.net.Uri uri = context.getContentResolver().insert(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
                if (uri != null) {
                    try (OutputStream out = context.getContentResolver().openOutputStream(uri)) {
                        saved = out != null && bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
                    }
                }
            } else {
                File dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES);
                if (dir != null) {
                    if (!dir.exists()) dir.mkdirs();
                    try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
                        saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Photo save failed", e);
        }
        bitmap.recycle();
        final boolean ok = saved;
        engine.audio.cuePhoto();
        hud.post(() -> Toast.makeText(context,
                ok ? "Photo saved to gallery" : "Photo save failed",
                Toast.LENGTH_SHORT).show());
        if (ok) Log.i(TAG, "Saved photo " + name);
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES30.glClearColor(.32f, .36f, .40f, 1f);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDisable(GLES30.GL_CULL_FACE);
        // A recreated surface (rotation, backgrounding) arrives with a fresh GL
        // context: every handle from the previous context is dead. Drop the old
        // programs/meshes and force a car reload instead of drawing stale VAOs.
        disposeGlObjects();
        car = null;
        carId = -1;
        try {
            colorProgram = new ShaderProgram(WORLD_VERTEX, WORLD_FRAGMENT);
        } catch (RuntimeException e) {
            Log.e(TAG, "World shader failed; rendering is disabled for this surface", e);
            colorProgram = null;
        }
        try {
            carProgram = new ShaderProgram(MotorShader.VERTEX, MotorShader.FRAGMENT);
        } catch (RuntimeException e) {
            Log.e(TAG, "Car shader failed; car will not be drawn", e);
            carProgram = null;
        }
        try {
            terrainProgram = new ShaderProgram(HillShader.VERTEX, HillShader.FRAGMENT);
            textures = new TextureManager(context.getAssets());
            groundTexture = textures.load("textures/fields.png");
            rockTexture = textures.load("textures/schist.png");
            beadsTexture = textures.load("textures/beads.png");
            carFieldsTexture = groundTexture;
            slateTexture = textures.load("textures/slate.png");
            terrainChipTexture = textures.load("textures/chip.png");
            boscoTex = uploadBoscoArray(context.getAssets());
            engine.world.rocks.boscoTexture = boscoTex;
        } catch (RuntimeException | java.io.IOException e) {
            Log.e(TAG, "Terrain textures unavailable; falling back to vertex colours", e);
            terrainProgram = null;
            groundTexture = 0;
            rockTexture = 0;
        }
        try {
            alphaProgram = new ShaderProgram(ALPHA_VERTEX, ALPHA_FRAGMENT);
            blobMesh = buildBlobMesh();
            smoke.init();
        } catch (RuntimeException e) {
            Log.e(TAG, "Alpha/shadow/smoke unavailable", e);
            alphaProgram = null;
            blobMesh = null;
        }
        createShadowTarget();
        engine.world.init(context.getAssets());
        try {
            engine.world.environment.setStyle(new com.strada.game.save.SettingsManager(context).sky());
        } catch (RuntimeException ignored) {
            engine.world.environment.setStyle(1);
        }
        loadCar(engine.player().carId);
    }

    /** Deletes GL objects owned by this renderer; safe with null fields. */
    private void disposeGlObjects() {
        try {
            if (colorProgram != null) colorProgram.dispose();
        } catch (RuntimeException ignored) { }
        try {
            if (carProgram != null) carProgram.dispose();
        } catch (RuntimeException ignored) { }
        colorProgram = null;
        carProgram = null;
        try {
            if (terrainProgram != null) terrainProgram.dispose();
        } catch (RuntimeException ignored) { }
        terrainProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        groundTexture = 0;
        rockTexture = 0;
        beadsTexture = 0;
        carFieldsTexture = 0;
        slateTexture = 0;
        terrainChipTexture = 0;
        if (boscoTex != 0) GLES30.glDeleteTextures(1, new int[]{boscoTex}, 0);
        boscoTex = 0;
        if (car != null) {
            try {
                car.body.mesh.dispose();
                car.wheel.mesh.dispose();
                if (car.calipers != null) for (Mesh m : car.calipers) if (m != null) m.dispose();
            } catch (RuntimeException ignored) { }
            car = null;
        }
        try {
            if (alphaProgram != null) alphaProgram.dispose();
        } catch (RuntimeException ignored) { }
        alphaProgram = null;
        if (blobMesh != null) blobMesh.dispose();
        blobMesh = null;
        smoke.dispose();
        try {
            deletePostTargets();
        } catch (RuntimeException ignored) { }
        try {
            deleteCaptureTargets();
        } catch (RuntimeException ignored) { }
        try {
            if (postProgram != null) postProgram.dispose();
        } catch (RuntimeException ignored) { }
        postProgram = null;
        if (postQuad != null) postQuad.dispose();
        postQuad = null;
        postReady = false;
        try {
            if (shadowFbo != 0) GLES30.glDeleteFramebuffers(1, new int[]{shadowFbo}, 0);
            if (shadowTexture != 0) GLES30.glDeleteTextures(1, new int[]{shadowTexture}, 0);
        } catch (RuntimeException ignored) { }
        shadowFbo = 0;
        shadowTexture = 0;
        shadowReady = false;
        try {
            if (depthProgram != null) depthProgram.dispose();
        } catch (RuntimeException ignored) { }
        depthProgram = null;
        for (ModelLoader.CarModel traffic : trafficModels.values()) {
            try {
                traffic.body.mesh.dispose();
                traffic.wheel.mesh.dispose();
                if (traffic.calipers != null) for (Mesh m : traffic.calipers) if (m != null) m.dispose();
            } catch (RuntimeException ignored) { }
        }
        trafficModels.clear();
        for (ModelLoader.CarModel rival : rivalModels.values()) {
            try {
                rival.body.mesh.dispose();
                rival.wheel.mesh.dispose();
                if (rival.calipers != null) for (Mesh m : rival.calipers) if (m != null) m.dispose();
            } catch (RuntimeException ignored) { }
        }
        rivalModels.clear();
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        this.width = width;
        this.height = height;
        engine.world.viewportHeight = height;
        GLES30.glViewport(0, 0, width, height);
        camera.setAspect((float) width / Math.max(1, height));
        createPostTargets(width, height);
    }

    private void createPostTargets(int w, int h) {
        deletePostTargets();
        postReady = false;
        if (w <= 0 || h <= 0) return;
        effWidth = Math.max(160, Math.round(w * thermalScale));
        effHeight = Math.max(90, Math.round(h * thermalScale));
        w = effWidth;
        h = effHeight;
        try {
            if (postProgram == null) postProgram = new ShaderProgram(POST_VERTEX, POST_FRAGMENT);
            if (postQuad == null) {
                postQuad = new Mesh(new float[]{-1, -1, 0, 3, -1, 0, -1, 3, 0},
                        new int[]{0, 1, 2}, new int[]{0}, new int[]{3});
            }
            int[] texture = new int[1];
            GLES30.glGenTextures(1, texture, 0);
            sceneTexture = texture[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTexture);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
                    GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);

            int[] fbo = new int[1];
            GLES30.glGenFramebuffers(1, fbo, 0);
            sceneFboTex = fbo[0];
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFboTex);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, sceneTexture, 0);

            int[] renderbuffers = new int[2];
            GLES30.glGenRenderbuffers(2, renderbuffers, 0);
            sceneColorRb = renderbuffers[0];
            sceneDepthRb = renderbuffers[1];
            int samples = engine.config.quality == 0 ? 2 : 4;
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, sceneColorRb);
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples,
                    GLES30.GL_RGBA8, w, h);
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, sceneDepthRb);
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, samples,
                    GLES30.GL_DEPTH_COMPONENT24, w, h);

            int[] msFbo = new int[1];
            GLES30.glGenFramebuffers(1, msFbo, 0);
            sceneFboMs = msFbo[0];
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFboMs);
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_RENDERBUFFER, sceneColorRb);
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                    GLES30.GL_RENDERBUFFER, sceneDepthRb);

            int status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            postReady = status == GLES30.GL_FRAMEBUFFER_COMPLETE;
            if (!postReady) {
                Log.e(TAG, "Post-processing FBO incomplete: " + Integer.toHexString(status));
                deletePostTargets();
            }
        } catch (RuntimeException e) {
            Log.e(TAG, "Post-processing setup failed; rendering direct", e);
            postReady = false;
            deletePostTargets();
        }
    }

    private void deletePostTargets() {
        if (sceneFboMs != 0) GLES30.glDeleteFramebuffers(1, new int[]{sceneFboMs}, 0);
        if (sceneFboTex != 0) GLES30.glDeleteFramebuffers(1, new int[]{sceneFboTex}, 0);
        if (sceneColorRb != 0) GLES30.glDeleteRenderbuffers(1, new int[]{sceneColorRb}, 0);
        if (sceneDepthRb != 0) GLES30.glDeleteRenderbuffers(1, new int[]{sceneDepthRb}, 0);
        if (sceneTexture != 0) GLES30.glDeleteTextures(1, new int[]{sceneTexture}, 0);
        sceneFboMs = sceneFboTex = sceneColorRb = sceneDepthRb = sceneTexture = 0;
    }

    private void createShadowTarget() {
        shadowReady = false;
        shadowSize = engine.config.quality == 0 ? 1024 : SHADOW_SIZE;
        try {
            if (depthProgram == null) depthProgram = new ShaderProgram(DEPTH_VERTEX, DEPTH_FRAGMENT);
            int[] texture = new int[1];
            GLES30.glGenTextures(1, texture, 0);
            shadowTexture = texture[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTexture);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_DEPTH_COMPONENT24,
                    shadowSize, shadowSize, 0, GLES30.GL_DEPTH_COMPONENT, GLES30.GL_UNSIGNED_INT, null);
            int[] fbo = new int[1];
            GLES30.glGenFramebuffers(1, fbo, 0);
            shadowFbo = fbo[0];
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                    GLES30.GL_TEXTURE_2D, shadowTexture, 0);
            int status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            shadowReady = status == GLES30.GL_FRAMEBUFFER_COMPLETE;
            if (!shadowReady) Log.e(TAG, "Shadow FBO incomplete: " + Integer.toHexString(status));
        } catch (RuntimeException e) {
            Log.e(TAG, "Shadow setup failed; shadows disabled", e);
            shadowReady = false;
        }
        engine.world.shadowEnabled = shadowReady;
        engine.world.lightVP = lightVP;
    }

    private void renderShadows(VehicleState p) {
        if (!shadowReady || depthProgram == null) return;
        Route.roadPoint(p.d, p.l, 0, scratch);
        // Snap the shadow camera target to a 1 m grid to reduce swimming.
        float tx = Math.round((float) scratch[0]);
        float tz = Math.round((float) scratch[2]);
        float ty = (float) scratch[1];
        float[] sun = engine.world.environment.light.sunDir;
        float[] lightPos = {tx + sun[0] * 170, ty + sun[1] * 170, tz + sun[2] * 170};
        float[] target = {tx, ty, tz};
        float[] up = sun[1] > .95f ? new float[]{1, 0, 0} : new float[]{0, 1, 0};
        Mat4.lookAt(lightView, lightPos, target, up);
        Mat4.ortho(lightProj, -95, 95, -95, 95, 20, 420);
        Mat4.multiply(lightVP, lightProj, lightView);

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, shadowFbo);
        GLES30.glViewport(0, 0, shadowSize, shadowSize);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthMask(true);
        GLES30.glClearDepthf(1f);
        GLES30.glClear(GLES30.GL_DEPTH_BUFFER_BIT);
        depthProgram.use();
        depthProgram.setMatrix4("uLightVP", lightVP);
        engine.world.drawDepthCasters(depthProgram, lightVP, p.d);
        drawVehicleDepthCasters(p);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
    }

    private void drawVehicleDepthCasters(VehicleState p) {
        if (car != null && camera.mode() < 4) {
            Route.roadPoint(p.d, p.l, 0, scratch);
            drawVehicleDepth(car, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                    (float) (Route.heading(p.d) + p.yaw), (float) p.pitch, (float) p.roll,
                    (float) p.steer, (float) p.frontWheel, (float) p.rearWheel);
        }
        for (com.strada.game.vehicle.TrafficSystem.Car c : engine.traffic.cars()) {
            if (Math.abs(c.d - p.d) > 800 || c.d < 0) continue;
            ModelLoader.CarModel model = trafficModel(c.model);
            if (model == null) continue;
            Route.roadPoint(c.d, c.l, 0, scratch);
            float h = (float) Route.heading(c.d) + (c.oncoming ? (float) Math.PI : 0f);
            drawVehicleDepth(model, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                    h, 0f, 0f, 0f, (float) c.spin, (float) c.spin);
        }
    }

    private void drawVehicleDepth(ModelLoader.CarModel model,
                                  float x, float y, float z, float heading,
                                  float pitch, float roll, float steer,
                                  float spinFront, float spinRear) {
        float[] matrix = Mat4.identity();
        Mat4.translate(matrix, x, y, z);
        Mat4.rotateY(matrix, -heading);
        Mat4.rotateX(matrix, pitch);
        Mat4.rotateZ(matrix, roll);
        float[] mvp = Mat4.identity();
        Mat4.multiply(mvp, lightVP, matrix);
        depthProgram.setMatrix4("uLightVP", mvp);
        model.body.mesh.draw();
        for (int axle = 0; axle < 2; axle++) {
            boolean front = axle == 0;
            float axleZ = (float) (front ? model.front : model.rear);
            float radius = (float) (front ? model.frontRadius : model.radius);
            float spin = front ? spinFront : spinRear;
            for (int side = -1; side <= 1; side += 2) {
                float[] wheel = Mat4.identity();
                Mat4.translate(wheel, side * model.offset, radius, axleZ);
                if (front) Mat4.rotateY(wheel, -steer);
                Mat4.rotateX(wheel, -spin);
                Mat4.scale(wheel, side, radius / model.radius, side * radius / model.radius);
                float[] wheelModel = Mat4.identity();
                Mat4.multiply(wheelModel, matrix, wheel);
                Mat4.multiply(mvp, lightVP, wheelModel);
                depthProgram.setMatrix4("uLightVP", mvp);
                model.wheel.mesh.draw();
            }
        }
        depthProgram.setMatrix4("uLightVP", lightVP);
    }

    /** Thermal-aware render scale (N7): shrink the scene FBO under heat. */
    private java.lang.reflect.Method thermalStatusMethod;
    private boolean thermalMethodTried;

    private void updateThermalScale() {
        int status = 0;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) context.getSystemService(android.content.Context.POWER_SERVICE);
            if (pm != null) {
                if (!thermalMethodTried) {
                    thermalMethodTried = true;
                    try {
                        thermalStatusMethod = pm.getClass().getMethod("getCurrentThermalStatus");
                    } catch (NoSuchMethodException ignored) { }
                }
                if (thermalStatusMethod != null) {
                    Object r = thermalStatusMethod.invoke(pm);
                    if (r instanceof Number) status = ((Number) r).intValue();
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        float scale = status >= 4 ? .55f : status == 3 ? .7f : status == 2 ? .85f : 1f;
        if (scale != thermalScale) {
            thermalScale = scale;
            createPostTargets(width, height);
        }
    }

    /** Run once (on the GL thread) after the first presented frame. */
    public Runnable onFirstFrame;
    private boolean firstFrameSignaled;

    private android.os.Vibrator vibrator;
    private boolean vibratorTried;

    /** Single-actuator approximation of the original dual-rumble pulse. */
    private void applyVibration(int amplitude) {
        try {
            if (!vibratorTried) {
                vibratorTried = true;
                vibrator = (android.os.Vibrator) context.getSystemService(android.content.Context.VIBRATOR_SERVICE);
            }
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(android.os.VibrationEffect.createOneShot(63, amplitude));
            }
        } catch (RuntimeException ignored) { }
    }

    // Capture targets for road mirror (R6) and paint cube probe (R7).
    private int mirrorFbo, mirrorTex, mirrorDepthRb, cubeFbo, cubeTex, cubeDepthRb;
    private int captureW, captureH, cubeSize;
    private boolean captureReady, probeReady;
    private int probeStep, probeCarId = -1;
    private double probeStampD = -10000;
    private int frameCount;
    private static final int[] PROBE_SEQ = {2, 4, 0, 5, 2, 1, 4, 3};

    private void ensureCaptureTargets() {
        int mw = Math.max(160, (effWidth > 0 ? effWidth : width) / 2);
        int mh = Math.max(90, (effHeight > 0 ? effHeight : height) / 2);
        int cs = engine.config.quality == 0 ? 192 : engine.config.quality == 2 ? 320 : 256;
        if (captureReady && mw == captureW && mh == captureH && cs == cubeSize) return;
        deleteCaptureTargets();
        captureReady = false;
        try {
            captureW = mw;
            captureH = mh;
            cubeSize = cs;
            int[] tex = new int[1];
            GLES30.glGenTextures(1, tex, 0);
            mirrorTex = tex[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, mirrorTex);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, mw, mh, 0,
                    GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);
            int[] fbo = new int[1];
            GLES30.glGenFramebuffers(1, fbo, 0);
            mirrorFbo = fbo[0];
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, mirrorFbo);
            GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                    GLES30.GL_TEXTURE_2D, mirrorTex, 0);
            int[] rb = new int[1];
            GLES30.glGenRenderbuffers(1, rb, 0);
            mirrorDepthRb = rb[0];
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, mirrorDepthRb);
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, mw, mh);
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                    GLES30.GL_RENDERBUFFER, mirrorDepthRb);
            boolean ok = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE;

            GLES30.glGenTextures(1, tex, 0);
            cubeTex = tex[0];
            GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, cubeTex);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE);
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_CUBE_MAP, GLES30.GL_TEXTURE_WRAP_R, GLES30.GL_CLAMP_TO_EDGE);
            for (int f = 0; f < 6; f++) {
                GLES30.glTexImage2D(GLES30.GL_TEXTURE_CUBE_MAP_POSITIVE_X + f, 0, GLES30.GL_RGBA8,
                        cs, cs, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null);
            }
            GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, 0);
            GLES30.glGenFramebuffers(1, fbo, 0);
            cubeFbo = fbo[0];
            GLES30.glGenRenderbuffers(1, rb, 0);
            cubeDepthRb = rb[0];
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, cubeDepthRb);
            GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, cs, cs);
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
            captureReady = ok;
            probeReady = false;
        } catch (RuntimeException e) {
            Log.e(TAG, "Capture targets unavailable", e);
            captureReady = false;
            deleteCaptureTargets();
        }
    }

    private void deleteCaptureTargets() {
        if (mirrorFbo != 0) GLES30.glDeleteFramebuffers(1, new int[]{mirrorFbo}, 0);
        if (cubeFbo != 0) GLES30.glDeleteFramebuffers(1, new int[]{cubeFbo}, 0);
        if (mirrorDepthRb != 0) GLES30.glDeleteRenderbuffers(1, new int[]{mirrorDepthRb}, 0);
        if (cubeDepthRb != 0) GLES30.glDeleteRenderbuffers(1, new int[]{cubeDepthRb}, 0);
        if (mirrorTex != 0) GLES30.glDeleteTextures(1, new int[]{mirrorTex}, 0);
        if (cubeTex != 0) GLES30.glDeleteTextures(1, new int[]{cubeTex}, 0);
        mirrorFbo = cubeFbo = mirrorDepthRb = cubeDepthRb = mirrorTex = cubeTex = 0;
        captureReady = false;
        probeReady = false;
    }

    private void renderCaptures(VehicleState p) {
        ensureCaptureTargets();
        if (!captureReady) return;
        frameCount++;
        boolean moved = !probeReady || probeCarId != p.carId || Math.abs(p.d - probeStampD) > 10;
        if (moved) {
            for (int f = 0; f < 6; f++) renderCubeFace(p, f);
            probeReady = true;
            probeStampD = p.d;
            probeCarId = p.carId;
        } else {
            probeStep = (probeStep + 1) % 8;
            renderCubeFace(p, PROBE_SEQ[probeStep]);
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE7);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, cubeTex);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_CUBE_MAP);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        if ((frameCount & 1) == 0) renderMirror(p);
    }

    private void renderCubeFace(VehicleState p, int face) {
        double[][] dirs = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        double[][] ups = {{0, 1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {0, 1, 0}, {0, 1, 0}};
        double[] carPos = Route.roadPoint(p.d, p.l, 0);
        float[] eye = {(float) carPos[0], (float) (carPos[1] + 1.224), (float) carPos[2]};
        float[] target = {(float) (eye[0] + dirs[face][0]), (float) (eye[1] + dirs[face][1]), (float) (eye[2] + dirs[face][2])};
        float[] up = {(float) ups[face][0], (float) ups[face][1], (float) ups[face][2]};
        float[] view = Mat4.identity();
        Mat4.lookAt(view, eye, target, up);
        float[] proj = Mat4.identity();
        Mat4.perspective(proj, (float) (Math.PI / 2), 1f, .11f, 1300f);
        float[] vp = new float[16];
        Mat4.multiply(vp, proj, view);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, cubeFbo);
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
                GLES30.GL_TEXTURE_CUBE_MAP_POSITIVE_X + face, cubeTex, 0);
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT,
                GLES30.GL_RENDERBUFFER, cubeDepthRb);
        GLES30.glViewport(0, 0, cubeSize, cubeSize);
        float[] fog = engine.world.environment.light.fogColor;
        GLES30.glClearColor(fog[0], fog[1], fog[2], 1f);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        camera.setCaptureOverride(vp, view, proj, eye);
        renderCaptureScene(p);
        camera.clearCaptureOverride();
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
    }

    private void renderMirror(VehicleState p) {
        double h = Route.heading(p.d);
        double grade = Route.grade(p.d), bank = Route.bank(p.d);
        double[] dir = {Math.sin(h), 0, -Math.cos(h)};
        double[] lat = {-dir[2], 0, dir[0]};
        double[] n = {dir[0] * -grade + lat[0] * -bank, 1, dir[2] * -grade + lat[2] * -bank};
        double nl = Math.sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2]);
        n[0] /= nl; n[1] /= nl; n[2] /= nl;
        double[] plane = Route.roadPoint(p.d, 0, 0);
        float[] eye = camera.eye().clone();
        double hh = (eye[0] - plane[0]) * n[0] + (eye[1] - plane[1]) * n[1] + (eye[2] - plane[2]) * n[2];
        if (hh <= .05) return;
        float[] mEye = {(float) (eye[0] - 2 * hh * n[0]), (float) (eye[1] - 2 * hh * n[1]), (float) (eye[2] - 2 * hh * n[2])};
        float[] view = camera.view();
        double[] fwd = {-view[8], -view[9], -view[10]};
        double[] upW = {view[1], view[5], view[9]};
        double fd = fwd[0] * n[0] + fwd[1] * n[1] + fwd[2] * n[2];
        double ud = upW[0] * n[0] + upW[1] * n[1] + upW[2] * n[2];
        float[] refDir = {(float) (fwd[0] - 2 * fd * n[0]), (float) (fwd[1] - 2 * fd * n[1]), (float) (fwd[2] - 2 * fd * n[2])};
        float[] refUp = {(float) (upW[0] - 2 * ud * n[0]), (float) (upW[1] - 2 * ud * n[1]), (float) (upW[2] - 2 * ud * n[2])};
        float[] mTarget = {mEye[0] + refDir[0], mEye[1] + refDir[1], mEye[2] + refDir[2]};
        float[] mView = Mat4.identity();
        Mat4.lookAt(mView, mEye, mTarget, refUp);
        double fovRad = 2 * Math.atan(1.0 / Math.max(.01, camera.projection()[5]));
        float[] mProj = Mat4.identity();
        Mat4.perspective(mProj, (float) (fovRad + Math.toRadians(4)),
                (float) width / Math.max(1, height), Camera.NEAR, Camera.FAR);
        float[] mVP = new float[16];
        Mat4.multiply(mVP, mProj, mView);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, mirrorFbo);
        GLES30.glViewport(0, 0, captureW, captureH);
        float[] fog = engine.world.environment.light.fogColor;
        GLES30.glClearColor(fog[0], fog[1], fog[2], 1f);
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        camera.setCaptureOverride(mVP, mView, mProj, mEye);
        renderCaptureScene(p);
        camera.clearCaptureOverride();
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        engine.world.mirrorTex = mirrorTex;
        engine.world.mirrorVP = mVP;
        engine.world.mirrorReady = true;
    }

    /** Scene subset rendered into mirror/probe targets (road excluded). */
    private void renderCaptureScene(VehicleState p) {
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        GLES30.glDepthMask(true);
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        engine.world.environment.drawSky(camera.view(), camera.projection(), camera.eye(), engine.world.clock);
        GLES30.glEnable(GLES30.GL_DEPTH_TEST);
        if (terrainProgram != null && groundTexture != 0 && rockTexture != 0) {
            engine.world.drawTerrain(terrainProgram, camera.viewProjection(), camera.eye(),
                    groundTexture, rockTexture, slateTexture, terrainChipTexture, boscoTex, p.d, true);
        } else {
            engine.world.drawTerrain(colorProgram, camera.viewProjection(), camera.eye(), 0, 0, 0, 0, 0, p.d, false);
        }
        engine.world.drawScenery(colorProgram, camera.viewProjection(), camera.eye());
        engine.world.drawBridges(camera.viewProjection(), camera.view(), camera.projection(), camera.eye(),
                p.d, (float) p.brakeLight, (float) p.lamps, p.l, (float) p.yaw);
        engine.world.drawTunnels(camera.viewProjection(), camera.eye(), p.d,
                (float) p.brakeLight, (float) p.lamps, p.l, (float) p.yaw);
        engine.world.drawVillages(camera.viewProjection(), camera.eye(), p.d);
        engine.world.drawBasin(colorProgram, camera.viewProjection(), camera.eye(), p.d);
        if (terrainProgram != null) {
            engine.world.drawCrinale(terrainProgram, groundTexture != 0 && rockTexture != 0,
                    groundTexture, rockTexture, camera.viewProjection(), camera.eye(), p.d);
        }
        engine.world.drawLandmarks(camera.viewProjection(), camera.view(), camera.eye(), p.d);
        engine.world.drawTrees(camera.viewProjection(), camera.eye(), p.d);
        engine.world.drawSigns(camera.viewProjection(), camera.eye(), p.d,
                (float) p.lamps, (float) engine.world.weather.wetness, p.l, (float) p.yaw);
        engine.world.drawUnderstory(camera.viewProjection(), camera.eye(), p.d);
        engine.world.drawLeaves(camera.viewProjection(), camera.eye(), p.d,
                p.time, p.vel, p.l, p.wetness, p.wrecked,
                (float) p.brakeLight, (float) p.lamps);
        drawCar(p);
        drawGhost(p);
        drawTraffic();
    }

    private void presentPost() {
        GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, sceneFboMs);
        GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, sceneFboTex);
        int ew = effWidth > 0 ? effWidth : width;
        int eh = effHeight > 0 ? effHeight : height;
        GLES30.glBlitFramebuffer(0, 0, ew, eh, 0, 0, ew, eh,
                GLES30.GL_COLOR_BUFFER_BIT, GLES30.GL_NEAREST);
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
        GLES30.glViewport(0, 0, width, height);
        GLES30.glDisable(GLES30.GL_DEPTH_TEST);
        postProgram.use();
        postProgram.setInt("uTex", 0);
        postProgram.setFloat("uBlur", blurAmount);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, sceneTexture);
        postQuad.draw();
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 1 / 60.0 : Math.min(.1, (now - lastFrame) * 1e-9);
        lastFrame = now;
        if (!paused && !photoMode) engine.advance(now);
        if (settings.hapticsEnabled()) {
            int amp = engine.flushFeedback(System.currentTimeMillis());
            if (amp > 0) applyVibration(amp);
        }
        VehicleState p = engine.player();
        camera.setGlanceInput(engine.input.look(), engine.input.back());
        camera.update(p, dt);
        blurAmount = (photoMode || engine.config.quality == 0) ? 0f
                : (float) (Route.smooth(16, 55, Math.abs(p.vel)) * .45 * (thermalScale < 1f ? .5 : 1.));
        if (++thermalFrameCounter >= 90) {
            thermalFrameCounter = 0;
            updateThermalScale();
        }
        engine.world.proj11 = camera.projection()[5];
        renderShadows(p);
        if (shadowReady) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, shadowTexture);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
        if (!paused && !photoMode) renderCaptures(p);

        if (postReady) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, sceneFboMs);
            GLES30.glViewport(0, 0, effWidth > 0 ? effWidth : width, effHeight > 0 ? effHeight : height);
        }
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT | GLES30.GL_DEPTH_BUFFER_BIT);
        if (colorProgram != null) {
            GLES30.glDisable(GLES30.GL_DEPTH_TEST);
            engine.world.environment.drawSky(camera.view(), camera.projection(), camera.eye(), engine.world.clock);
            GLES30.glEnable(GLES30.GL_DEPTH_TEST);
            engine.world.drawRoad(camera.viewProjection(), camera.eye(), p.d,
                    engine.world.clock, (float) engine.world.weather.wetness,
                    (float) engine.world.weather.rain, (float) Route.tunnelShade(p.d),
                    (engine.trial || engine.race) ? 1f : 0f,
                    (float) p.brakeLight, (float) p.lamps, p.l, (float) p.yaw);
            if (terrainProgram != null && groundTexture != 0 && rockTexture != 0) {
                engine.world.drawTerrain(terrainProgram, camera.viewProjection(), camera.eye(),
                        groundTexture, rockTexture, slateTexture, terrainChipTexture, boscoTex, p.d, true);
            } else {
                engine.world.drawTerrain(colorProgram, camera.viewProjection(), camera.eye(), 0, 0, 0, 0, 0, p.d, false);
            }
            engine.world.drawScenery(colorProgram, camera.viewProjection(), camera.eye());
            engine.world.drawBridges(camera.viewProjection(), camera.view(), camera.projection(), camera.eye(),
                    p.d, (float) p.brakeLight, (float) p.lamps, p.l, (float) p.yaw);
            engine.world.drawTunnels(camera.viewProjection(), camera.eye(), p.d,
                    (float) p.brakeLight, (float) p.lamps, p.l, (float) p.yaw);
            engine.world.drawVillages(camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawBasin(colorProgram, camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawStones(colorProgram, camera.viewProjection(), camera.eye(), p.d);
            boolean orbitView = camera.mode() == Camera.PHOTO_ORBIT;
            engine.world.drawRocks(camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawIvy(camera.viewProjection(), camera.eye(), p.d, orbitView);
            engine.world.drawLandmarks(camera.viewProjection(), camera.view(), camera.eye(), p.d);
            engine.world.drawUnderstory(camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawCreek(camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawTrees(camera.viewProjection(), camera.eye(), p.d);
            engine.world.drawSprigs(camera.viewProjection(), camera.eye(), p.d, orbitView);
            engine.world.drawSigns(camera.viewProjection(), camera.eye(), p.d,
                    (float) p.lamps, (float) engine.world.weather.wetness, p.l, (float) p.yaw);
            engine.world.drawLeaves(camera.viewProjection(), camera.eye(), p.d,
                    p.time, p.vel, p.l, p.wetness, p.wrecked,
                    (float) p.brakeLight, (float) p.lamps);
            if (terrainProgram != null) {
                boolean textured = groundTexture != 0 && rockTexture != 0;
                engine.world.drawCrinale(terrainProgram, textured, groundTexture, rockTexture,
                        camera.viewProjection(), camera.eye(), p.d);
            }
            engine.world.drawRain(colorProgram, camera.viewProjection(), camera.eye());
        }
        drawBlobs(p);
        drawCar(p);
        if (camera.mode() >= 4) drawCockpit(p);
        drawGhost(p);
        drawTraffic();
        drawSmoke(p);
        engine.world.drawWaterFX(camera.viewProjection(), camera.eye(), p.d);
        drawContactTrails(p);
        engine.world.drawDebris(camera.viewProjection(), camera.eye());
        if (shadowReady) {
            GLES30.glActiveTexture(GLES30.GL_TEXTURE2);
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
        }
        if (postReady) presentPost();
        if (!firstFrameSignaled) {
            firstFrameSignaled = true;
            if (onFirstFrame != null) onFirstFrame.run();
        }
        if (captureRequested) {
            captureRequested = false;
            capturePhoto();
        }

        hud.update(p.kmh(), p.gear, p.rpm, p.maxRPM(), p.d / Route.LENGTH,
                engine.config.mph, hudText(p));
    }

    private boolean trialBestHandled;
    private boolean trialNewBest;

    /** Trial split/finish message wins; otherwise ride warnings. */
    private String hudText(VehicleState p) {
        if (engine.race) {
            String race = engine.raceHudMessage();
            if (race != null) return race;
        }
        if (engine.trial) {
            if (!engine.trialFinished) {
                trialBestHandled = false;
                trialNewBest = false;
            } else if (!trialBestHandled) {
                trialBestHandled = true;
                try {
                    com.strada.game.save.SettingsManager settings =
                            new com.strada.game.save.SettingsManager(context);
                    double best = settings.bestTrial();
                    if (best <= 0 || engine.finishTime < best) {
                        settings.setBestTrial(engine.finishTime);
                        trialNewBest = true;
                        saveGhost();
                    }
                } catch (RuntimeException e) {
                    Log.w(TAG, "Could not persist best trial time", e);
                }
            }
            String trial = engine.trialHudMessage();
            if (trial != null) {
                if (engine.trialFinished) {
                    if (trialNewBest) return trial + "  NEW BEST";
                    try {
                        double best = new com.strada.game.save.SettingsManager(context).bestTrial();
                        if (best > 0) return trial + "  BEST " + Route.timeStr(best);
                    } catch (RuntimeException ignored) { }
                }
                return trial;
            }
        }
        return warningFor(p);
    }

    private static final String[] WHEEL_LABELS = {"Front left", "Front right", "Rear left", "Rear right"};
    private boolean brakeHot;

    /** casing.js tyreMessage: burst corners by name, else lowest-pressure wheel. */
    private static String tyreMessage(VehicleState p) {
        VehicleState.Ride ride = p.ride;
        if (ride == null || ride.wheels == null) return null;
        int low = -1, count = 0, index = 0;
        for (int i = 0; i < 4; i++) {
            VehicleState.Wheel w = ride.wheels[i];
            if (w == null) continue;
            if (w.burst) { index = i; count++; }
            else if (w.pressure < .81 && (low < 0 || w.pressure < ride.wheels[low].pressure)) low = i;
        }
        if (count > 0) return count == 1 ? WHEEL_LABELS[index] + " tyre burst" : count + " tyres burst";
        return low >= 0 ? WHEEL_LABELS[low] + " losing pressure" : null;
    }

    /** hud.js note priority: recovering > tyre > brake temperature > engine/wheel damage. */
    private String warningFor(VehicleState p) {
        if (p.wrecked) {
            long secs = Math.max(1, (long) Math.ceil(
                    com.strada.game.engine.Incident.timeToRepair(p, false, false)));
            return "Recovering in " + secs + " s";
        }
        String tyre = tyreMessage(p);
        if (tyre != null) return tyre.toUpperCase(java.util.Locale.ROOT);
        if (p.ride != null) {
            double fade = Math.max(p.ride.frontFade, p.ride.rearFade);
            brakeHot = fade > (brakeHot ? .054 : .124);
        }
        if (brakeHot) return "BRAKE TEMPERATURE HIGH";
        if (p.engineDamage > .27) return "ENGINE DAMAGE";
        if (p.ride != null) {
            for (int i = 0; i < 4; i++) {
                if (p.tyreDamage[i] > .38) return "WHEEL DAMAGE";
            }
        }
        return null;
    }

    private void loadCar(int id) {
        if (id == carId) return;
        carId = id;
        try {
            car = ModelLoader.loadCar(context.getAssets(), "models/" + id + ".car");
        } catch (Exception e) {
            Log.e(TAG, "Failed to load vehicle model " + id, e);
            car = null;
        }
    }

    private void drawCar(VehicleState p) {
        // Driver camera sits inside the body shell; drawing it would clip
        // through the hood/interior. Hide the player's car in that view
        // until the cockpit interior mesh is ported.
        if (camera.mode() >= 4) return;
        if (car == null || carProgram == null) return;
        if (p.carId != carId) loadCar(p.carId);
        if (car == null) return;

        Route.roadPoint(p.d, p.l, 0, scratch);
        float h = (float) (Route.heading(p.d) + p.yaw);
        int paintIndex = Math.max(0, Math.min(PAINT.length - 1, p.carId));
        // Body damage dulls the paint (visual-only; handling damage is physics).
        float paintScale = (float) Math.max(.45, 1 - .5 * p.damage);
        float[] coach = {settings.designLivery(), settings.designFinish(), settings.designRim(), p.carId};
        float distress = Math.max(0f, Math.min(1f, (float) ((p.bodyWear - .15) * 1.8)));
        float[] heat = new float[4];
        if (p.ride != null) for (int i = 0; i < 4; i++) heat[i] = (float) p.ride.wheels[i].rotorGlow;
        double fVel = p.vel * (1 - .073 * p.abs + .08 * p.tcs);
        double rVel = p.vel * (1 - .075 * p.abs + .081 * p.tcs) * (1 - p.hand);
        float[] prof = WHEEL_PROFILE[Math.max(0, Math.min(5, p.carId))];
        boolean split = p.carId == 0 || p.carId == 1;
        float motionF = wheelCoverage(fVel, car.frontRadius, prof[2], split);
        float motionR = wheelCoverage(rVel, car.radius, prof[2], split);
        drawVehicleMesh(car, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                h, (float) p.pitch, (float) p.roll, (float) p.steer,
                (float) p.frontWheel, (float) p.rearWheel, paintIndex, paintScale,
                (float) p.brakeLight, (float) p.lamps, p.gear < 0 ? 1f : 0f,
                (float) p.wetness, p.d, (float) Route.tunnelShade(p.d),
                p.carId, false, coach, distress, motionF, motionR, heat);
        // Lamp hardcoat covers: hero models only, intact body only.
        if (p.carId >= 0 && p.carId < 3 && !p.wrecked && p.damage <= 0f && p.bodyWear <= 0f) {
            float[] matrix = Mat4.identity();
            Mat4.translate(matrix, (float) scratch[0], (float) scratch[1], (float) scratch[2]);
            Mat4.rotateY(matrix, -h);
            Mat4.rotateX(matrix, (float) p.pitch);
            Mat4.rotateZ(matrix, (float) p.roll);
            float[] playerPos = {(float) scratch[0], (float) scratch[1], (float) scratch[2]};
            float[] playerDir = {(float) Math.sin(h), 0f, (float) -Math.cos(h)};
            float moisture = Math.max(0f, Math.min(1f, .6f + .3f * (float) p.wetness));
            engine.world.lampGlass.draw(p.carId, camera.viewProjection(), matrix, camera.eye(),
                    playerPos, playerDir, p.d, (float) Route.tunnelShade(p.d), moisture,
                    engine.world.environment.light, shadowReady ? lightVP : null, shadowReady);
        }
    }

    /** Driver-compartment interior in driver view (car hidden by drawCar). */
    private void drawCockpit(VehicleState p) {
        if (car == null || camera.mode() < 4) return;
        if (p.carId != carId) loadCar(p.carId);
        if (car == null) return;
        Route.roadPoint(p.d, p.l, 0, scratch);
        float h = (float) (Route.heading(p.d) + p.yaw);
        float[] matrix = Mat4.identity();
        Mat4.translate(matrix, (float) scratch[0], (float) scratch[1], (float) scratch[2]);
        Mat4.rotateY(matrix, -h);
        Mat4.rotateX(matrix, (float) p.pitch);
        Mat4.rotateZ(matrix, (float) p.roll);
        int paintIndex = Math.max(0, Math.min(PAINT.length - 1, p.carId));
        float paintScale = (float) Math.max(.45, 1 - .5 * p.damage);
        float[] paint = PAINT[paintIndex];
        float[] paintRgb = {paint[0] * paintScale, paint[1] * paintScale, paint[2] * paintScale};
        engine.world.cockpit.shadowVP = lightVP;
        engine.world.cockpit.shadowEnabled = shadowReady;
        float[] dialAngle = new float[4];
        float[] shiftPull = new float[2];
        float[] controls = new float[4];
        com.strada.game.world.CockpitReadings.mechanicalReadings(p, engine.config.mph, dialAngle);
        com.strada.game.world.CockpitReadings.paddleTravel(p, shiftPull);
        com.strada.game.world.CockpitReadings.consoleTravel(p, p.carId, controls);
        float clutch = (float) com.strada.game.world.CockpitReadings.clutchTravel(p, p.carId);
        engine.world.cockpit.draw(camera.viewProjection(), matrix, p.carId, camera.eye(),
                engine.world.environment.light, p.steer, p.rpm / p.maxRPM(),
                (float) p.brakeLight, (float) p.lamps, paintRgb,
                dialAngle, shiftPull, controls, clutch,
                p.time, engine.world.weather.rain, p.vel, p.bodyWear, p.damage, p.wrecked,
                (float) Route.tunnelShade(p.d), p, engine.config.mph);
    }

    private final java.util.Map<Integer, ModelLoader.CarModel> trafficModels = new java.util.HashMap<>();

    private ModelLoader.CarModel trafficModel(int model) {
        ModelLoader.CarModel cached = trafficModels.get(model);
        if (cached != null) return cached;
        try {
            ModelLoader.CarModel loaded = ModelLoader.loadCar(context.getAssets(),
                    "models/" + model + "-lite.car");
            trafficModels.put(model, loaded);
            return loaded;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load traffic model " + model, e);
            return null;
        }
    }

    /** Draws the recorded best-run ghost car during a time trial. */
    private void drawGhost(VehicleState p) {
        if (!engine.trial || car == null || carProgram == null || camera.mode() >= 4) return;
        double[] pose = engine.ghostPoseAt(engine.trialTime);
        if (pose == null) return;
        Route.roadPoint(pose[0], pose[1], 0, scratch);
        float[] coach = {settings.designLivery(), settings.designFinish(), settings.designRim(), p.carId};
        drawVehicleMesh(car, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                (float) pose[2], 0f, 0f, 0f, 0f, 0f, PAINT.length - 1, 1f,
                0f, 0f, 0f, 0f, pose[0], 0f,
                p.carId, false, coach, 0f, 0f, 0f, new float[4]);
    }

    private final java.util.Map<Integer, ModelLoader.CarModel> rivalModels = new java.util.HashMap<>();

    private ModelLoader.CarModel rivalModel(int carId) {
        ModelLoader.CarModel cached = rivalModels.get(carId);
        if (cached != null) return cached;
        try {
            ModelLoader.CarModel loaded = ModelLoader.loadCar(context.getAssets(), "models/" + carId + ".car");
            rivalModels.put(carId, loaded);
            return loaded;
        } catch (Exception e) {
            Log.e(TAG, "Failed to load rival model " + carId, e);
            return null;
        }
    }

    /** Race opponents: full-physics cars drawn like the player (race.js). */
    private void drawRivals() {
        VehicleState[] rivals = engine.raceManager.rivals();
        for (int i = 0; i < rivals.length; i++) {
            VehicleState r = rivals[i];
            if (r == null) continue;
            int[] gd = GRID_DESIGNS[i % GRID_DESIGNS.length];
            drawOpponent(r, com.strada.game.vehicle.RaceManager.GRID_TINT[i], gd);
        }
    }

    /** The other driver's car in a private drive (duo.js), when linked. */
    private void drawPair() {
        if (!engine.config.pair || !engine.pair.active()) return;
        VehicleState r = engine.pair.remote();
        int[] gd = GRID_DESIGNS[Math.floorMod(r.carId, GRID_DESIGNS.length)];
        drawOpponent(r, r.carId, gd);
    }

    private void drawOpponent(VehicleState r, int tint, int[] gd) {
        if (Math.abs(r.d - engine.player().d) > 800) return;
        ModelLoader.CarModel model = rivalModel(r.carId);
        if (model == null) return;
        Route.roadPoint(r.d, r.l, 0, scratch);
        float h = (float) Route.heading(r.d) + (float) r.yaw;
        int paintIndex = Math.max(0, Math.min(PAINT.length - 1, tint % PAINT.length));
        float[] prof = WHEEL_PROFILE[Math.max(0, Math.min(5, r.carId))];
        boolean split = r.carId == 0 || r.carId == 1;
        double fVel = r.vel * (1 - .073 * r.abs + .08 * r.tcs);
        double rVel = r.vel * (1 - .075 * r.abs + .081 * r.tcs) * (1 - r.hand);
        float motionF = wheelCoverage(fVel, model.frontRadius, prof[2], split);
        float motionR = wheelCoverage(rVel, model.radius, prof[2], split);
        float[] coach = {gd[0], gd[1], gd[2], r.carId};
        float distress = Math.max(0f, Math.min(1f, (float) ((r.bodyWear - .15) * 1.8)));
        float[] heat = new float[4];
        if (r.ride != null) for (int w = 0; w < 4; w++) heat[w] = (float) r.ride.wheels[w].rotorGlow;
        drawVehicleMesh(model, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                h, (float) r.pitch, (float) r.roll, (float) r.steer,
                (float) r.frontWheel, (float) r.rearWheel, paintIndex, 1f,
                (float) r.brakeLight, (float) r.lamps, r.gear < 0 ? 1f : 0f,
                (float) r.wetness, r.d, (float) Route.tunnelShade(r.d),
                r.carId, false, coach, distress, motionF, motionR, heat);
    }

    private void drawTraffic() {
        if (carProgram == null) return;
        if (engine.race) {
            drawRivals();
            return;
        }
        drawPair();
        com.strada.game.vehicle.TrafficSystem.Car[] cars = engine.traffic.cars();
        for (int ti = 0; ti < cars.length; ti++) {
            com.strada.game.vehicle.TrafficSystem.Car c = cars[ti];
            if (Math.abs(c.d - engine.player().d) > 800) continue;
            ModelLoader.CarModel model = trafficModel(c.model);
            if (model == null) continue;
            Route.roadPoint(c.d, c.l, 0, scratch);
            float h = (float) Route.heading(c.d) + (c.oncoming ? (float) Math.PI : 0f);
            int paintIndex = Math.max(0, Math.min(PAINT.length - 1, c.model));
            int variant = c.model + 3;
            float[] prof = WHEEL_PROFILE[Math.max(0, Math.min(5, variant))];
            boolean split = variant == 3;
            float motionF = wheelCoverage(c.speed, model.frontRadius, prof[2], split);
            float motionR = wheelCoverage(c.speed, model.radius, prof[2], split);
            int[] gd = GRID_DESIGNS[ti % GRID_DESIGNS.length];
            float[] coach = {gd[0], gd[1], gd[2], c.model % 3};
            drawVehicleMesh(model, (float) scratch[0], (float) scratch[1], (float) scratch[2],
                    h, 0f, 0f, 0f, (float) c.spin, (float) c.spin, paintIndex, 1f,
                    0f, 0f, 0f, 0f, c.d, 0f,
                    variant, true, coach, 0f, motionF, motionR, new float[4]);
        }
    }

    /** Rubber ribbons + tyre mist/spray/smoke for player and traffic. */
    private void drawContactTrails(VehicleState p) {
        if (car == null) return;
        java.util.List<com.strada.game.world.ContactTrailsSystem.TrafficView> views =
                new java.util.ArrayList<>();
        for (com.strada.game.vehicle.TrafficSystem.Car c : engine.traffic.cars()) {
            ModelLoader.CarModel m = trafficModel(c.model);
            if (m == null) continue;
            com.strada.game.world.ContactTrailsSystem.TrafficView tv =
                    new com.strada.game.world.ContactTrailsSystem.TrafficView();
            tv.d = c.d;
            tv.l = c.l;
            tv.speed = c.speed;
            tv.yaw = Route.heading(c.d) + (c.oncoming ? Math.PI : 0);
            tv.sign = c.oncoming ? -1 : 1;
            tv.offset = m.offset;
            tv.rear = m.rear;
            tv.front = m.front;
            views.add(tv);
        }
        engine.world.trails.update(p, car.offset, car.rear, car.front, views,
                (float) engine.world.weather.wetness, (float) engine.world.weather.rain);
        engine.world.trails.draw(camera.viewProjection(), camera.view(), camera.projection(),
                engine.world.environment.light, p.time, (float) Route.tunnelShade(p.d));
    }

    /** Draws one car (body + 4 wheels) at a world position/heading. */
    private void drawVehicleMesh(ModelLoader.CarModel model,
                                 float x, float y, float z, float heading,
                                 float pitch, float roll, float steer,
                                 float spinFront, float spinRear, int paintIndex,
                                 float paintScale, float brake, float lamps, float reverse,
                                 float damp, double odometer, float under,
                                 int variant, boolean lite, float[] coach, float distress,
                                 float motionF, float motionR, float[] heat4) {
        float[] matrix = Mat4.identity();
        Mat4.translate(matrix, x, y, z);
        Mat4.rotateY(matrix, -heading);
        Mat4.rotateX(matrix, pitch);
        Mat4.rotateZ(matrix, roll);

        carProgram.use();
        carProgram.setMatrix4("uViewProj", camera.viewProjection());
        carProgram.setVec3("uLightDir", engine.world.environment.light.sunDir[0],
                engine.world.environment.light.sunDir[1], engine.world.environment.light.sunDir[2]);
        carProgram.setVec3("uSunColor", engine.world.environment.light.sunColor[0],
                engine.world.environment.light.sunColor[1], engine.world.environment.light.sunColor[2]);
        carProgram.setVec3("uAmbient", engine.world.environment.light.ambient[0],
                engine.world.environment.light.ambient[1], engine.world.environment.light.ambient[2]);
        carProgram.setVec3("uFogColor", engine.world.environment.light.fogColor[0],
                engine.world.environment.light.fogColor[1], engine.world.environment.light.fogColor[2]);
        carProgram.setFloat("uFogStart", engine.world.environment.light.fogStart);
        carProgram.setFloat("uFogEnd", engine.world.environment.light.fogEnd);
        carProgram.setVec3("uEye", camera.eye()[0], camera.eye()[1], camera.eye()[2]);
        carProgram.setMatrix4("uLightVP", lightVP);
        carProgram.setInt("uShadowMap", 2);
        carProgram.setFloat("uShadowEnabled", shadowReady ? 1f : 0f);
        float[] paint = PAINT[Math.max(0, Math.min(PAINT.length - 1, paintIndex))];
        carProgram.setVec3("uPaint", paint[0] * paintScale, paint[1] * paintScale, paint[2] * paintScale);
        carProgram.setFloat("uBrake", brake);
        carProgram.setFloat("uLamps", lamps);
        carProgram.setFloat("uReverse", reverse);
        carProgram.setFloat("uDamp", damp);
        carProgram.setFloat("uRain", (float) engine.world.weather.rain);
        carProgram.setFloat("uOdometer", (float) odometer);
        carProgram.setFloat("uUnder", under);
        carProgram.setVec3("uPlayerPos", x, y, z);
        double hd = Route.heading(odometer);
        carProgram.setVec3("uPlayerDir", (float) Math.sin(hd), 0f, (float) -Math.cos(hd));
        carProgram.setVec3("uTunnelHue", .9f, .75f, .55f);
        float dirt = .044f + .3f * (1f - paintScale);
        carProgram.setVec4("uCoatState",
                Math.max(0f, Math.min(1f, .6f + .3f * damp)), dirt, dirt, .174f);
        carProgram.setVec3("uSillState", .018f + (1f - paintScale) * .2f,
                .018f + (1f - paintScale) * .2f, 0f);
        carProgram.setVec4("uCoach", coach[0], coach[1], coach[2], coach[3]);
        carProgram.setFloat("uLite", lite ? 1f : 0f);
        carProgram.setVec2("uDistress", distress, distress);
        carProgram.setVec4("uWheelWell", model.front, model.rear, model.frontRadius, model.offset);
        float[] prof = WHEEL_PROFILE[Math.max(0, Math.min(5, variant))];
        carProgram.setVec4("uWheelFinish", prof[0], model.radius, prof[1], variant);
        carProgram.setVec4("uWheelData", -1, 0, 0, -1);
        carProgram.setFloat("uHeat", 0f);
        carProgram.setInt("uBeads", 1);
        carProgram.setInt("uFields", 3);
        carProgram.setInt("uProbe", 7);
        carProgram.setFloat("uProbeReady", probeReady ? 1f : 0f);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, beadsTexture);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE7);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, cubeTex);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, carFieldsTexture);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);

        carProgram.setMatrix4("uModel", matrix);
        model.body.mesh.draw();

        for (int axle = 0; axle < 2; axle++) {
            boolean front = axle == 0;
            float axleZ = (float) (front ? model.front : model.rear);
            float radius = (float) (front ? model.frontRadius : model.radius);
            float spin = front ? spinFront : spinRear;
            for (int side = -1; side <= 1; side += 2) {
                float[] wheel = Mat4.identity();
                Mat4.translate(wheel, side * model.offset, radius, axleZ);
                if (front) Mat4.rotateY(wheel, -steer);
                Mat4.rotateX(wheel, -spin);
                Mat4.scale(wheel, side, radius / model.radius, side * radius / model.radius);
                float[] wheelModel = Mat4.identity();
                Mat4.multiply(wheelModel, matrix, wheel);
                carProgram.setMatrix4("uModel", wheelModel);
                int wheelIdx = front ? (side < 0 ? 0 : 1) : (side < 0 ? 2 : 3);
                carProgram.setVec4("uWheelData", front ? motionF : motionR, front ? 1 : 0, side, 1);
                carProgram.setFloat("uHeat", heat4 != null ? heat4[wheelIdx] : 0f);
                carProgram.setVec4("uWheelFinish", prof[0], radius, prof[1], variant);
                model.wheel.mesh.draw();
            }
        }
        // Fixed calipers: steer/camber about their hubs, never spinning.
        if (model.calipers != null) {
            carProgram.setVec4("uWheelData", -1, 0, 0, -1);
            carProgram.setFloat("uHeat", 0f);
            for (int w = 0; w < 4; w++) {
                Mesh cal = model.calipers[w];
                if (cal == null) continue;
                boolean front = w >= 2;
                int side = (w % 2 == 1) ? 1 : -1;
                float hubY = front ? model.frontRadius : model.radius;
                float hubZ = front ? model.front : model.rear;
                float[] calModel = matrix.clone();
                Mat4.translate(calModel, side * model.offset, hubY, hubZ);
                if (front) Mat4.rotateY(calModel, -steer);
                Mat4.rotateZ(calModel, roll * .6f);
                Mat4.translate(calModel, -side * model.offset, -hubY, -hubZ);
                carProgram.setMatrix4("uModel", calModel);
                cal.draw();
            }
        }
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE7);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_CUBE_MAP, 0);
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0);
    }

    /** Uploads the 512x512x2 bosco.bin forest-floor array texture. */
    private static int uploadBoscoArray(android.content.res.AssetManager assets) throws java.io.IOException {
        byte[] bytes;
        try (java.io.InputStream in = assets.open("textures/bosco.bin")) {
            bytes = in.readAllBytes();
        }
        if (bytes.length != 12 + 512 * 512 * 2 * 4) throw new java.io.IOException("Bad bosco.bin");
        java.nio.ByteBuffer buf = java.nio.ByteBuffer.wrap(bytes);
        buf.position(12);
        java.nio.ByteBuffer data = buf.slice();
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D_ARRAY, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_2D_ARRAY, 0, GLES30.GL_RGBA8, 512, 512, 2, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, data);
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D_ARRAY);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D_ARRAY, 0);
        return ids[0];
    }

    /** Unit-disc fan (radius 1 in XZ) scaled per car for blob shadows. */
    private static Mesh buildBlobMesh() {
        int sides = 16;
        float[] verts = new float[(sides + 2) * 3];
        int[] indices = new int[sides * 3];
        verts[0] = 0; verts[1] = 0; verts[2] = 0;
        for (int i = 0; i <= sides; i++) {
            double a = (double) i / sides * Math.PI * 2;
            int v = (i + 1) * 3;
            verts[v] = (float) Math.cos(a);
            verts[v + 1] = 0;
            verts[v + 2] = (float) Math.sin(a);
        }
        for (int i = 0; i < sides; i++) {
            indices[i * 3] = 0;
            indices[i * 3 + 1] = i + 1;
            indices[i * 3 + 2] = i + 2;
        }
        return new Mesh(verts, indices, new int[]{0}, new int[]{3});
    }

    private void drawBlob(ModelLoader.CarModel model, double d, double l, float heading) {
        if (alphaProgram == null || blobMesh == null || model == null) return;
        Route.roadPoint(d, l, .03, scratch);
        float centerZ = (model.front + model.rear) / 2f;
        float halfW = model.offset + .3f;
        float halfL = (model.rear - model.front) / 2f + .35f;
        float[] matrix = Mat4.identity();
        Mat4.translate(matrix, (float) scratch[0], (float) scratch[1], (float) scratch[2]);
        Mat4.rotateY(matrix, -heading);
        Mat4.translate(matrix, 0, 0, centerZ);
        Mat4.scale(matrix, halfW, 1, halfL);
        float[] mvp = Mat4.identity();
        Mat4.multiply(mvp, camera.viewProjection(), matrix);
        alphaProgram.use();
        alphaProgram.setMatrix4("uMVP", mvp);
        alphaProgram.setVec4("uTint", 0, 0, 0, .38f);
        blobMesh.draw();
    }

    private void drawBlobs(VehicleState p) {
        if (alphaProgram == null || blobMesh == null) return;
        GLES30.glDepthMask(false);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        if (car != null && camera.mode() < 4) {
            drawBlob(car, p.d, p.l, (float) (Route.heading(p.d) + p.yaw));
        }
        for (com.strada.game.vehicle.TrafficSystem.Car c : engine.traffic.cars()) {
            if (Math.abs(c.d - p.d) > 800 || c.d < 0) continue;
            drawBlob(trafficModel(c.model), c.d, c.l,
                    (float) Route.heading(c.d) + (c.oncoming ? (float) Math.PI : 0f));
        }
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glDepthMask(true);
    }

    private void drawSmoke(VehicleState p) {
        if (alphaProgram == null || car == null) return;
        double severity = Math.max(p.damage, p.engineDamage);
        boolean dark = p.engineDamage > .15;
        Route.roadPoint(p.d, p.l, 0, scratch);
        double heading = Route.heading(p.d) + p.yaw;
        double fx = Math.sin(heading), fz = -Math.cos(heading);
        double hoodX = scratch[0] + fx * (-car.front) * .8;
        double hoodZ = scratch[2] + fz * (-car.front) * .8;
        double hoodY = scratch[1] + .95;
        float rx = (float) Math.cos(heading), rz = (float) Math.sin(heading);
        smoke.update(hoodX, hoodY, hoodZ, heading, p.vel,
                Math.min(1, severity), dark, rx, 0, rz, 0, 1, 0, 1 / 60.0);
        alphaProgram.use();
        alphaProgram.setMatrix4("uMVP", camera.viewProjection());
        alphaProgram.setVec4("uTint", 1, 1, 1, 1);
        GLES30.glDepthMask(false);
        GLES30.glEnable(GLES30.GL_BLEND);
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA);
        smoke.draw();
        GLES30.glDisable(GLES30.GL_BLEND);
        GLES30.glDepthMask(true);
    }

    @Override
    public void dispose() {
        disposeGlObjects();
        engine.world.dispose();
    }

    private static final String WORLD_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec3 aColor;
            uniform mat4 uMVP;
            out vec3 vNormal;
            out vec3 vColor;
            out vec3 vWorld;
            void main(){
              vWorld=aPos;
              vNormal=aNormal;
              vColor=aColor;
              gl_Position=uMVP*vec4(aPos,1.0);
            }
            """;

    private static final String WORLD_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 vNormal;
            in vec3 vColor;
            in vec3 vWorld;
            uniform vec3 uLightDir,uSunColor,uAmbient,uFogColor,uEye;
            uniform vec3 uSkyBottom,uSkyTop;
            uniform float uUnlit,uFogStart,uFogEnd,uWetness;
            uniform sampler2D uShadowMap;
            uniform mat4 uLightVP;
            uniform float uShadowEnabled;
            float shadowFactor(vec3 n){
              if(uShadowEnabled<.5) return 1.;
              vec4 lp=uLightVP*vec4(vWorld,1.);
              vec3 proj=lp.xyz/lp.w*.5+.5;
              if(proj.x<0.||proj.x>1.||proj.y<0.||proj.y>1.||proj.z>1.) return 1.;
              float depth=texture(uShadowMap,proj.xy).r;
              float bias=clamp(.002*(1.1-dot(n,uLightDir)),.0004,.004);
              return proj.z-bias>depth?.3:1.;
            }
            out vec4 outColor;
            void main(){
              if(uUnlit>.5){
                outColor=vec4(mix(uSkyBottom,uSkyTop,clamp(vColor.r,0.0,1.0)),1.0);
                return;
              }
              vec3 N=normalize(vNormal);
              float ndl=max(dot(N,uLightDir),0.0);
              float sh=shadowFactor(N);
              vec3 color=vColor*(uAmbient+uSunColor*ndl*sh);
              // Wet-surface sun streak (simplified reflection vs. the original
              // planar road reflection): darker albedo plus a tight spec lobe.
              color*=1.0-.35*uWetness;
              vec3 V=normalize(uEye-vWorld);
              vec3 R=reflect(-uLightDir,N);
              float spec=pow(max(dot(R,V),0.0),mix(16.0,90.0,uWetness))*uWetness*.6;
              color+=uSunColor*spec*sh;
              float fog=clamp((distance(vWorld,uEye)-uFogStart)/(uFogEnd-uFogStart),0.0,1.0);
              outColor=vec4(mix(color,uFogColor,fog),1.0);
            }
            """;

    // Textured terrain: original fields/schist surface textures, slope-blended
    // toward rock on steep ground. A simplified subset of surface.js (which
    // splats many more layers); vertex colour still carries the biome tint.


    private static final String DEPTH_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            uniform mat4 uLightVP;
            void main(){ gl_Position=uLightVP*vec4(aPos,1.0); }
            """;

    private static final String DEPTH_FRAGMENT = """
            #version 300 es
            precision highp float;
            out vec4 outColor;
            void main(){ outColor=vec4(1.0); }
            """;

    // Fullscreen post pass: ACES tone mapping, slight saturation lift and a
    // vignette — approximating the web renderer's output transform.
    private static final String POST_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            out vec2 vUv;
            void main(){
              vUv=aPos.xy*.5+.5;
              gl_Position=vec4(aPos,1.0);
            }
            """;

    private static final String POST_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec2 vUv;
            uniform sampler2D uTex;
            uniform float uBlur;
            out vec4 outColor;
            vec3 aces(vec3 x){
              return clamp((x*(2.51*x+.03))/(x*(2.43*x+.59)+.14),0.,1.);
            }
            void main(){
              vec3 c=texture(uTex,vUv).rgb;
              if(uBlur>.001){
                vec2 dir=vUv-vec2(.5);
                vec3 acc=c;
                float wsum=1.;
                for(int i=1;i<=6;i++){
                  float f=float(i)/6.;
                  vec3 s=texture(uTex,vUv-dir*(uBlur*.35*f)).rgb;
                  float w=1.-f*.6;
                  acc+=s*w;
                  wsum+=w;
                }
                c=acc/wsum;
              }
              c=aces(c*1.18);
              float luma=dot(c,vec3(.299,.587,.114));
              c=mix(vec3(luma),c,1.08);
              vec2 d=vUv-.5;
              c*=1.-dot(d,d)*.5;
              outColor=vec4(c,1.0);
            }
            """;

    // Shared transparent pass: blob shadows (tinted black, vertex colour
    // defaults to (0,0,0,1)) and damage smoke (per-particle grey/alpha).
    private static final String ALPHA_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aColor;
            uniform mat4 uMVP;
            out vec4 vColor;
            void main(){
              vColor=aColor;
              gl_Position=uMVP*vec4(aPos,1.0);
            }
            """;

    private static final String ALPHA_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec4 vColor;
            uniform vec4 uTint;
            out vec4 outColor;
            void main(){
              outColor=vColor*uTint;
            }
            """;


}
