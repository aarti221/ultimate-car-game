package com.strada.game.graphics;

/**
 * Hero-car paint/glass material (motor.js fragmentShader, non-LITE path):
 * finish-coded materials, clearcoat + metal reflections, nacre tint,
 * droplet beads from the capillary field (beads.png/fields.png),
 * dirt/mud film, tunnel ceiling-light streaks and emissive lamp lenses.
 *
 * <p>Substitutions vs the original: the reflection cube probe is an
 * analytic sky/sun gradient (no probe capture pass exists in this
 * renderer yet — R7); the rolling-wheel shader (wheelFinish/vWheel,
 * rim designs, arch liners), racing livery (coachFinish) and cabin
 * glazing views are not ported — wheels are posed on the CPU as before
 * and window panes keep only their altered specular response. Fog is
 * the renderer's linear mix rather than the original aerial().
 */
public final class MotorShader {
    private MotorShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aFinish;
            uniform mat4 uModel,uViewProj;
            out vec3 vLocal;
            out vec3 vWorld;
            out vec3 vNormal;
            out vec3 vFace;
            out vec2 vFinish;
            void main(){
              vec4 world=uModel*vec4(aPos,1.0);
              vLocal=aPos;
              vFace=aNormal;
              vWorld=world.xyz;
              vNormal=mat3(uModel)*aNormal;
              vFinish=aFinish;
              gl_Position=uViewProj*world;
            }
            """;

    public static final String FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec3 vLocal;
            in vec3 vWorld;
            in vec3 vNormal;
            in vec3 vFace;
            in vec2 vFinish;
            uniform vec3 uPaint,uLightDir,uSunColor,uAmbient,uFogColor,uEye;
            uniform vec3 uPlayerPos,uPlayerDir,uTunnelHue;
            uniform vec4 uCoatState;
            uniform vec3 uSillState;
            uniform float uFogStart,uFogEnd,uBrake,uLamps,uReverse,uDamp,uOdometer,uUnder;
            uniform sampler2D uBeads,uFields;
            uniform sampler2D uShadowMap;
            uniform mat4 uLightVP;
            uniform float uShadowEnabled;
            out vec4 fragColor;
            float sat(float x){return clamp(x,0.,1.);}
            float pow5(float t){float q=t*t;return q*q*t;}
            vec3 safeNorm(vec3 x){return x*inversesqrt(max(1.e-8,dot(x,x)));}
            float shadowFactor(vec3 P,vec3 n){
              if(uShadowEnabled<.5) return 1.;
              vec4 lp=uLightVP*vec4(P+n*.036+uLightDir*.034,1.);
              vec3 proj=lp.xyz/lp.w*.5+.5;
              if(proj.x<0.||proj.x>1.||proj.y<0.||proj.y>1.) return 1.;
              float depth=texture(uShadowMap,proj.xy).r;
              float bias=clamp(.002*(1.1-dot(n,uLightDir)),.0004,.004);
              return proj.z-bias>depth?.3:1.;
            }
            vec3 envMap(vec3 R,float blur){
              vec3 zenith=mix(uAmbient*1.7,uSunColor*.45,.4);
              vec3 col=mix(uFogColor*.92,zenith,smoothstep(-.08,.65,R.y));
              col+=uSunColor*pow(sat(dot(R,uLightDir)),24.)*.85;
              float rough=clamp(blur*.16,0.,.8);
              return mix(col,(uFogColor+uAmbient)*.5,rough);
            }
            vec3 finishColor(int m){
              if(m==0)return uPaint;
              if(m==1)return vec3(.025,.038,.049);
              if(m==2)return vec3(.032,.035,.042);
              if(m==3)return vec3(.021,.022,.026);
              if(m==4)return vec3(.38,.395,.427);
              if(m==5)return vec3(.58,.584,.589);
              if(m==6)return vec3(.072,.071,.074);
              if(m==7)return vec3(.39,.009,.023);
              if(m==8||m==9)return vec3(.54,.014,.028);
              if(m==10)return vLocal.z< -1.38?vec3(.143,.174,.198):vec3(.74,.81,.94);
              if(m==11)return vec3(.91,.891,.813);
              if(m==12)return vec3(.02,.197,.54);
              if(m==13)return vec3(.95,.634,.038);
              if(m==14)return vec3(.053,.056,.064);
              if(m==15)return vec3(.126,.14,.164);
              if(m==16)return vec3(.74,.053,.015);
              if(m==17)return vec3(.23,.22,.21);
              if(m==18)return vec3(.092,.091,.088);
              if(m==19)return vec3(.018,.021,.023);
              if(m==20)return vec3(.39,.357,.293);
              return vec3(.11);
            }
            void main(){
              vec3 P=vWorld;
              vec3 V=normalize(uEye-P);
              vec3 N=normalize(vNormal);
              if(dot(N,V)<0.)N*=-1.;
              float occ=clamp(vFinish.y/255.,0.,1.);
              int m=int(vFinish.x+.5);
              vec3 base=finishColor(m);
              float satin=float(m==0);
              float nacre=0.;
              float clear=float(m==0||m==1||m==2||m==7||m==14);
              float metal=float(m==4||m==5||m==15||m==17);
              float matte=float(m==3||m==6||m==11||m==12||m>=18);
              float shade=shadowFactor(P,N);
              vec3 H=normalize(V+uLightDir);
              float sparkle=0.,drip=0.,film=0.,streak=0.;
              float varnish=float(m==0);
              float glass=float(m==1);
              vec3 microN=N;
              vec3 axis=abs(safeNorm(vFace));
              vec2 tex=vLocal.xy;
              if(axis.y>max(axis.x,axis.z))tex=vLocal.xz;
              else if(axis.x>axis.z)tex=vLocal.zy;
              vec4 d=texture(uBeads,tex*.899);
              vec4 textureGrain=texture(uFields,tex*vec2(1.82,.74)+.235);
              vec4 splatter=texture(uFields,tex*vec2(6.94,1.58));
              float noise=d.a-.5;
              float layer=smoothstep(.03,.46,N.y+.16);
              float drops=smoothstep(.082,.637,d.b)*smoothstep(.067,.81,d.b*2.04);
              float buildup=clamp(.188+textureGrain.g+.33*splatter.r,.251,1.);
              float moisture=uCoatState.x;
              float stream=uCoatState.w;
              float beadRoof=1.-smoothstep(.76,1.35,vLocal.y)*.276*uSillState.z;
              float moving=stream*glass*smoothstep(.193,.747,splatter.g)*smoothstep(.29,.571,textureGrain.r);
              float cling=(.521+.469*layer)*(.862+.138*textureGrain.r)-.089*glass;
              drip=min(.934,drops*moisture*clear*cling*buildup*beadRoof+.115*moving);
              vec3 Tn=normalize(cross(N,abs(N.y)<.8?vec3(0,1,0):vec3(0,0,1)));
              vec3 B=cross(N,Tn);
              vec2 slope=(d.rg-.5);
              vec2 warp=slope*drip*1.574;
              float nlBase=max(0.,dot(H,N));
              microN=normalize(N+warp.x*Tn+warp.y*B);
              vec2 peel=(textureGrain.rb-.5)*.0046+vec2(noise,-noise)*.0071;
              N=normalize(N+(peel.x*Tn+peel.y*B)*varnish);
              float dirtMask=(1.-smoothstep(.15,.83,vLocal.y+textureGrain.r*.127))*(.5+.5*axis.z);
              film=smoothstep(.32,.731,textureGrain.b*.46+splatter.g*.64+noise*.741)*dirtMask;
              streak=smoothstep(.348,.76,textureGrain.r*.57+splatter.g*.78)*dirtMask;
              base*=1.+noise*(.068+.12*float(m==6))-.041*drip;
              if(m==14){
                vec2 weave=tex*172.;
                vec2 a=fract(weave),k=floor(weave);
                float strand=mod(k.x+k.y,2.)<.5?a.x:a.y;
                base*=.98+.263*strand-.308*strand*strand*strand;
              }
              sparkle=(.43*pow(nlBase,112.)+.026)*noise*clear;
              float nv=sat(dot(N,V)),nl=max(0.,dot(N,uLightDir));
              float f=pow5(1.-nv);
              vec3 R=reflect(-V,N);
              float blur=m==6||m==3||m>=18?3.5:m==15?1.64:m==0?.07:0.;
              vec3 env=envMap(R,blur);
              float envY=dot(env,vec3(.317,.569,.114));
              float spec=.041+.20*clear+.508*metal;
              if(m==0)spec=.306+.057*uDamp;
              if(m==1)spec=.591;
              bool windowPane=m==1&&vLocal.y>.73&&vLocal.z> -1.32&&vLocal.z<1.69;
              if(windowPane)spec=.151+.026*uDamp;
              if(m==5)spec=.836;
              if(m==7)spec=.176;
              float coat=mix(spec,1.-matte*.79,f);
              vec3 ambient=uAmbient*(.847+.306*N.y+.055*N.x);
              float ndh=sat(dot(N,H));
              vec3 lit=base*(ambient+uSunColor*nl*shade);
              if(m==0)lit*=.673+.246*nv+.148*nl;
              vec3 reflection=max(vec3(0.),(env-.227)*1.266+.217)*(1.09+.227*f);
              vec3 color=lit*(1.-.59*coat)+reflection*coat;
              color+=sparkle;
              vec3 span=fwidth(N);
              float spread=.061*dot(span,span);
              vec2 focus=1./(1.+vec2(523.,2450.)*min(.029,spread));
              float gloss=pow(ndh,523.*focus.x)*1.17*focus.x+pow(ndh,2450.*focus.y)*4.6*focus.y;
              color+=uSunColor*shade*spec*(pow(ndh,38.)*.23+gloss);
              if(uUnder>.01){
                float station=uOdometer+dot(P-uPlayerPos,uPlayerDir);
                float beam=.5-.5*cos(station*.7853981634);
                vec3 shine=uTunnelHue*uUnder;
                float up=sat(N.y*.59+.35);
                color+=shine*base*(.285+.456*beam)*(.37+.72*up);
                float reflY=max(.035,R.y);
                vec3 spot=P+R*((6.28+uPlayerPos.y-P.y)/reflY);
                float x=abs(dot(spot-uPlayerPos,vec3(-uPlayerDir.z,0.,uPlayerDir.x)));
                float t=uOdometer+dot(spot-uPlayerPos,uPlayerDir);
                float edge=abs(mod(t,8.)-4.);
                float soft=exp(-abs(x-2.42)*2.454-max(0.,edge-1.)*1.477);
                color+=shine*soft*coat*smoothstep(.11,.384,R.y)*1.61;
              }
              vec3 wet=envMap(reflect(-V,microN),1.5);
              float keySpec=pow(sat(dot(microN,H)),88.)*shade;
              float beadGlint=pow(sat(dot(microN,normalize(vec3(-.69,.67,.316)))),13.);
              vec3 meniscus=wet*(.237+f*.388)+uSunColor*(1.576*keySpec+.154*beadGlint);
              color=mix(color,color*(.654-.152*f)+meniscus,drip);
              float right=smoothstep(-.4,.4,vLocal.x);
              float dirt=mix(uCoatState.y,uCoatState.z,right);
              float caked=mix(uSillState.x,uSillState.y,right);
              float low=1.-smoothstep(.08,.51,vLocal.y);
              float flung=1.-smoothstep(.043,.548,abs(abs(vLocal.x)-.866));
              float trail=smoothstep(-1.35,.76,vLocal.z)*flung+.22*low;
              float mineral=smoothstep(.362,.576,.54*textureGrain.g+.57*splatter.r-.14*noise);
              float veil=(.183+.624*dirt)*film+(.064+.469*dirt)*streak;
              float grains=(.411+trail)*(.34*dirt+.829*caked)*mineral*dirtMask;
              float mud=min(.91,veil+grains)*sat(varnish+.322*matte+.123*metal);
              vec3 earth=mix(vec3(.352,.297,.226),vec3(.165,.132,.102),sat(moisture*.87+stream*.33));
              earth*=.497+envY*.54+nl*shade*.68;
              color=mix(color,earth,mud);
              color*=mix(.088,1.,pow(occ,.907));
              color*=mix(.59,1.,smoothstep(.0,.47,vLocal.y+float(m==6||m==15||m==4)*.3));
              if(m==4||m==5)color+=ambient*.147*occ;
              if(m==11)color+=base*.224*occ;
              if(m==9)color+=vec3(1.,.139,.074)*(1.34+uBrake*1.56);
              if(m==8)color+=vec3(1.,.073,.04)*(.16+uBrake*2.7);
              if(m==1&&vLocal.z< -1.54&&abs(vLocal.x)>.38&&vLocal.y>.53){
                vec3 n=safeNorm(vFace);
                vec3 axisN=normalize(vec3(.076*sign(vLocal.x),.285,-1.));
                float incidence=sat(dot(n,axisN));
                float caustic=smoothstep(.937,.999,incidence)*smoothstep(.59,.98,nv);
                float rim=1.-smoothstep(.73,.88,incidence);
                vec3 tint=vec3(.074,.173,.266);
                color=color*(.591+.25*f)+(.061+.219*rim)*vec3(.41,.44,.68)*occ;
                color+=tint*(.48+1.69*uLamps)*caustic;
              }
              if(m==10){
                if(vLocal.z< -1.38){
                  vec3 bulb=vec3(.766,.891,1.);
                  float lobe=nv*nv;
                  float flux=(.514+.52*lobe+.452*lobe*lobe)*(.86+uLamps*1.89);
                  flux*=mix(.67,1.,occ);
                  if(vLocal.y<.53)flux*=.762;
                  color=.676*min(color,vec3(.53))+bulb*flux/(.89+.604*flux);
                }else{
                  color+=vec3(.78,.89,1.)*(vLocal.z>.7?(.08+uReverse*1.56):(.76+1.23*uLamps));
                }
              }
              float fogF=clamp((distance(P,uEye)-uFogStart)/(uFogEnd-uFogStart),0.,1.);
              fragColor=vec4(mix(color,uFogColor,fogF),1.);
            }
            """;
}
