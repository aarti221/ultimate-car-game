package com.strada.game.world;

import android.content.res.AssetManager;
import android.opengl.GLES30;
import android.util.Log;

import com.strada.game.graphics.LightingSystem;
import com.strada.game.graphics.Mat4;
import com.strada.game.graphics.Mesh;
import com.strada.game.graphics.ShaderCommon;
import com.strada.game.graphics.ShaderProgram;

import java.io.IOException;
import java.io.InputStream;

/**
 * Driver compartment (cockpit.js static parts): cabin trim and
 * steering wheel meshes per car drawn in car space with the simplified
 * trim material (surface palette ported from cabin()), the wheel
 * counter-rotating with steering about the column pivot, and the
 * transparency-sorted glass. Gloves/hands posing, instrument gauges,
 * hide grain and weather pane shaders follow in the next batch.
 */
public final class CockpitSystem {
    private static final String TAG = "StradaCockpit";
    private static final double[] WHEEL_FACTOR = {9.52, 7.37, 10.8};

    private CockpitData.Cabin[] cabins;
    private Mesh[][] trimMeshes; // [car][0=cabin,1=wheel]
    private Mesh[] glassMeshes;
    private Mesh[] gloveMeshes;
    private ShaderProgram trimProgram, glassProgram;
    private int hideTex;
    private boolean ready;
    private final GripPose grip = new GripPose();

    /** Shadow camera set by WorldManager each frame, like VillageSystem. */
    public float[] shadowVP;
    public boolean shadowEnabled;

    public void init(AssetManager assets) {
        dispose();
        try {
            byte[] bytes;
            try (InputStream in = assets.open("models/cockpit.bin")) {
                bytes = in.readAllBytes();
            }
            cabins = CockpitData.parse(bytes);
            trimMeshes = new Mesh[3][2];
            glassMeshes = new Mesh[3];
            gloveMeshes = new Mesh[3];
            for (int i = 0; i < 3; i++) {
                trimMeshes[i][0] = build(cabins[i].cabin);
                trimMeshes[i][1] = build(cabins[i].wheel);
                glassMeshes[i] = build(cabins[i].glass);
                gloveMeshes[i] = cabins[i].gloves != null ? build(cabins[i].gloves) : null;
            }
            trimProgram = new ShaderProgram(TRIM_VERT, ShaderCommon.HEAD + TRIM_FRAG);
            glassProgram = new ShaderProgram(GLASS_VERT, ShaderCommon.HEAD + GLASS_FRAG);
            hideTex = uploadHide(HideGrainData.bakeRgba());
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Cockpit unavailable", e);
            ready = false;
        }
    }

    private static int uploadHide(byte[] rgba) {
        int[] ids = new int[1];
        GLES30.glGenTextures(1, ids, 0);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0]);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT);
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT);
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 256, 256, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, java.nio.ByteBuffer.wrap(rgba));
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D);
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0);
        return ids[0];
    }

    private static Mesh build(CockpitData.MeshData m) {
        int n = m.vertexCount();
        float[] v = new float[n * 11];
        for (int i = 0; i < n; i++) {
            int o = i * 11;
            v[o] = m.positions[i * 3];
            v[o + 1] = m.positions[i * 3 + 1];
            v[o + 2] = m.positions[i * 3 + 2];
            v[o + 3] = m.normals[i * 3];
            v[o + 4] = m.normals[i * 3 + 1];
            v[o + 5] = m.normals[i * 3 + 2];
            v[o + 6] = m.uv[i * 2];
            v[o + 7] = m.uv[i * 2 + 1];
            v[o + 8] = m.finish[i * 3];
            v[o + 9] = m.finish[i * 3 + 1];
            v[o + 10] = m.finish[i * 3 + 2];
        }
        return new Mesh(v, m.indices, new int[]{0, 1, 2, 3}, new int[]{3, 3, 2, 3});
    }

    /** Seat eye position in car-local space (cockpit.js update eye formula). */
    public float[] seatEye(double ax, double ay, double heave, double shake) {
        double lateral = Math.max(-14, Math.min(14, ay));
        double accel = Math.max(-14, Math.min(14, ax));
        return new float[]{
                (float) (-.345 - lateral * .00054),
                (float) (1.105 - heave * .24 + shake * .45),
                (float) (.18 + accel * .00094)};
    }

    public void draw(float[] vp, float[] carMatrix, int carId, float[] eye, LightingSystem light,
                     double steer, double revs, float brake, float lamps, float[] paintRgb,
                     float[] dialAngle, float[] shiftPull, float[] controls, float clutch) {
        if (!ready || cabins == null) return;
        int id = Math.max(0, Math.min(2, carId));
        CockpitData.Cabin cabin = cabins[id];
        double wheelAngle = Math.max(-4.43, Math.min(4.43, -steer * WHEEL_FACTOR[id]));
        grip.pose(id, wheelAngle);
        // Cabin trim.
        drawTrim(trimMeshes[id][0], carMatrix, vp, carId, eye, light, revs, brake, lamps, paintRgb,
                dialAngle, shiftPull, controls, clutch);
        // Wheel on its column pivot with steering rotation.
        float[] wheelModel = carMatrix.clone();
        Mat4.translate(wheelModel, cabin.seatX, cabin.seatY, cabin.seatZ);
        Mat4.rotateX(wheelModel, cabin.seatPhi);
        Mat4.rotateZ(wheelModel, (float) wheelAngle);
        drawTrim(trimMeshes[id][1], wheelModel, vp, carId, eye, light, revs, brake, lamps, paintRgb,
                dialAngle, shiftPull, controls, clutch);
        if (gloveMeshes[id] != null) {
            drawTrim(gloveMeshes[id], wheelModel, vp, carId, eye, light, revs, brake, lamps, paintRgb,
                    dialAngle, shiftPull, controls, clutch);
        }
        // Glass (transparent, depth write off).
        glassProgram.use();
        setCommon(glassProgram, carMatrix, vp, eye, light);
        glassProgram.setVec3("uPaintRGB", paintRgb[0], paintRgb[1], paintRgb[2]);
        android.opengl.GLES30.glEnable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glBlendFunc(android.opengl.GLES30.GL_SRC_ALPHA,
                android.opengl.GLES30.GL_ONE_MINUS_SRC_ALPHA);
        android.opengl.GLES30.glDepthMask(false);
        glassMeshes[id].draw();
        android.opengl.GLES30.glDisable(android.opengl.GLES30.GL_BLEND);
        android.opengl.GLES30.glDepthMask(true);
    }

    private void drawTrim(Mesh mesh, float[] model, float[] vp, int carId, float[] eye, LightingSystem light,
                          double revs, float brake, float lamps, float[] paintRgb,
                          float[] dialAngle, float[] shiftPull, float[] controls, float clutch) {
        trimProgram.use();
        setCommon(trimProgram, model, vp, eye, light);
        trimProgram.setVec3("uPaintRGB", paintRgb[0], paintRgb[1], paintRgb[2]);
        trimProgram.setFloat("uModelID", carId);
        trimProgram.setFloat("uRevs", Math.max(0, Math.min(1.12f, (float) revs)));
        trimProgram.setFloat("uBrake", brake);
        trimProgram.setFloat("uLamps", lamps);
        float[] palms = new float[8], sleeves = new float[8], wrists = new float[6];
        for (int i = 0; i < 2; i++) {
            System.arraycopy(grip.palms[i], 0, palms, i * 4, 4);
            System.arraycopy(grip.sleeves[i], 0, sleeves, i * 4, 4);
            System.arraycopy(grip.wrists[i], 0, wrists, i * 3, 3);
        }
        trimProgram.setVec4Array("palms", palms, 2);
        trimProgram.setVec4Array("sleeves", sleeves, 2);
        trimProgram.setVec3Array("wrists", wrists, 2);
        trimProgram.setVec2("gripCurve", (float) grip.gripCurve[0], (float) grip.gripCurve[1]);
        trimProgram.setVec4("gripShade", (float) grip.gripShade[0], (float) grip.gripShade[1],
                (float) grip.gripShade[2], (float) grip.gripShade[3]);
        trimProgram.setVec4("dialAngle", dialAngle[0], dialAngle[1], dialAngle[2], dialAngle[3]);
        trimProgram.setVec2("shiftPull", shiftPull[0], shiftPull[1]);
        trimProgram.setVec4("controls", controls[0], controls[1], controls[2], controls[3]);
        trimProgram.setFloat("clutch", clutch);
        trimProgram.setFloat("sweep", 0f);
        trimProgram.setVec4("foldA", 0, 0, 0, 0);
        trimProgram.setVec4("foldB", 0, 0, 0, 0);
        trimProgram.setVec4Array("wingRig", new float[]{1, 0, 0, 0, 1, 0, 0, 0}, 2);
        trimProgram.setVec2("wingRise", 0, 0);
        trimProgram.setInt("uHide", 1);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, hideTex);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
        mesh.draw();
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE1);
        android.opengl.GLES30.glBindTexture(android.opengl.GLES30.GL_TEXTURE_2D, 0);
        android.opengl.GLES30.glActiveTexture(android.opengl.GLES30.GL_TEXTURE0);
    }

    private void setCommon(ShaderProgram p, float[] model, float[] vp, float[] eye, LightingSystem light) {
        p.setMatrix4("uModel", model);
        float[] mvp = new float[16];
        Mat4.multiply(mvp, vp, model);
        p.setMatrix4("uMVP", mvp);
        p.setVec3("uLightDir", light.sunDir[0], light.sunDir[1], light.sunDir[2]);
        p.setVec3("uSunColor", light.sunColor[0], light.sunColor[1], light.sunColor[2]);
        p.setVec3("uAmbient", light.ambient[0], light.ambient[1], light.ambient[2]);
        p.setVec3("uFogColor", light.fogColor[0], light.fogColor[1], light.fogColor[2]);
        p.setVec3("uEye", eye[0], eye[1], eye[2]);
        p.setFloat("uFogStart", light.fogStart);
        p.setFloat("uFogEnd", light.fogEnd);
        if (shadowVP != null) {
            p.setMatrix4("uLightVP", shadowVP);
            p.setInt("uShadowMap", 2);
            p.setFloat("uShadowEnabled", shadowEnabled ? 1f : 0f);
        } else {
            p.setFloat("uShadowEnabled", 0f);
        }
    }

    public void dispose() {
        if (trimMeshes != null) {
            for (Mesh[] pair : trimMeshes) {
                if (pair != null) for (Mesh m : pair) if (m != null) m.dispose();
            }
        }
        trimMeshes = null;
        if (glassMeshes != null) {
            for (Mesh m : glassMeshes) if (m != null) m.dispose();
        }
        glassMeshes = null;
        if (gloveMeshes != null) {
            for (Mesh m : gloveMeshes) if (m != null) m.dispose();
        }
        gloveMeshes = null;
        if (hideTex != 0) android.opengl.GLES30.glDeleteTextures(1, new int[]{hideTex}, 0);
        hideTex = 0;
        try {
            if (trimProgram != null) trimProgram.dispose();
            if (glassProgram != null) glassProgram.dispose();
        } catch (RuntimeException ignored) { }
        trimProgram = glassProgram = null;
        cabins = null;
        ready = false;
    }

    // ---------------------------------------------------------------- shaders

    private static final String TRIM_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec3 aFinish;
            uniform mat4 uMVP,uModel;
            uniform vec4 palms[2],sleeves[2],gripShade;
            uniform vec2 gripCurve;
            uniform vec3 wrists[2];
            uniform vec4 dialAngle;
            uniform vec2 shiftPull;
            uniform vec4 controls;
            uniform float clutch,sweep,modelID;
            uniform vec4 foldA,foldB;
            uniform vec4 wingRig[2];
            uniform vec2 wingRise;
            out vec3 vP;
            out vec3 vN;
            out vec2 vUv;
            out vec3 vLocal;
            out vec3 vFinish;
            vec3 twist(vec3 p,vec4 q){return p+2.*cross(q.xyz,cross(q.xyz,p)+q.w*p);}
            vec3 rail(vec2 xy){
              float u=xy.x/.815,t=xy.y/.974;
              float width=.815-(modelID>1.5?.178:.197)*t;
              float crown=sin(3.14159265*t);
              float h=mix(.773+.058*u*u,1.331-.061*u*u,t)+.009*crown;
              float y=mix(1.02-.409*u*u,.19-.18*u*u,t)+.029*crown;
              return vec3(u*width,h,-y);
            }
            vec3 wiper(vec2 arm,bool driver,float amount){
              float a=driver?.037+amount*1.584:.012+amount*1.271;
              vec2 axis=driver?vec2(-.652,.012):vec2(-.042,.002);
              vec2 plane=axis+mat2(cos(a),sin(a),-sin(a),cos(a))*arm;
              return rail(plane);
            }
            void crease(inout vec3 p,vec4 hit,inout float bent){
              float mag=hit.y;
              if(mag<=.0)return;
              vec2 uv=vec2(p.x-hit.x,-p.z-hit.z);
              float lobe=exp(-(uv.x*uv.x*hit.w+uv.y*uv.y*3.1));
              float onset=smoothstep(.949,1.35,-p.z);
              float strength=mag*lobe*onset;
              float crossfold=uv.y*20.+uv.x*8.+1.8*sin(uv.x*7.);
              float ridge=1.-abs(sin(crossfold));
              float wrinkle=.47*ridge*ridge+.26*sin(uv.x*38.-uv.y*8.)+.16*sin(uv.x*74.+uv.y*13.);
              p.y+=strength*(.18+.064*wrinkle-.23*smoothstep(-.02,.37,uv.y));
              p.z+=strength*(.224+wrinkle*.061);
              p.x-=strength*(.073*sign(hit.x)+.051*uv.x);
              bent=max(bent,strength);
            }
            vec3 movePanel(vec3 p,int id,vec2 coord,inout float bent){
              bent=0.;
              if(id>=40&&id<=43){
                bool driver=(id==40||id==42);
                if(sweep>0.)p+=wiper(coord,driver,sweep)-wiper(coord,driver,0.);
              }else if(p.z<-.889&&(id==18||id==44)){
                crease(p,foldA,bent);
                crease(p,foldB,bent);
              }
              return p;
            }
            vec2 rollPointer(vec2 v,vec2 cs){
              return vec2(dot(v,cs),v.y*cs.x-v.x*cs.y);
            }
            void main(){
              vec3 displaced;
              vec3 posedNormal=aNormal;
              int role=int(aFinish.z+.5);
              float occ=aFinish.y;
              float bent=0.;
              if((aFinish.x>=45.&&aFinish.x<=53.)||aFinish.x==57.||aFinish.x==69.){
                int side=aPos.x>0.?1:0;
                float t=clamp((-.028-aPos.y)/.083,0.,1.);
                float arm=t*t*(3.-2.*t);
                vec4 palm=palms[side];
                vec4 pose=normalize(mix(palm,sleeves[side],arm));
                vec3 joint=vec3(sign(aPos.x)*.214,-.054,.074);
                vec3 offset=aPos-joint;
                float curve=gripCurve[side];
                if(abs(curve)>.00001&&aPos.y>-.087){
                  float reach=aPos.y>0.?.044:.028;
                  float tt=min(1.,abs(aPos.y)/reach);
                  float uu=min(1.,(aPos.y+.087)/.043);
                  float ss=tt*tt*(3.-2.*tt),ww=uu*uu*(3.-2.*uu);
                  offset.x+=curve*ss*ww;
                  float slope=6.*(sign(aPos.y)*ww*tt*(1.-tt)/reach+ss*uu*(1.-uu)/.043);
                  posedNormal.y-=curve*slope*aNormal.x;
                }
                displaced=wrists[side];
                if(aPos.y<-.028){
                  vec3 line=vec3(sign(aPos.x)*.272,-1.,.364);
                  float distanceFromWrist=-aPos.y-.054;
                  float handLength=.083*(t-t*t*t*(1.-.5*t))-.026;
                  float armLength=distanceFromWrist-handLength;
                  offset-=line*distanceFromWrist;
                  displaced+=twist(line,palm)*handLength+twist(line,sleeves[side])*armLength;
                  float lift=smoothstep(.02,.138,wrists[side].y);
                  displaced.xy+=vec2(sign(aPos.x)*min(.034,.213*armLength),-.018*arm)*lift;
                }
                displaced+=twist(offset,pose);
                if(modelID<1.5&&aPos.z<.002&&abs(displaced.x)<.161&&displaced.y>-.062&&displaced.y<.094){
                  float x=abs(displaced.x),y=displaced.y;
                  float pull=side==0?shiftPull.x:shiftPull.y;
                  float travel=pull*smoothstep(.081,.134,x);
                  float reach=smoothstep(-.062,-.048,y)*(1.-smoothstep(.079,.094,y));
                  float contact=reach*smoothstep(.094,.106,x)*(1.-smoothstep(.143,.161,x));
                  float curl=role>=7?(1.-smoothstep(.143,.17,abs(aPos.x)))*(1.-smoothstep(-.032,.002,aPos.z)):0.;
                  y-=modelID<.5?.003:.008;
                  float cap=smoothstep(.022,.034,y)*(1.-smoothstep(.060,.071,y))*(1.-smoothstep(.132,.14,x));
                  float depth=-.03822+.00144*cap+.00979*travel*(1.-curl)-displaced.z;
                  float compression=.5*(depth+sqrt(depth*depth+5.33e-7));
                  displaced.yz+=contact*(vec2(modelID<.5?-.00024:.00014,.00979)*travel*curl+vec2(0.,compression));
                }
                posedNormal=twist(posedNormal,pose);
              }else if(role>=11){
                displaced=aPos;
                if(role==14){
                  float extension=(aPos.y-.347)*4.;
                  displaced.xz+=controls.zw*clamp(extension,0.,1.);
                  if(extension>0.&&extension<1.)
                    posedNormal.y-=4.*dot(controls.zw,aNormal.xz);
                }else{
                  float a=role==11?.225*controls.x:role==12?.172*controls.y:.316*clutch;
                  vec2 axis=vec2(.475,-.611);
                  mat2 pedal=mat2(cos(a),sin(a),-sin(a),cos(a));
                  displaced.yz=axis+pedal*(aPos.yz-axis);
                  posedNormal.yz=pedal*aNormal.yz;
                }
              }else if(role==9||role==10){
                int slot=role-9;
                vec4 f=wingRig[slot];
                mat2 spin=mat2(f.x,-f.y,f.y,f.x);
                displaced=aPos;
                displaced.xz=spin*aPos.xz+f.zw;
                posedNormal.xz=spin*aNormal.xz;
                if(wingRise[slot]<-1.)displaced=vec3(0.,0.,1.);
                else displaced.y+=wingRise[slot];
              }else if(role>0){
                if(role<=2){
                  float pull=role==1?shiftPull.x:shiftPull.y;
                  displaced=aPos+vec3(0.,.0024,.0095)*pull*smoothstep(.081,.134,abs(aPos.x+.345));
                }else{
                  float a=role==3?dialAngle.x:role==4?dialAngle.y:role==5?dialAngle.z:dialAngle.w;
                  float x=role==3?151.:role==4?-151.:role==5?-386.:386.;
                  vec3 axis=vec3(-.345,.812,-.583);
                  if(modelID>1.5)axis+=vec3(x/2400.,-.012,0.);
                  else if(role==4||role==5)axis.x+=role==4?-.125:.125;
                  vec2 cs=vec2(cos(a),sin(a));
                  vec3 up3=vec3(0.,cos(.348),-sin(.348));
                  vec3 dd=aPos-axis;
                  vec2 v2=vec2(dd.x,dot(dd,up3));
                  vec2 changed=mat2(cs.x,-cs.y,cs.y,cs.x)*v2-v2;
                  displaced=axis+dd+vec3(changed.x,0.,0.)+up3*changed.y;
                  vec3 dn=aNormal;
                  vec2 nv2=vec2(dn.x,dot(dn,up3));
                  vec2 nchanged=mat2(cs.x,-cs.y,cs.y,cs.x)*nv2-nv2;
                  posedNormal=dn+vec3(nchanged.x,0.,0.)+up3*nchanged.y;
                }
              }else{
                int id=int(aFinish.x+.5);
                displaced=movePanel(aPos,id,aUv,bent);
              }
              vLocal=aPos;
              vP=(uModel*vec4(displaced,1.)).xyz;
              vN=mat3(uModel)*posedNormal;
              vUv=aUv;
              vFinish=aFinish;
              gl_Position=uMVP*vec4(displaced,1.);
            }
            """;



    private static final String GLASS_VERT = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec3 aFinish;
            uniform mat4 uMVP,uModel;
            out vec3 vP;
            out vec3 vN;
            out vec2 vUv;
            out vec3 vLocal;
            out vec3 vFinish;
            void main(){
              vLocal=aPos;
              vP=(uModel*vec4(aPos,1.)).xyz;
              vN=mat3(uModel)*aNormal;
              vUv=aUv;
              vFinish=aFinish;
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    // Simplified cabin(): surface palette and specular response ported;
    // instruments/navigation/engraving/hide relief deferred (28b).
    private static final String TRIM_FRAG = ShaderCommon.HEAD + """
            uniform float uModelID,uRevs,uBrake,uLamps;
            uniform vec3 uPaintRGB;
            uniform sampler2D uHide;
            in vec3 vP;
            in vec3 vN;
            in vec2 vUv;
            in vec3 vLocal;
            in vec3 vFinish;
            out vec4 fragColor;
            void main(){
              int m=int(vFinish.x+.5);
              float occ=vFinish.y;
              vec3 V=safeNorm(uEye-vP);
              vec3 N=safeNorm(vN);
              if(dot(V,N)<0.)N=-N;
              if(m==20||m==21||(m>=54&&m<=56)){
                vec3 c=vec3(.03,.04,.05)+uSunColor*pow(sat(dot(N,safeNorm(uLightDir+V))),88.)*.25;
                fragColor=vec4(aerial(c,vP),.04);
                return;
              }
              if(m==22){
                fragColor=vec4(vec3(.6,.58,.52)*(.6+.4*occ),.04);
                return;
              }
              if(m==23){
                float x=abs(vUv.x-.5)*2.;
                float y=abs(vUv.y-.5);
                float r=length(vec2(max(0.,x-.944)*5.97,y));
                float face=1.-smoothstep(.26,.497,r);
                float bar=1.-smoothstep(.079,.247,r);
                float on=smoothstep(.555,.74,uRevs);
                float travel=.108+.856*smoothstep(.57,.917,uRevs);
                float lit=on*(1.-smoothstep(travel-.041,travel+.025,x));
                vec3 tone=mix(vec3(1.,.633,.247),vec3(1.,.117,.027),smoothstep(.871,.937,uRevs));
                float ridge=1.-smoothstep(.0,.118,abs(vUv.y-.806));
                vec3 glass=vec3(.043,.047,.051)+face*vec3(.017,.026,.032)+.105*ridge;
                fragColor=vec4(glass+tone*((.869*bar+.31*face)*lit+.041*bar),.04);
                return;
              }
              if(m==24||m==25){
                vec3 R=reflect(-V,N);
                vec3 zenith=mix(uAmbient*1.7,uSunColor*.45,.4);
                vec3 env=mix(uFogColor,zenith,smoothstep(-.08,.65,R.y));
                fragColor=vec4(env*.8,.04);
                return;
              }
              if(m>=70&&m<=73){
                float state=m==70?uBrake:m==71?uLamps:m==72?uBrake:uRain;
                vec3 lens=m==73?vec3(.373,.84,1.):m==72?vec3(1.,.181,.065):vec3(1.,.621,.165);
                vec2 p=abs(vUv-.5);
                float rim=smoothstep(.271,.502,length(vec2(max(0.,p.x-.395)*4.2,p.y)));
                float led=smoothstep(.025,.324,state);
                vec3 body=vec3(.032,.036,.038)+lens*(.027+led*.834)*(1.-.42*rim);
                fragColor=vec4(body,.04);
                return;
              }
              if(m==39){ fragColor=vec4(vec3(.58,.972,.643),.04); return; }
              if(m==61||m==62){
                vec3 ink=m==62?vec3(1.,.199,.068):vec3(.939,.923,.852);
                fragColor=vec4(ink*(.797+.203*sat(dot(V,N))),.04);
                return;
              }
              bool classic=uModelID>1.5;
              bool track=uModelID>.5&&!classic;
              vec3 thread=classic?vec3(.81,.573,.343):track?vec3(.812,.151,.078):vec3(.834,.643,.415);
              vec3 lacquer=classic?vec3(.514,.226,.103):track?vec3(.758,.091,.045):vec3(.794,.405,.064);
              vec3 base=vec3(.157,.162,.169);
              float spec=.064,smoothness=.21,metal=0.;
              if(m==0)base=classic?vec3(.429,.241,.131):vec3(.127,.125,.12);
              else if(m==1)base=vec3(.199,.201,.205);
              else if(m==2)base=vec3(.155,.153,.149);
              else if(m==3){base=vec3(.056,.065,.072);spec=.027;}
              else if(m==4)base=vec3(.184,.19,.198);
              else if(m==5){base=vec3(.038,.042,.048);spec=.219;smoothness=.878;}
              else if(m==6||m==31){base=vec3(.622,.631,.635);metal=.763;spec=.671;smoothness=m==6?.567:.817;}
              else if(m==7){base=vec3(.794,.795,.771);metal=.967;spec=.917;smoothness=.935;}
              else if(m==8||m==29){base=vec3(.302,.308,.317);metal=.652;spec=.457;smoothness=.63;}
              else if(m==9){base=vec3(.144,.151,.159);spec=.177;smoothness=.755;}
              else if(m==10){base=lacquer;spec=.127;smoothness=.791;}
              else if(m==11||m==12){base=thread;spec=.065;smoothness=.327;}
              else if(m==13){base=vec3(.449,.242,.124);spec=.182;smoothness=.758;}
              else if(m==14){base=vec3(.533,.345,.197);}
              else if(m==15){base=classic?vec3(.508,.306,.179):vec3(.227,.224,.219);}
              else if(m==16||m==36){base=vec3(.169,.173,.18);spec=.101;smoothness=.499;}
              else if(m==17){base=vec3(.053,.06,.062);spec=.012;}
              else if(m==18){base=uPaintRGB;spec=.206;smoothness=.949;}
              else if(m==28){base=vec3(.967,.202,.045);spec=.138;smoothness=.632;}
              else if(m==30){base=vec3(.126,.133,.141);spec=.114;smoothness=.456;}
              else if(m==32){base=vec3(.086,.098,.107);}
              else if(m==33){base=vec3(.493,.172,.074);spec=.166;smoothness=.85;}
              else if(m==34){base=vec3(.845,.829,.751);spec=.156;smoothness=.831;}
              else if(m==35){base=classic?vec3(.543,.316,.172):vec3(.153,.155,.159);}
              else if(m==37){base=vec3(.138,.137,.14);}
              else if(m==38){base=vec3(.034,.042,.049);spec=.014;}
              else if(m==40||m==41){base=vec3(.104,.112,.119);spec=.092;smoothness=.493;}
              else if(m==42||m==43){base=vec3(.039,.042,.044);spec=.019;smoothness=.211;}
              else if(m==45)base=classic?vec3(.319,.171,.098):vec3(.128,.134,.139);
              else if(m==46)base=classic?vec3(.401,.239,.14):vec3(.179,.183,.186);
              else if(m==47)base=classic?vec3(.252,.124,.065):track?vec3(.101,.107,.116):vec3(.136,.138,.141);
              else if(m==48)base=classic?vec3(.701,.486,.302):thread*(track?.848:.713);
              else if(m==49)base=vec3(.805,.784,.737);
              else if(m==50)base=classic?vec3(.148,.133,.127):vec3(.109,.116,.127);
              else if(m==51)base=classic?vec3(.764,.519,.313):vec3(.437,.439,.446);
              else if(m==52)base=vec3(.077,.085,.091);
              else if(m==57){base=classic?vec3(.775,.543,.346):vec3(.629,.577,.502);spec=.043;}
              else if(m==58){base=vec3(.728,.584,.387);metal=.752;spec=.724;smoothness=.728;}
              else if(m==59){base=classic?vec3(.486,.248,.117):vec3(.553,.322,.167);}
              else if(m==60){base=track?vec3(.527,.076,.031):classic?vec3(.438,.271,.118):vec3(.656,.414,.184);spec=.114;smoothness=.647;}
              else if(m==63){base=vec3(.054,.058,.063);spec=.174;smoothness=.847;}
              else if(m==64){base=vec3(.613,.602,.578);metal=.811;spec=.473;smoothness=.567;}
              else if(m==65){base=vec3(.349,.215,.132);spec=.169;smoothness=.689;}
              else if(m==66){base=vec3(.529,.503,.479);metal=.571;spec=.478;smoothness=.528;}
              else if(m==67){base=vec3(.183,.181,.178);}
              else if(m==68)base=classic?vec3(.251,.134,.069):vec3(.112,.111,.116);
              else if(m==69)base=classic?vec3(.163,.088,.054):vec3(.076,.081,.087);
              else if(m==74){base=vec3(.055,.399,.225);spec=.194;smoothness=.837;}
              else if(m==75){base=vec3(.369,.203,.121);}
              else if(m==76){base=vec3(.772,.739,.692);metal=.729;spec=.479;smoothness=.467;}
              else if(m==77){base=vec3(.748,.084,.049);spec=.139;smoothness=.704;}
              else if(m==78){base=vec3(.032,.039,.042);spec=.009;smoothness=.146;}
              else if(m==79){base=vec3(.746,.719,.685);metal=.884;spec=.69;smoothness=.748;}
              else if(m==80){base=vec3(.14,.138,.136);}
              else base=vec3(.21);
              bool suede=m==2||m==15||m==46||m==50||m==67;
              bool leather=(m>=45&&m<=47)||m==0||m==1||m==14||m==35||m==37||m==59||m==68||m==69||m==75||m==80||suede;
              vec2 gp=leather?vUv:vLocal.xy+vLocal.z*vec2(.462,.836);
              float gscale=m>=45&&m<=47?14.36:suede?11.47:m==80?8.08:m==75?8.89:m==0?11.13:9.33;
              vec4 relief=texture(uHide,gp*(leather?gscale:6.84));
              N=normalize(N+vec3(relief.r-.5,relief.g-.5,relief.b-.5)*.55);
              float sh=surfaceLight(vP,N);
              float ndl=max(0.,dot(N,uLightDir));
              vec3 col=base*(ambientLight(N,vP)+uSunColor*(ndl+.163)*sh);
              float ndh=sat(dot(N,safeNorm(uLightDir+V)));
              col+=uSunColor*sh*spec*pow(ndh,mix(24.,260.,smoothness))*1.4;
              float fres=pow(1.-sat(dot(N,V)),5.);
              col+=metal*fres*uFogColor*.3;
              col*=mix(.55,1.,occ);
              fragColor=vec4(aerial(col,vP),1.);
            }
            """;

    private static final String GLASS_FRAG = ShaderCommon.HEAD + """
            in vec3 vP;
            in vec3 vN;
            in vec2 vUv;
            in vec3 vLocal;
            in vec3 vFinish;
            out vec4 fragColor;
            void main(){
              vec3 V=safeNorm(uEye-vP);
              vec3 N=safeNorm(vN);
              float fres=pow(1.-abs(dot(N,V)),2.);
              vec3 col=uFogColor*(.75+.45*fres);
              fragColor=vec4(col,.08+.3*fres);
            }
            """;
}
