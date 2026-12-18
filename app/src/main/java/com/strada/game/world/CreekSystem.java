package com.strada.game.world;

import android.content.res.AssetManager;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;
import com.strada.game.graphics.TextureManager;

/**
 * Bosco Verde streams (creek.js + creek-shaders.js): the analytic water
 * ribbons beside the road from d=3688 to 5296, piling and frothing
 * around the seeded stream stones and below the waterfall landing.
 * Geometry is {@link CreekData}; the fragment port keeps the original
 * streamline warp, gravel refraction, aerated lace and cascade rings.
 *
 * <p>Substitutions (also in FEATURE_PARITY W9): the reflection cube probe
 * is replaced by a fog/zenith gradient; the chip texture stands in with
 * fields.png; surface-to-bed depth is baked per vertex from
 * terrainHeight instead of the worker soil tiles (W23), so the
 * ambient-occlusion term of groundContact is dropped (occ=0).
 */
public final class CreekSystem {
    private static final String TAG = "StradaCreek";

    private ShaderProgram program;
    private TextureManager textures;
    private int fieldsTexture;
    private Mesh mesh;
    private boolean ready;

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        try {
            CreekData.Ribbon rb = CreekData.build();
            mesh = build(rb);
            program = new ShaderProgram(VERT, ShaderCommon.HEAD + FRAG);
            textures = new TextureManager(assets);
            fieldsTexture = textures.load("textures/fields.png");
            ready = true;
        } catch (RuntimeException e) {
            Log.e(TAG, "Creek survey unavailable", e);
            ready = false;
        }
    }

    /** Opaque stream ribbons; called from the renderer's opaque world pass. */
    public void draw(float[] viewProjection, float[] eye, LightingSystem light,
                     double focusD, float clock) {
        if (!ready || focusD < 3600 || focusD > 5400) return;
        program.use();
        program.setMatrix4("uMVP", viewProjection);
        program.setFloat("uClock", clock);
        program.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        program.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        program.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        program.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        program.setVec3("uEye", eye[0], eye[1], eye[2]);
        program.setFloat("uFogStart", light.fogStart);
        program.setFloat("uFogEnd", light.fogEnd);
        if (shadowVP != null) {
            program.setMatrix4("uLightVP", shadowVP);
            program.setInt("uShadowMap", 2);
            program.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            program.setFloat("uShadowEnabled", 0f);
        }
        program.setInt("uFields", 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, fieldsTexture);
        mesh.draw();
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
    }

    public void dispose() {
        if (mesh != null) mesh.dispose();
        mesh = null;
        try {
            if (program != null) program.dispose();
        } catch (RuntimeException ignored) { }
        program = null;
        try {
            if (textures != null) textures.dispose();
        } catch (RuntimeException ignored) { }
        textures = null;
        fieldsTexture = 0;
        ready = false;
    }

    /** pos3 + normal3 + coord2 + paint3 + depthZone2 interleaved. */
    private static Mesh build(CreekData.Ribbon rb) {
        int n = rb.vertexCount();
        float[] v = new float[n * 13];
        for (int i = 0; i < n; i++) {
            int o = i * 13;
            v[o] = rb.positions[i * 3];
            v[o + 1] = rb.positions[i * 3 + 1];
            v[o + 2] = rb.positions[i * 3 + 2];
            v[o + 3] = rb.normals[i * 3];
            v[o + 4] = rb.normals[i * 3 + 1];
            v[o + 5] = rb.normals[i * 3 + 2];
            v[o + 6] = rb.coord[i * 2];
            v[o + 7] = rb.coord[i * 2 + 1];
            v[o + 8] = rb.paint[i * 3];
            v[o + 9] = rb.paint[i * 3 + 1];
            v[o + 10] = rb.paint[i * 3 + 2];
            v[o + 11] = rb.depthZone[i * 2];
            v[o + 12] = rb.depthZone[i * 2 + 1];
        }
        return new Mesh(v, rb.indices, new int[]{0, 1, 2, 3, 4}, new int[]{3, 3, 2, 3, 2});
    }

    // ---------------------------------------------------------------- shaders

    // BROOK ripple elevation from creek-shaders.js, on the world vertex.
    private static final String VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aCoord;
            layout(location=3) in vec3 aPaint;
            layout(location=4) in vec2 aDepthZone;
            uniform mat4 uMVP;
            uniform float uClock;
            out vec3 vP;
            out vec3 vN;
            out vec2 vCoord;
            out vec3 vPaint;
            out vec2 vDepthZone;
            float elevation(vec2 at, vec3 current){
              vec2 p=at-vec2(8.,4096.);
              float a=sin(dot(p,vec2(1.233,3.396))+uClock*(1460.*.003067961576));
              float b=sin(dot(p,vec2(-3.891,2.053))+uClock*(1172.*.003067961576));
              return (.008+.011*current.z+.019*current.x)*(.733*a+.431*b);
            }
            void main(){
              vec3 P=aPos;
              P.y+=elevation(aCoord,aPaint);
              vP=P;
              vN=aNormal;
              vCoord=aCoord;
              vPaint=aPaint;
              vDepthZone=aDepthZone;
              gl_Position=uMVP*vec4(P,1.);
            }
            """;

    // Ported from creek-shaders.js streamFrag (common renamed; probe and
    // soil substitutions noted in the class javadoc).
    private static final String FRAG = """
            uniform sampler2D uFields;
            in vec3 vP;
            in vec3 vN;
            in vec2 vCoord;
            in vec3 vPaint;
            in vec2 vDepthZone;
            out vec4 fragColor;
            vec3 envSky(vec3 r){
              vec3 zenith=mix(uAmbient*1.6,uSunColor*.35,.35);
              return mix(uFogColor,zenith,smoothstep(-.05,.75,r.y));
            }
            vec3 gravel(vec2 uv,float lod){
              vec2 seed=floor(uv-.5);
              vec2 f=uv-.5-seed;
              float a=3.,b=3.,hue=0.;
              vec2 local=vec2(0.);
              for(int j=0;j<2;j++)for(int i=0;i<2;i++){
                vec2 cell=vec2(float(i),float(j));
                float speck=hash21(cell+seed);
                vec2 t=f-cell+.62*(vec2(speck,fract(24.28*speck))-.5);
                float r=dot(t,t);
                if(r<a){b=a;a=r;hue=speck;local=t;}
                else b=min(b,r);
              }
              float cap=smoothstep(.018,.28,b-a);
              vec3 rock=mix(vec3(.222,.198,.167),vec3(.397,.389,.362),hue);
              float relief=.497+.516*cap+.218*dot(local,vec2(-.83,.56));
              return mix(rock*relief,vec3(.211,.199,.18),lod);
            }
            void main(){
              vec3 n=normalize(vN);
              if(n.y<0.)n=-n;
              vec3 view=uEye-vP;
              float range=length(view);
              vec3 v=view/max(.001,range);
              float sh=surfaceLight(vP,n);
              float wake=vPaint.r;
              float shoal=vPaint.b;
              vec2 uv=vCoord-vec2(8.,4096.);
              vec2 landing=vCoord-vec2(8.61,4114.);
              float radius=length(landing*vec2(1.13,.584));
              float spray=1.-smoothstep(.737,2.671,radius);
              float rings=sin(radius*16.-uClock*(3259.*.003067961576))*spray;
              vec2 st=uv*vec2(1.,.731);
              vec4 pool=texture(uFields,st*.198);
              float side=vPaint.g;
              vec2 travel=st+vec2(-side*.287,.414*wake)+.327*(pool.rg-.5);
              vec4 wave=texture(uFields,travel*vec2(.367,.426)+uClock*vec2(-.005859375,.4072265625));
              vec4 curl=texture(uFields,travel*vec2(1.229,.656)+uClock*vec2(.068359375,.71875)+.207*(wave.ba-.5));
              vec4 fizz=texture(uFields,travel*vec2(.477,.289)+uClock*vec2(0.,.248046875)+.061*curl.gb);
              vec2 phase=vec2(dot(st,vec2(14.21,6.661)),dot(st,vec2(-9.57,18.76)))+
                uClock*(.003067961576*vec2(2430.,5094.))+wave.ga*4.77+curl.rb*1.52;
              vec2 corrugation=cos(phase);
              float detail=1.-smoothstep(8.,40.,range);
              vec2 slopes=(wave.gr-.5)+.723*(curl.rg-.5)+.128*corrugation*detail;
              slopes+=detail*.243*(fizz.rg-.5)+.126*rings*landing/max(.19,radius);
              slopes*=.27+.172*shoal+.387*wake;
              vec3 N1=normalize(n+vec3(slopes.x,0.,slopes.y));
              float depth=vDepthZone.x;
              float zone=vDepthZone.y;
              float waterline=(1.-smoothstep(.014,.178,depth))*zone;
              vec3 light=uAmbient*.853+uSunColor*.499*sh;
              vec3 bed=mix(vec3(.095,.237,.267),vec3(.207,.352,.317),pool.g);
              vec3 R=reflect(-v,N1);
              float incidence=sat(dot(v,N1));
              float optical=depth/max(.314,incidence);
              float clarity=(1.-smoothstep(.23,1.22,optical))*detail;
              if(clarity>.005){
                vec2 refractUV=(vP.xz-vec2(0.,-4096.)+slopes*depth*.663)*vec2(7.82,10.03);
                vec3 chips=gravel(refractUV,smoothstep(3.,11.,range));
                float caustic=1.-smoothstep(.01,.136,abs(.63*curl.g+.37*wave.a-.493));
                chips=mix(chips,vec3(.113,.236,.191),.244)+vec3(.052,.073,.059)*caustic;
                bed=mix(bed,chips,clarity);
              }
              vec3 bottom=bed*light*mix(1.21,.717,sat(optical*.631));
              vec3 scene=envSky(R);
              float open=smoothstep(-.126,.285,R.y);
              vec3 sky=uFogColor*(.381+.134*pool.g+.116*sh);
              vec3 env=mix(scene,sky,open*(.382-.13*wake));
              float fresnel=.073+.773*pow(1.-incidence,4.52);
              vec3 base=mix(bottom,env,fresnel*(1.-.19*wake));
              float glimmer=sat(dot(N1,safeNorm(uLightDir+v)));
              float sheen=.397*pow(glimmer,91.)+2.724*pow(glimmer,804.);
              base+=uSunColor*sh*sheen;
              float glitter=smoothstep(.57,.846,.72*curl.a+.28*fizz.b)*smoothstep(.097,.478,R.y);
              base+=uAmbient*(.73+.271*sh)*glitter*(.083+.437*shoal+.638*wake);
              float aeration=.684*wake+.263*shoal+.119*waterline;
              float fold=abs(wave.b*.39+curl.a*.611-.506);
              float strand=1.-smoothstep(.004,.081+.059*wake,fold);
              float broken=.53*wave.a+.491*curl.b+.264*fizz.a-.643;
              float white=smoothstep(.427,1.023,aeration+broken*.93+.36*strand-.098);
              float spots=smoothstep(.526,.859,fizz.b*.468+curl.g*.371+wave.r*.238+.098*rings);
              float film=sat(white*(.344+.45*strand+.482*spots)+spray*(.358+.814*spots));
              vec3 lace=light*vec3(1.,1.037,1.085)*(.918+.276*wave.r)+uAmbient*.185*strand;
              fragColor=vec4(aerial(mix(base,lace,film),vP),1.);
            }
            """;
}
