package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

import java.io.IOException;
import java.io.InputStream;

/**
 * Cascata dei Faggi (cascata.js): the mossy rock face and the two
 * falling-water veils, placed exactly as the original — roadPoint(FALL,
 * IMPACT) with y = creekHead(FALL) and yaw .39-heading(FALL) — and visible
 * while |d-FALL| &lt; 187. The vertex flow field carries the physical travel
 * time along each ribbon, so the curtain shader stretches the pattern as
 * the sheet accelerates (uClock).
 *
 * <p>Ported: rock triplanar strata/moss shading, curtain opacity/foam
 * build-up and basin rims, per-draw lighting with the world shadow map.
 * Not ported: the instanced spray/mist droplets (gap&lt;83), and the
 * original slate sheet — schist.png stands in for both slate and schist
 * (only fields/schist/villages ship in this asset set).
 */
public final class CascataSystem {
    private static final String TAG = "StradaCascata";
    private static final double FALL = 4114, IMPACT = 8.61;

    private ShaderProgram rockProgram, veilProgram;
    private TextureManager textures;
    private int schistTexture, fieldsTexture;
    private Mesh rock, veils;
    private boolean ready;
    private float[] root = Mat4.identity();

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        root = Mat4.identity();
        try {
            MotionData.Cascata data = MotionData.parseCascata(read(assets, "models/cascata.bin"));
            double[] p = Route.roadPoint(FALL, IMPACT, 0);
            Mat4.translate(root, (float) p[0], (float) Route.creekHead(FALL), (float) p[2]);
            Mat4.rotateY(root, (float) (.39 - Route.heading(FALL)));
            rock = build(data.rock);
            veils = build(data.veils);
            rockProgram = new ShaderProgram(ROCK_VERT, ShaderCommon.HEAD + ROCK_FRAG);
            veilProgram = new ShaderProgram(VEIL_VERT, ShaderCommon.HEAD + VEIL_FRAG);
            textures = new TextureManager(assets);
            schistTexture = textures.load("textures/schist.png");
            fieldsTexture = textures.load("textures/fields.png");
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Waterfall survey unavailable", e);
            ready = false;
        }
    }

    /** Opaque rock face; called from the renderer's opaque world pass. */
    public void draw(float[] viewProjection, float[] eye, LightingSystem light, double focusD,
                     float clock, float dusk, float rain, float wetness) {
        if (!ready || Math.abs(focusD - FALL) >= 187) return;
        rockProgram.use();
        setUniforms(rockProgram, viewProjection, eye, light, clock, dusk, rain, wetness);
        bindTextures(rockProgram, true);
        rock.draw();
        unbindTextures(true);
    }

    /** Translucent veils; the renderer wraps this with its blend pass. */
    public void drawVeils(float[] viewProjection, float[] eye, LightingSystem light, double focusD,
                          float clock, float dusk, float rain, float wetness) {
        if (!ready || Math.abs(focusD - FALL) >= 187) return;
        veilProgram.use();
        setUniforms(veilProgram, viewProjection, eye, light, clock, dusk, rain, wetness);
        bindTextures(veilProgram, false);
        android.opengl.GLES30.glDepthMask(false);
        android.opengl.GLES30.glEnable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glBlendFunc(android.opengl.GLES30.GL_SRC_ALPHA,
                android.opengl.GLES30.GL_ONE_MINUS_SRC_ALPHA);
        veils.draw();
        android.opengl.GLES30.glDisable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glDepthMask(true);
        unbindTextures(false);
    }

    /** Rock face into the sun's depth map (veils never cast). */
    public void drawDepth(ShaderProgram depth, float[] lightVp, double focusD) {
        if (!ready || Math.abs(focusD - FALL) >= 187) return;
        depth.use();
        float[] mvp = new float[16];
        Mat4.multiply(mvp, root, lightVp);
        depth.setMatrix4("uLightVP", mvp);
        rock.draw();
        depth.setMatrix4("uLightVP", lightVp);
    }

    public void dispose() {
        if (rock != null) rock.dispose();
        if (veils != null) veils.dispose();
        rock = veils = null;
        try {
            if (rockProgram != null) rockProgram.dispose();
            if (veilProgram != null) veilProgram.dispose();
        } catch (RuntimeException ignored) { }
        rockProgram = veilProgram = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        schistTexture = fieldsTexture = 0;
        ready = false;
    }

    // ------------------------------------------------------------------ build

    private static byte[] read(AssetManager assets, String path) throws IOException {
        try (InputStream in = assets.open(path)) {
            return in.readAllBytes();
        }
    }

    /** position(3) + normal(3) + flow(4) interleaved, world matrix in uMVP. */
    private static Mesh build(MotionData.Group g) {
        int n = g.vertexCount();
        float[] v = new float[n * 10];
        for (int i = 0; i < n; i++) {
            int o = i * 10;
            v[o] = g.positions[i * 3];
            v[o + 1] = g.positions[i * 3 + 1];
            v[o + 2] = g.positions[i * 3 + 2];
            v[o + 3] = g.normals[i * 3];
            v[o + 4] = g.normals[i * 3 + 1];
            v[o + 5] = g.normals[i * 3 + 2];
            v[o + 6] = g.flow[i * 4];
            v[o + 7] = g.flow[i * 4 + 1];
            v[o + 8] = g.flow[i * 4 + 2];
            v[o + 9] = g.flow[i * 4 + 3];
        }
        return new Mesh(v, g.indices, new int[]{0, 1, 2}, new int[]{3, 3, 4});
    }

    private void setUniforms(ShaderProgram p, float[] vp, float[] eye, LightingSystem light,
                             float clock, float dusk, float rain, float wetness) {
        float[] mvp = new float[16];
        Mat4.multiply(mvp, root, vp);
        p.setMatrix4("uMVP", mvp);
        p.setMatrix4("uModel", root);
        p.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        p.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        p.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        p.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        p.setVec3("uEye", eye[0], eye[1], eye[2]);
        p.setFloat("uFogStart", light.fogStart);
        p.setFloat("uFogEnd", light.fogEnd);
        p.setFloat("uClock", clock);
        p.setFloat("uDusk", dusk);
        p.setFloat("uRain", rain);
        p.setFloat("uDamp", wetness);
        if (shadowVP != null) {
            p.setMatrix4("uLightVP", shadowVP);
            p.setInt("uShadowMap", 2);
            p.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            p.setFloat("uShadowEnabled", 0f);
        }
    }

    private void bindTextures(ShaderProgram p, boolean rockPass) {
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D,
                rockPass ? schistTexture : fieldsTexture);
        if (rockPass) {
            p.setInt("uSchist", 0);
            p.setInt("uFields", 1);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTexture);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        } else {
            p.setInt("uFields", 0);
        }
        p.setInt("uShadowMap", 2);
    }

    private void unbindTextures(boolean rockPass) {
        if (rockPass) {
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
            android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
            android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        }
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    // ---------------------------------------------------------------- shaders

    private static final String ROCK_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aFlow;
            uniform mat4 uMVP,uModel;
            out vec3 vP;
            out vec3 vN;
            out vec4 vFlow;
            void main(){
              vP=(uModel*vec4(aPos,1.)).xyz;
              vN=mat3(uModel)*aNormal;
              vFlow=aFlow;
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    // Ported from cascata.js 'rock': triplanar slate (schist stands in),
    // moss driven by flow.w wetness, strata bending of the normal.
    private static final String ROCK_FRAG = """
            uniform sampler2D uSchist,uFields;
            uniform float uDamp;
            in vec3 vP;
            in vec3 vN;
            in vec4 vFlow;
            out vec4 fragColor;
            void main(){
              vec3 view=normalize(uEye-vP);
              vec3 face=normalize(cross(dFdx(vP),dFdy(vP)));
              vec3 n=normalize(vN);
              if(dot(n,view)<0.)n=-n;
              n=normalize(mix(n,face,.553));
              vec3 t=abs(n);t*=t;t*=t;t/=max(.001,t.x+t.y+t.z);
              vec3 p=vP*vec3(.183,.171,.172);
              p.y+=p.x*.22+p.z*.131;
              vec4 a=texture(uSchist,p.zy);
              vec4 b=texture(uSchist,p.xz);
              vec4 c=texture(uSchist,p.xy);
              vec4 stone=a*t.x+b*t.y+c*t.z;
              vec4 fine=texture(uSchist,vec2(p.x+p.z,p.y)*4.37);
              vec4 scale=texture(uFields,vec2(p.z-p.x,p.y)*.482);
              float water=max(vFlow.z*.76,uDamp*.52);
              float moss=smoothstep(.331,.63,n.y*.48+scale.r*.391+stone.a*.481+fine.g*.334-.479);
              vec3 base=mix(vec3(.308,.324,.345),vec3(.519,.451,.378),scale.g);
              float val=max(.061,stone.b*.84+fine.b*.422-.116);
              base*=val*1.846+.207*(stone.a-.5);
              vec3 tuft=mix(vec3(.117,.158,.056),vec3(.324,.364,.134),fine.a);
              base=mix(base,tuft,max(moss*.917,vFlow.w));
              base*=1.-water*.32;
              float sh=surfaceLight(vP,n);
              vec3 bend=vec3(0.,a.g-.5,a.r-.5)*t.x+vec3(b.r-.5,0.,b.g-.5)*t.y+vec3(c.r-.5,c.g-.5,0.)*t.z;
              n=normalize(n+bend*1.46+vec3(fine.r-.5,fine.g-.5,stone.g-.5)*.381);
              float halo=pow(sat(dot(n,safeNorm(uLightDir+view))),43.);
              vec3 diffuse=ambientLight(n,vP)+uSunColor*(sat(dot(n,uLightDir))+.043)*sh;
              base*=diffuse*vFlow.x*vFlow.y*(.717+.491*scale.a);
              base+=uSunColor*(halo*sh*water*.399);
              fragColor=vec4(aerial(base,vP),1.);
            }
            """;

    private static final String VEIL_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aFlow;
            uniform mat4 uMVP,uModel;
            uniform float uClock;
            out vec3 vP;
            out vec3 vN;
            out vec4 vFlow;
            out vec3 vLocal;
            void main(){
              vLocal=aPos;
              vec3 p=aPos;
              float t=aFlow.y;
              float motion=t-uClock;
              float spread=max(0.,t);
              float wave=sin(aFlow.z*2.7+aFlow.x*8.+motion*9.);
              float chop=sin(aPos.z*9.44+aFlow.z+motion*21.);
              if(aFlow.w>2.5)p.y+=.027*wave+.022*chop;
              else{
                p.x+=spread*(.077*wave+.043*chop);
                p.z+=spread*(.054*wave-.031*chop);
              }
              vP=(uModel*vec4(p,1.)).xyz;
              vN=mat3(uModel)*aNormal;
              vFlow=aFlow;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    // Ported from cascata.js 'curtain': time-parametrised foam, torn edges
    // that break up over the drop, and the fixed basin pool rims.
    private static final String VEIL_FRAG = """
            uniform sampler2D uFields;
            in vec3 vP;
            in vec3 vN;
            in vec4 vFlow;
            in vec3 vLocal;
            out vec4 fragColor;
            void main(){
              vec3 v=normalize(uEye-vP);
              vec3 n=normalize(vN);
              if(dot(v,n)<0.)n=-n;
              float flow=vFlow.y-uClock;
              bool basin=vFlow.w>2.5;
              float t=sat(vFlow.y*.832);
              float q=vFlow.x;
              vec2 uv=vec2(vLocal.z*.319+vFlow.z*.927,flow*.416);
              vec4 warp=texture(uFields,uv*vec2(.773,.783)+vFlow.z);
              vec2 drift=(warp.gb-.5)*vec2(.147,.061)*(.714+.637*t);
              vec4 fine=texture(uFields,uv*vec2(2.917,.969)+drift);
              vec4 foam=texture(uFields,uv*vec2(4.44,2.184)+drift*1.731);
              vec4 fleck=texture(uFields,uv*vec2(6.32,4.059)+.38*drift+.08*fine.ga);
              float froth=smoothstep(.193,.855,.387*warp.g+.343*fine.b+.32*foam.a);
              float core=.198+froth*.536;
              float opacity=1.;
              float pearling=1.-smoothstep(.007,.106,abs(fine.g*.634+foam.b*.366-.48));
              if(!basin){
                float edge=abs(q-.5)*2.;
                float ragged=edge+(.164+.268*t)*(warp.a+foam.g-1.);
                float strand=vFlow.w>1.5?1.:0.;
                float breakup=smoothstep(.039,.804,vFlow.y);
                float full=.367*fine.r+.48*foam.y+.153*warp.b;
                float rim=smoothstep(.326,1.027,ragged);
                float shear=(.186+.189*strand+.169*rim)*breakup-.034*uRain;
                float torn=smoothstep(shear-.102,shear+.203,full);
                float bloom=smoothstep(.36,1.29,vFlow.y);
                opacity=(.934-.254*strand-.337*rim)*torn*(.764+.236*warp.b);
                opacity*=.686+.314*smoothstep(-.037,.317,vFlow.y);
                core+=(.061+.266*full)*t+.117*strand+.044*pearling;
                core*=.413+.618*smoothstep(-.217,.46,vFlow.y+.316*(froth-.5));
                core+=.018+.187*bloom*fleck.g;
              }else{
                float rim=length(vec2(vLocal.x-3.49,vLocal.z*.52));
                opacity=1.-smoothstep(1.957,2.394,rim-.146*warp.b);
                core*=.694+.473*(1.-smoothstep(.41,2.,rim));
              }
              if(opacity<.052)discard;
              n=normalize(n+vec3(warp.z-.5,foam.r-.5,fine.g-.5)*.57);
              float sh=surfaceLight(vP,n);
              vec3 bed=mix(vec3(.103,.217,.227),vec3(.269,.372,.398),warp.g);
              float rimF=1.-sat(dot(v,n));
              vec3 c=mix(bed,vec3(.932,.97,1.),sat(core+.137*rimF));
              vec3 scattered=uAmbient*(.946+.316*core);
              vec3 transmitted=uSunColor*(sh*(.172+.187*abs(dot(n,uLightDir))));
              c*=scattered+transmitted;
              float glint=pow(sat(dot(n,safeNorm(v+uLightDir))),77.);
              c+=uSunColor*(sh*(glint*.552+.092*pearling*fleck.r));
              c+=uAmbient*(.123*pearling+.104*fleck.b)*core;
              fragColor=vec4(aerial(c,vP),opacity);
            }
            """;
}
