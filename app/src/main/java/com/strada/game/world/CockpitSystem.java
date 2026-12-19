package com.strada.game.world;

import android.content.res.AssetManager;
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
    private ShaderProgram trimProgram, glassProgram;
    private boolean ready;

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
            for (int i = 0; i < 3; i++) {
                trimMeshes[i][0] = build(cabins[i].cabin);
                trimMeshes[i][1] = build(cabins[i].wheel);
                glassMeshes[i] = build(cabins[i].glass);
            }
            trimProgram = new ShaderProgram(TRIM_VERT, ShaderCommon.HEAD + TRIM_FRAG);
            glassProgram = new ShaderProgram(TRIM_VERT, ShaderCommon.HEAD + GLASS_FRAG);
            ready = true;
        } catch (IOException | RuntimeException e) {
            Log.e(TAG, "Cockpit unavailable", e);
            ready = false;
        }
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
                     double steer, double revs, float brake, float lamps, float[] paintRgb) {
        if (!ready || cabins == null) return;
        int id = Math.max(0, Math.min(2, carId));
        CockpitData.Cabin cabin = cabins[id];
        // Cabin trim.
        drawTrim(trimMeshes[id][0], carMatrix, vp, carId, eye, light, revs, brake, lamps, paintRgb);
        // Wheel on its column pivot with steering rotation.
        float[] wheelModel = carMatrix.clone();
        Mat4.translate(wheelModel, cabin.seatX, cabin.seatY, cabin.seatZ);
        Mat4.rotateX(wheelModel, cabin.seatPhi);
        double wheelAngle = Math.max(-4.43, Math.min(4.43, -steer * WHEEL_FACTOR[id]));
        Mat4.rotateZ(wheelModel, (float) wheelAngle);
        drawTrim(trimMeshes[id][1], wheelModel, vp, carId, eye, light, revs, brake, lamps, paintRgb);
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
                          double revs, float brake, float lamps, float[] paintRgb) {
        trimProgram.use();
        setCommon(trimProgram, model, vp, eye, light);
        trimProgram.setVec3("uPaintRGB", paintRgb[0], paintRgb[1], paintRgb[2]);
        trimProgram.setFloat("uModelID", carId);
        trimProgram.setFloat("uRevs", Math.max(0, Math.min(1.12f, (float) revs)));
        trimProgram.setFloat("uBrake", brake);
        trimProgram.setFloat("uLamps", lamps);
        mesh.draw();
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
