package com.strada.game.graphics;

/**
 * Road surface material (surface.js roadFrag/glint): worn asphalt from
 * chip/weather/fields textures, antialiased edge/centre paint, wetness
 * and puddle response with rain rings, tunnel lamp pools baked into the
 * vertex tone, timing-stripe/finish chequer for timed runs, and
 * Fresnel environment reflection (gradient substitute for the planar
 * mirror map, R6). Player-only lamp pools; traffic lamp pools and the
 * bridge-seam plate tone are simplified out (see FEATURE_PARITY R4).
 */
public final class RoadShader {
    private RoadShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aCoord;
            layout(location=3) in vec3 aTone;
            uniform mat4 uMVP;
            out vec3 vP;
            out vec3 vN;
            out vec2 vCoord;
            out vec3 vPaint;
            void main(){
              vP=aPos;
              vN=aNormal;
              vCoord=aCoord;
              vPaint=aTone;
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uChip,uWeather,uFields;
            uniform vec3 uPlayerPos,uPlayerDir;
            uniform vec4 uLampOut;
            uniform float uBrakePower,uLampsOn,uTimedRun,uOdometer,uUnder,uDamp;
            in vec3 vP;
            in vec3 vN;
            in vec2 vCoord;
            in vec3 vPaint;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            vec2 rings(vec2 p,float t){
              vec2 id=floor(p);
              float phase=hash21(id)*12.584+t;
              float life=fract(phase);
              float r0=hash21(id+floor(phase)*5.97);
              vec2 center=vec2(r0,fract(133.71*r0))*.3+.35;
              vec2 q=fract(p)-center;
              float r=length(q);
              float x=(r-.34*life)*27.;
              float curve=sin(x*2.35)*max(0.,1.-abs(x*.318));
              float fade=(1.-smoothstep(.41,1.,life))*smoothstep(.0,.11,life);
              return q*inversesqrt(dot(q,q)+.001)*curve*fade;
            }
            vec3 localLight(vec3 w,vec3 p,vec3 axis,float brake,float lamps,float grain,vec4 bulbs,out float ao){
              vec3 delta=w-p;
              vec2 q=vec2(dot(delta.xz,vec2(-axis.z,axis.x)),dot(delta.xz,axis.xz));
              float d=abs(q.x);
              float mask=1.-smoothstep(.73,1.5,length(max(abs(q)-vec2(.12,1.25),vec2(0.))));
              float blob=(1.-smoothstep(.52,1.26,d))*(1.-smoothstep(1.43,2.52,abs(q.y)));
              float contact=(1.-smoothstep(.76,1.14,d))*(1.-smoothstep(1.742,2.351,abs(q.y)));
              ao=(1.-.91*blob)*(1.-.48*mask)*(1.-.697*contact);
              vec2 light=vec2(dot(uLightDir.xz,vec2(-axis.z,axis.x)),dot(uLightDir.xz,axis.xz));
              vec2 top=abs(q+light*2.166);
              vec2 belt=abs(q+light*1.418);
              float roof=(1.-smoothstep(.587,1.212,top.x))*(1.-smoothstep(.826,1.992,top.y));
              float flanks=(1.-smoothstep(.79,1.321,belt.x))*(1.-smoothstep(1.563,2.445,belt.y));
              ao*=1.-.507*(1.-uUnder)*(1.-uRain)*max(roof,flanks);
              float rr=d-.724+grain*.08;
              float fall=exp(-abs(q.y+2.25)*1.46);
              float streak=exp(-abs(q.y+2.644)*.596-rr*rr*23.42);
              vec3 tail=vec3(1.,.049,.021)*(fall*exp(-rr*rr*4.)+.39*streak)*(.187+.591*brake);
              vec3 head=vec3(1.,.943,.788)*(.088+.56*lamps);
              float cone=smoothstep(1.1,3.8,q.y)*(1.-smoothstep(5.,34.,q.y))*exp(-rr*rr/(.27+q.y*q.y*.037));
              float overlap=.215+.134*max(0.,q.y);
              float project=smoothstep(-overlap,overlap,q.x);
              float rear=smoothstep(-.446,.446,q.x);
              return tail*mix(bulbs.z,bulbs.w,rear)+head*cone*mix(bulbs.x,bulbs.y,project);
            }
            uniform sampler2D uMirrorMap;
            uniform mat4 uMirrorVP;
            uniform float uMirrorReady;
            vec3 envMap(vec3 R,float blur,vec3 world){
              if(uMirrorReady>.5){
                vec4 clip=uMirrorVP*vec4(world,1.);
                vec2 muv=clamp(clip.xy/max(clip.w,.0001)*.5+.5,vec2(.002),vec2(.998));
                return textureLod(uMirrorMap,muv,clamp(blur*1.4,0.,3.)).rgb;
              }
              vec3 zenith=mix(uAmbient*1.7,uSunColor*.45,.4);
              vec3 col=mix(uFogColor*.92,zenith,smoothstep(-.08,.65,R.y));
              col+=uSunColor*pow(sat(dot(R,uLightDir)),24.)*.85;
              return mix(col,(uFogColor+uAmbient)*.5,clamp(blur*.16,0.,.8));
            }
            void main(){
              vec3 P=vP;
              vec3 norm=normalize(vN);
              vec3 paint=vPaint;
              vec2 coord=vCoord;
              vec3 v=uEye-P;
              float dist=length(v);
              v/=max(dist,.001);
              float lane=abs(coord.x);
              float d=coord.y;
              vec2 uv=vec2(coord.x,d);
              vec4 rock=texture(uChip,uv*.359);
              vec4 grit=texture(uChip,uv*vec2(.129,.166)+.418);
              vec4 top=texture(uWeather,uv*vec2(.087,.071));
              vec4 shape=texture(uFields,uv*vec2(.044,.018));
              float fine=(rock.b-.5)*.8+(grit.b-.5)*.58;
              float large=(top.r-.5)*.55+(shape.z-.5)*.45;
              float grain=large+fine;
              float shoulder=smoothstep(3.63,4.52,lane+.19*grain);
              float sideGutter=smoothstep(3.85,4.334,lane+grain*.07);
              float laneWear=.5+.5*sin(lane*3.59+.3+shape.x*.49);
              float wear=smoothstep(.03,1.,laneWear)*smoothstep(.19,.62,lane)*(1.-shoulder);
              float inside=max(paint.r,max(paint.g,paint.b));
              float wet=uRain*.0+uDamp*(1.-inside*.442);
              float water=top.g*.95+shape.y*.39+.074*fine+.083*shoulder-wear*.053;
              float puddle=smoothstep(.643,.783,water+.029*uRain)*wet;
              float moisture=wet*sat(.28+water*.56+fine*.06+laneWear*.035);
              float rough=sat(.643-.31*moisture-.321*puddle);
              float shading=surfaceLight(P,norm)*(1.-inside);
              float shadow=shading*shading;
              vec3 amb=uAmbient*(.847+.306*norm.y+.055*norm.x)*mix(1.,.377,inside);
              float lampPhase=.5-.5*cos(d*.7853981634);
              float pool=exp(-.094*sq(lane-2.42));
              amb+=max(paint,vec3(0.))*(.264+.511*lampPhase)*(.39+.61*pool);
              vec3 sunColor=uSunColor*(.32+.41*max(0.,dot(norm,uLightDir)));
              vec3 base=mix(vec3(.321,.317,.318),vec3(.373,.347,.309),sideGutter);
              base+=large*.159+fine*.285;
              base*=1.-.091*wear-.19*moisture-.16*puddle;
              base-=top.a*.131;
              float fw=max(.002,fwidth(coord.x));
              float broken=1.-smoothstep(1.692,1.72+fwidth(d),abs(mod(d+5.,9.)-4.5));
              float x=lane+grain*.008;
              float edge=1.-smoothstep(.049-fw*.52,.06+fw*.54,abs(x-3.937));
              float stripe=1.-smoothstep(.05-fw*.45,.062+fw*.57,x);
              float lines=max(edge,stripe*broken);
              lines*=smoothstep(-.44,-.16,fine+.41*large-top.a*.57);
              base=mix(base,vec3(.812,.79,.719)+grain*.29,lines*.83);
              float spanAA=clamp(fwidth(d),.001,.53);
              if(uTimedRun>.5){
                float split=abs(d-round(d/4000.)*4000.);
                float border=1.-smoothstep(3.783-fw,3.8+fw,x);
                float cover=border*smoothstep(-.493,-.172,fine+.41*large-top.a*.57)*(1.-wear*.235);
                if(d>23995.&&d<24005.){
                  float linesAA=max(fw,spanAA);
                  float sx=sin((coord.x+.1725)*9.106065);
                  float sy=cos((d-24000.)*9.106065);
                  float aa=clamp(linesAA*6.28,.026,.99);
                  float blocks=.5+.5*clamp(sx/aa,-1.,1.)*clamp(sy/aa,-1.,1.)*(1.-smoothstep(.072,.325,linesAA));
                  vec3 flag=mix(vec3(.066,.065,.071),vec3(.895,.882,.804),blocks);
                  base=mix(base,flag+grain*.19,cover*(1.-smoothstep(.509-.54*spanAA,.526+.54*spanAA,split)));
                }else{
                  float center=1.-smoothstep(.079-.52*spanAA,.099+.52*spanAA,split);
                  float brass=1.-smoothstep(.024-.48*spanAA,.033+.48*spanAA,abs(split-.191));
                  vec3 gold=vec3(.952,.454,.047);
                  base=mix(base,vec3(.857,.835,.769)+grain*.19,cover*center);
                  base=mix(base,gold+grain*.124,cover*brass*(1.-smoothstep(.124,.482,spanAA)));
                }
              }
              float toothAA=clamp(fwidth(coord.x),.001,.173);
              if(paint.r<-.61){
                float along=(1.+paint.r)*2.;
                float pitch=abs(fract(coord.x*10.31)-.5);
                float slot=mix(.016,.047,1.-smoothstep(.19,.28+toothAA,pitch));
                float bed=(1.-smoothstep(.159-spanAA*.55,.181+spanAA*.55,along))*(1.-smoothstep(.101,.49,spanAA));
                float seal2=1.-smoothstep(slot-spanAA*.5,slot+.006+spanAA*.5,along);
                float fix=length(vec2(abs(fract(coord.x*3.51)-.5)*.2849,along-.112));
                float bolt=1.-smoothstep(.011-toothAA*.43,.016+toothAA*.45,fix);
                vec3 plate=vec3(.317,.309,.288)*(.93+grain*.19)-vec3(.123*bolt);
                plate=mix(plate,vec3(.041,.045,.049),seal2);
                base=mix(base,plate,bed);
                puddle*=1.-bed;
                moisture=mix(moisture,.21,bed);
              }
              float seal=1.-smoothstep(.006,.015,abs(x-4.106));
              base*=1.-.15*seal;
              float occlusion=1.-.44*smoothstep(3.96,4.588,lane)-.109*shoulder;
              float ao;
              vec3 artificial=localLight(P,uPlayerPos,uPlayerDir,uBrakePower,max(inside,uLampsOn),grain,uLampOut,ao);
              vec2 bump=(rock.rg-.5)*.87+(grit.rg-.5)*.36+(top.br-.5)*.21;
              if(uRain>.025&&inside<.88&&dist<24.&&puddle>.02){
                vec2 pulses=rings(uv*1.911,uClock*2.37)+rings(uv*2.746-.318,uClock*3.13)*.759;
                float strength=uRain*puddle*(1.-inside)*(1.-smoothstep(6.,24.,dist));
                bump+=pulses*strength*.783;
                artificial+=vec3(.247,.279,.326)*abs(pulses.x+pulses.y)*strength;
              }
              vec3 nr=normalize(norm+vec3(bump.x,0.,bump.y)*(.273-.208*puddle));
              vec3 halfWay=normalize(v+uLightDir);
              float nH=sat(dot(nr,halfWay));
              float fres=pow(1.-sat(dot(norm,v)),3.16);
              vec3 R=reflect(-v,nr);
              float lod=.29+rough*2.33;
              vec3 env=envMap(R,lod*1.4,P);
              float reflectivity=(.033+fres*.316)*moisture+(.31+.36*fres)*puddle+.036*fres;
              reflectivity*=(1.-lines*.34)*smoothstep(0.,.135,uDamp);
              reflectivity*=(1.-.61*shoulder)*(1.-smoothstep(75.,201.,dist));
              vec3 c=base*(amb+sunColor*shadow+artificial*.84)*occlusion;
              c=mix(c,env,reflectivity);
              float spec=.107*pow(nH,53.)+moisture*.287*pow(nH,284.)+puddle*1.91*pow(nH,1441.);
              float quartz=smoothstep(.601,.891,rock.b+.204*grit.b-.163*wear);
              float sparkle=pow(nH,114.)*quartz*(1.-.86*puddle);
              c+=uSunColor*(spec+.267*sparkle)*shading;
              if(inside>.01){
                vec3 R2=reflect(-v,nr);
                float h=max(.062,R2.y);
                vec3 ray=R2*(6.28/h);
                float rx=coord.x+dot(ray.xz,vec2(-uPlayerDir.z,uPlayerDir.x));
                float rs=d+dot(ray,uPlayerDir);
                float width=abs(abs(rx)-2.42);
                float dl=abs(mod(rs,8.)-4.);
                float bar=exp(-width*.94-max(0.,dl-1.12)*.81);
                c+=paint*(.07*pool*lampPhase+bar*(.048+.205*puddle))*smoothstep(.06,.434,h);
              }
              c+=artificial*(.21+moisture*.31+fine*.14);
              c*=ao;
              fragColor=vec4(aerial(c,P),1.);
            }
            """;
}
