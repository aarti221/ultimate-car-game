package com.strada.game.graphics;

/**
 * Viaduct material (bridges.js bridgeFragment): dressed-masonry atlas
 * layers by finish code with planar projections, rust/ageing/runoff
 * weathering, enamel sign inlays, stay-cable distance coverage, and
 * the player's passing-light pools. Crash-light and reflection-pass
 * branches are simplified out.
 */
public final class BridgeShader {
    private BridgeShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aPackedNormal;
            layout(location=2) in vec4 aFinish;
            uniform mat4 uMVP,uModel,uView;
            uniform float uProj11;
            out vec3 vP;
            out vec3 vN;
            out vec2 vUv0;
            out vec4 vPigment;
            out float vLampPool;
            flat out float vKind;
            void main(){
              vKind=mod(aPackedNormal.w,32.);
              vec3 N=normalize(mat3(uModel)*aPackedNormal.xyz);
              vec3 world=(uModel*vec4(aPos,1.)).xyz;
              float mark=floor(aFinish.a*255.+.5);
              float axis=floor(mark/64.);
              vPigment=vec4(aFinish.rgb,mod(mark,64.)/63.);
              vLampPool=0.;
              vec2 uv0;
              if(vKind==3.){
                vLampPool=aFinish.b*2.-1.;
                uv0=vec2(2.,1.)*aFinish.xy;
                vPigment.rgb=vec3(.596078,.556863,.494118);
              }else if(vKind<8.){
                const float repeatM[8]=float[8](4.47,3.98,2.426,2.408,3.117,2.1,2.552,2.121);
                vec3 local=vec3(aPos.x,-aPos.z,aPos.y);
                uv0=vec2(axis<.5?local.y:local.x,axis>1.5?local.y:local.z)/repeatM[int(vKind)];
              }else{
                uv0=aFinish.xy;
                if(vKind<24.)vPigment.rgb=vec3(aFinish.z);
                if(vKind==24.)vPigment.rgb=vec3(1.,.817,.513);
              }
              vUv0=uv0;
              vN=N;
              vec4 view=uView*vec4(world,1.);
              vec3 wp=world;
              if(vKind==5.&&aFinish.r>.632){
                float radius=aFinish.r>.83?.077:.067;
                float extra=clamp(-view.z*.002137/max(uProj11,.001)-radius,0.,.196);
                wp+=N*extra;
              }
              vP=wp;
              gl_Position=uMVP*vec4(wp,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uCrossings,uChip,uFields;
            uniform vec3 uPlayerPos,uPlayerDir;
            uniform float uLampsOn,uBrakePower,uDamp;
            in vec3 vP;
            in vec3 vN;
            in vec2 vUv0;
            in vec4 vPigment;
            in float vLampPool;
            flat in float vKind;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            vec3 bridgeAtlas(vec2 p,float tile,vec2 du,vec2 dv){
              vec2 offset=vec2(mod(tile,4.),3.-floor(tile*.25))*.25;
              float margin=min(.049,.416*max(length(du),length(dv)));
              vec2 f=clamp(p,vec2(margin),vec2(1.-margin));
              vec2 coord=offset+(f*376.+4.)/1536.;
              return textureGrad(uCrossings,coord,clamp(du,-.111,.111)*.24479167,clamp(dv,-.111,.111)*.24479167).rgb;
            }
            vec3 perturbed(vec3 n,float h,float amp){
              vec3 dp1=dFdx(vP),dp2=dFdy(vP);
              vec3 a=cross(dp2,n),b=cross(n,dp1);
              float det=dot(dp1,a);
              float dx=dFdx(h),dy=dFdy(h);
              vec3 slope=dx*a+dy*b;
              return safeNorm(n-slope*(sign(det)*amp/max(abs(det),1.e-10)));
            }
            vec3 passingLight(vec3 world,float enamel){
              vec3 delta=world-uPlayerPos;
              float along=dot(delta,uPlayerDir);
              float lateral=abs(dot(delta.xz,vec2(-uPlayerDir.z,uPlayerDir.x)))-.724;
              float lift=max(0.,abs(delta.y-.643)-.318);
              float f=max(along-1.11,0.);
              float beam=smoothstep(.42,3.,f)*(1.-smoothstep(8.,42.,f));
              beam*=exp(-sq(lateral)/(.48+.044*sq(f))-sq(lift)/(.451+.008*sq(f)));
              vec3 head=vec3(1.,.945,.799)*(.031+.691*uLampsOn)*beam*(1.+enamel*1.54);
              float brake=(.017+.143*uBrakePower+.026*uDusk)/(.354+sq(lateral)+sq(delta.y-.668)+sq(along+2.25));
              return head+vec3(1.,.046,.018)*brake;
            }
            void main(){
              vec3 n=safeNorm(vN);
              vec3 world=vP;
              vec3 ray=uEye-world;
              float dist=length(ray);
              vec3 v=ray/max(dist,.001);
              if(dot(n,v)<0.)n=-n;
              vec3 paint=vPigment.rgb;
              float shelter=vPigment.a;
              vec3 col=paint;
              float sh=surfaceLight(world,n);
              float metal=0.;
              float reflectivity=0.;
              vec3 inlay=vec3(0.);
              vec2 dx=dFdx(vUv0),dy=dFdy(vUv0);
              float kind=vKind;
              if(kind<8.){
                vec3 atlas=bridgeAtlas(fract(vUv0),kind,dx,dy);
                vec2 uv1=world.xz*.147+vec2(world.y*.067,world.y*.272);
                vec2 uv2=(world.xz+world.yy*vec2(.71,-.684))*.493;
                vec3 dirt=texture(uFields,uv1).rgb;
                float grain=texture(uChip,uv2).b-.5;
                float porosity=atlas.r-.5;
                float age=atlas.b-.5;
                float base=1.-smoothstep(.0,2.61,world.y+dirt.x*.713);
                float runoff=smoothstep(.514,.796,dirt.z+.087*age);
                float tone=1.+1.492*porosity+.113*grain+.17*(dirt.x-.5);
                if(kind==2.){
                  metal=.63;
                  float rust=clamp((atlas.b-.428)*1.55,0.,.772);
                  rust*=.376+.621*smoothstep(.193,.756,dirt.g);
                  col=mix(col,vec3(.471,.242,.112),rust*.642);
                  tone*=1.-.19*rust-.057*runoff;
                }else if(kind==4.){
                  metal=.58;
                  col=mix(vec3(.408,.274,.14),col,smoothstep(.071,.519,atlas.b));
                }else if(kind==5.)metal=1.;
                else if(kind==1.||kind==7.){
                  col+=age*vec3(.144,.075,-.063);
                  col=mix(col,vec3(.111,.162,.09),base*.78);
                  tone*=1.-runoff*.13;
                }else if(kind==6.)col+=age*vec3(.162,-.047,-.098);
                else if(kind==0.)tone*=1.-runoff*.177;
                col*=tone;
                float amplitude=mix(.007,.0015,metal);
                if(kind==1.||kind==6.)amplitude=.026;
                vec3 bumped=perturbed(n,atlas.g+grain*.049,amplitude*(1.-smoothstep(42.,71.,dist)));
                if(dist<71.)n=bumped;
                reflectivity=mix(.061,.55,metal);
                if(kind==3.){
                  reflectivity=.072+uDamp*(.121+.146*dirt.y);
                  col*=1.-uDamp*(.058+.049*grain);
                  vec3 wash=vLampPool>0.?vec3(.236,.137,.052):vec3(.129,.14,.146);
                  inlay=wash*abs(vLampPool)*(.218+.826*uDusk)*tone;
                }
              }else if(kind<24.){
                float tile=kind-8.;
                vec2 f=vUv0;
                if(kind<20.){
                  f.y=1.-(4.+(1.-f.y)*118.+mod(tile,3.)*125.)/376.;
                  tile=8.+floor(tile/3.);
                  dx.y*=.31383;dy.y*=.31383;
                }
                vec3 enamel=bridgeAtlas(f,tile,dx*.813,dy*.813);
                if(kind<20.)enamel=pow(enamel,vec3(1.43));
                col*=enamel;
                reflectivity=.142;
                if(kind==20.)inlay=enamel*vec3(.189,.163,.116)*(.84+uDusk);
                if(kind==21.){
                  float gilding=smoothstep(.04,.31,enamel.r-enamel.b);
                  inlay=gilding*vec3(.322,.211,.079)*(.791+.562*uDusk);
                  reflectivity+=gilding*.291;
                }
              }
              float nl=sat(dot(n,uLightDir));
              vec3 amb=ambientLight(n,world)*(.862+.118*sat(n.y));
              if(kind==5.&&paint.r>.632){
                float thin=smoothstep(29.,119.,dist);
                amb=mix(amb,uAmbient*.829,thin);
                nl=mix(nl,.242,thin);
                reflectivity*=1.-.91*thin;
              }
              if(metal>.5)sh=mix(.392,sh,smoothstep(.021,.196,nl));
              vec3 key=uSunColor*(.084+nl*.861)*sh;
              float inscribed=step(7.5,kind)*(1.-step(19.5,kind));
              amb+=inscribed*vec3(.359);
              vec3 R=reflect(-v,n);
              float ndv=sat(dot(v,n));
              float fres=pow(1.-ndv,4.);
              float highlight=pow(sat(dot(R,uLightDir)),mix(32.,134.,metal));
              vec3 sky=mix(vec3(.138,.153,.143),uAmbient*1.632,smoothstep(-.228,.639,R.y));
              vec3 local=vec3(0.);
              if(dist<54.)local=passingLight(world,inscribed);
              col*=amb*shelter+key*mix(.406,1.,shelter)+local*.814;
              col+=local*(.093+reflectivity*.425);
              float gloss=reflectivity*(1.-metal*.65*smoothstep(42.,163.,dist));
              col+=gloss*(highlight*sh*uSunColor+sky*(.145+.37*fres))*shelter+inlay;
              if(kind==24.){
                vec2 q=vUv0-.5;
                float rim=smoothstep(.262,.53,max(abs(q.x),abs(q.y)));
                float core=exp2(-18.4*dot(q,q));
                float bloom=(.384+.72*core*ndv)*(1.-.77*rim);
                col=col*(.411-.193*rim)+paint*bloom*(.768+.991*uDusk);
                col+=core*vec3(1.,.859,.602)*(.138+.472*uDusk);
              }else if(kind>24.){
                float emission=(.476+uDusk*.922)*(1.-.674*smoothstep(82.,246.,dist));
                if(kind==26.)emission=.34+1.63*smoothstep(.31,.97,sin(uClock*4.76));
                if(kind==27.)emission=.519+uDusk*.351;
                col+=paint*emission;
              }
              fragColor=vec4(aerial(col,world),1.);
            }
            """;
}
