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
            uniform vec4 uWheelData;
            uniform float uHeat,uLite;
            uniform vec2 uDistress;
            out vec3 vWheel;
            out float vHeat;
            out vec2 vDistress;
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
              vWheel=vec3(-1.,0.,0.);
              vHeat=0.;
              vDistress=uDistress;
              if(uWheelData.w>.5){
                vec3 hub=(uModel*vec4(0.,0.,0.,1.)).xyz;
                vec3 spindle=uWheelData.z*uModel[0].xyz;
                vec3 delta2=vWorld-hub;
                float height=delta2.y-spindle.y*dot(spindle,delta2);
                float along=dot(delta2.xz,vec2(spindle.z,-spindle.x));
                vWheel=vec3(uWheelData.x,height,uWheelData.y>.5?-along:along);
                bool track=uLite>.5?(aPos.x>.0468&&aPos.x<.0502):(aPos.x>.0429&&aPos.x<.0436);
                if(aFinish.x==17.&&track)vHeat=uHeat;
              }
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
            uniform vec4 uWheelFinish,uWheelWell,uCoach;
            uniform float uLite;
            in vec3 vWheel;
            in float vHeat;
            in vec2 vDistress;
            uniform vec3 uPlayerPos,uPlayerDir,uTunnelHue;
            uniform vec4 uCoatState;
            uniform vec3 uSillState;
            uniform float uFogStart,uFogEnd,uBrake,uLamps,uReverse,uDamp,uOdometer,uUnder,uRain;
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
            uniform samplerCube uProbe;
            uniform float uProbeReady;
            vec3 envMap(vec3 R,float blur){
              if(uProbeReady>.5)return textureLod(uProbe,R,blur).rgb;
              vec3 zenith=mix(uAmbient*1.7,uSunColor*.45,.4);
              vec3 col=mix(uFogColor*.92,zenith,smoothstep(-.08,.65,R.y));
              col+=uSunColor*pow(sat(dot(R,uLightDir)),24.)*.85;
              float rough=clamp(blur*.16,0.,.8);
              return mix(col,(uFogColor+uAmbient)*.5,rough);
            }

            float sq(float x){return x*x;}
            vec3 forgedRim(float tone){
              return tone<1.5?vec3(.438,.447,.457):tone<2.5?vec3(.517,.309,.137):vec3(.069,.073,.079);
            }
            float inkBand(float d,float mid,float halfWidth,float aa){
              return 1.-smoothstep(halfWidth-aa,halfWidth+aa,abs(d-mid));
            }
            float numeralStroke(vec2 p,vec2 a,vec2 b){
              vec2 line=b-a;
              vec2 nearPt=a+clamp(dot(p-a,line)/dot(line,line),0.,1.)*line;
              return length(p-nearPt);
            }
            float raceNumeral(vec2 p,float digit){
              p.x-=p.y*.152;
              if(digit==2.){
                vec2 k=p-vec2(0.,.041);
                float d=length(k);
                float c=abs(d-.038);
                if(k.y<0.&&k.x<0.)c=length(k+vec2(.038,0.));
                if(k.y<-.024)c=length(k-vec2(.029,-.024));
                float ramp=numeralStroke(p,vec2(.029,.017),vec2(-.039,-.069));
                float line=numeralStroke(p,vec2(.043,-.069),vec2(.043,-.069));
                line=numeralStroke(p,vec2(-.039,-.069),vec2(.043,-.069));
                return min(c,min(ramp,line))-.0145;
              }
              if(digit==4.){
                float stem=numeralStroke(p,vec2(.023,-.076),vec2(.023,.073));
                float rise=numeralStroke(p,vec2(-.049,-.027),vec2(.016,.075));
                float line=numeralStroke(p,vec2(-.049,-.027),vec2(.044,-.027));
                return min(stem,min(rise,line))-.0145;
              }
              float ring=abs(length(p+vec2(0.,.035))-.041);
              if(digit==6.){
                float ramp=numeralStroke(p,vec2(-.034,-.012),vec2(.024,.073));
                return min(ring,ramp)-.014;
              }
              return min(ring,abs(length(p-vec2(0.,.041))-.036))-.014;
            }
            vec3 roundel(vec3 c,vec2 p,float aa){
              float r=length(p);
              if(r>.213+aa)return c;
              const vec3 ivory=vec3(.967,.933,.815);
              const vec3 ink=vec3(.036,.054,.071);
              float outer=1.-smoothstep(.203-aa,.203+aa,r);
              float rim=inkBand(r,.188,.005,aa);
              float id=uCoach.w;
              float number=p.x<0.?(id<.5?2.:id<1.5?6.:8.):(id<.5?4.:id<1.5?8.:2.);
              p.x+=p.x<0.?.065:-.065;
              float printMask=1.-smoothstep(-aa,aa,raceNumeral(p,number));
              return mix(c,mix(ivory,ink,max(rim,printMask)),outer);
            }
            vec3 racingPaint(vec3 c,vec3 p){
              float aa=clamp(max(length(dFdx(p)),length(dFdy(p)))*.57,.00044,.073);
              const vec3 red=vec3(.876,.059,.014);
              const vec3 white=vec3(.944,.923,.848);
              const vec3 black=vec3(.023,.032,.048);
              const vec3 brass=vec3(.925,.653,.238);
              const vec3 green=vec3(.013,.427,.207);
              vec3 stripe=dot(c,vec3(.263,.656,.081))>.55?black:white;
              float x=abs(p.x),y=p.y,z=p.z;
              float livery=uCoach.x;
              float rocker=y-.267-.036*smoothstep(-.7,.98,z);
              if(livery<1.5){
                float mask=max(inkBand(x,.099,.083,aa),inkBand(x,.209,.007,aa));
                mask=max(mask,inkBand(rocker,0.,.022,aa)*smoothstep(.703,.773,x));
                c=mix(c,stripe,mask);
              }else if(livery<2.5){
                float lane=abs(p.x-.234);
                c=mix(c,black,inkBand(lane,0.,.14,aa));
                c=mix(c,brass,max(inkBand(lane,.151,.006,aa),inkBand(p.x,.322,.018,aa)));
                if(x>.63){
                  float slope=z-.372-.88*(y-.407);
                  float side=smoothstep(.706,.808,x)*(1.-smoothstep(.91,1.08,y));
                  float ribbon=max(inkBand(rocker,.021,.065,aa),inkBand(slope,.23,.15,aa)*smoothstep(-.055,.03,rocker));
                  c=mix(c,black,ribbon*side);
                  float pin=max(inkBand(slope,.021,.022,aa)*smoothstep(.061,.101,rocker),inkBand(rocker,.109,.007,aa));
                  c=mix(c,brass,pin*side);
                }
                if(uLite<.5){
                  if(x>.742&&abs(z+.148)<.263)c=roundel(c,vec2(-sign(p.x)*(z+.148),y-.563),aa);
                  if(z<-.98&&p.x<-.13&&y>.491)c=roundel(c,vec2(-p.x-.378,z+1.529)*1.107,aa);
                }
              }else{
                float s=p.x;
                float w=.045;
                float mask=inkBand(s,0.,w*1.5,aa);
                if(x>.77){
                  s=rocker-.013;
                  w=.023;
                  mask=inkBand(s,0.,w*1.5,aa)*smoothstep(.77,.85,x);
                }
                vec3 tricolor=mix(green,white,smoothstep(-w*.5-aa,-w*.5+aa,s));
                tricolor=mix(tricolor,red,smoothstep(w*.5-aa,w*.5+aa,s));
                c=mix(c,tricolor,mask);
              }
              return c;
            }
            vec3 archLiner(vec3 c,vec3 ambient){
              float x=abs(vLocal.x);
              if(x<.468||vLocal.y<.122||vLocal.y>.766)return c;
              bool front=vLocal.z<0.;
              float radius=front?uWheelWell.z:uWheelFinish.y;
              float z=vLocal.z-(front?uWheelWell.x:uWheelWell.y);
              float gap=length(vec2(z,max(0.,vLocal.y-radius)))-radius;
              float liner=1.-smoothstep(.018,.035,abs(gap-.0235));
              float edge=smoothstep(-.166,.149,x-uWheelWell.w);
              float rib=inkBand(x-uWheelWell.w,.066,.007,.004);
              return mix(c,c*(.32+.41*edge)+ambient*(.009+.027*edge+.022*rib),liner);
            }
            float sizeStamp(vec2 p,float aa){
              bool classic=uWheelFinish.w>1.5;
              float cell=floor((p.x+.042)/.014);
              float x=p.x+.035-cell*.014-p.y*.117;
              if(cell==3.)return inkBand(x-.37*p.y,0.,.0011,aa);
              int mask=cell<.5?91:cell<1.5?(classic?109:111):cell<2.5?109:
                       cell<4.5?(classic?102:79):(classic?109:63);
              int crossbar=abs(p.y)<.00355?64:p.y>0.?1:8;
              int upright=p.y>0.?(x>0.?2:32):(x>0.?4:16);
              float a=(mask&crossbar)!=0?abs(p.y-(crossbar==1?.0071:crossbar==8?-.0071:0.)):.02;
              float b=(mask&upright)!=0?abs(abs(x)-.0043):.02;
              return inkBand(min(max(a,abs(x)-.0037),b),0.,.0011,aa);
            }
            vec3 radialTyre(vec3 c,int m,vec3 ambient,vec3 reflection,float shade,float r,float aa){
              float lip=uWheelFinish.x,radius=uWheelFinish.y,width=uWheelFinish.z;
              float wall=smoothstep(.807*width,.978*width,vLocal.x);
              float wet=sat(.71*uDamp+.67*uRain);
              vec3 gum=ambient*(.024+.033*wall)+reflection*(.009+.039*wet*wall);
              float pixel=max(aa,.46*max(fwidth(vLocal.y),fwidth(vLocal.z)));
              float stopped=1.-smoothstep(.00024,.028,vWheel.x);
              float detail=stopped*(1.-smoothstep(.0018,.0068,pixel));
              float raised=float(m==3&&r<radius-.019);
              if(m==3)c+=ambient*.051;
              float lanes=1.-smoothstep(.66*width,.814*width,abs(vLocal.x));
              float channel=lanes*(1.-smoothstep(radius-.007,radius-.001,r));
              c=(c+gum)*(1.-.56*channel-.61*detail*float(m==3)*(1.-raised));
              if(wall<.001)return c;
              float centre=.5*(lip+radius-.009);
              float t=r-centre;
              float relief2=inkBand(r,lip+.014,.0021,aa);
              float edge2=inkBand(abs(t),.0163,.0014,aa)-.86*inkBand(abs(t),.0138,.0013,aa);
              float shoulder=inkBand(r,radius-.027,.0015,aa)-inkBand(r,radius-.023,.0012,aa);
              vec3 light=ambient+.095*shade*uSunColor;
              c+=wall*light*(.079*relief2+.059*edge2+.043*shoulder)*(1.-smoothstep(.0024,.008,aa));
              if(detail>.001&&abs(t)<.017&&wall>.85){
                float theta=atan(vLocal.y>=0.?-vLocal.z:vLocal.z,max(abs(vLocal.y),.00001));
                float u=theta*centre,s2=abs(u);
                float rib=abs(fract((s2+.293*t)/.0095)-.5);
                float panel=inkBand(s2,.264,.063,pixel)*inkBand(t,0.,.009,pixel);
                float hatch=(1.-smoothstep(.07,.38,rib))*panel*(1.-smoothstep(.001,.0035,pixel));
                float arrow=inkBand(abs(s2-.077)+.72*t,.008,.0019,pixel)*inkBand(t,0.,.009,pixel);
                float mark=0.;
                if(abs(u-.144)<.042&&abs(t)<.009)
                  mark=sizeStamp(vec2(u-.144,t),pixel)*(1.-smoothstep(.0016,.0038,pixel));
                float valve=uWheelFinish.w==1.?1.3007963:1.1787963;
                float dotR=length(vec2(u-valve*centre,t));
                float dotMask=float(vLocal.y>0.)*(1.-smoothstep(.0047-pixel,.0047+pixel,dotR));
                c+=detail*(light*(.219*raised+.132*arrow+.194*mark+.067*hatch-.021*panel)
                            +reflection*.032*raised+vec3(.263,.145,.024)*dotMask);
              }
              return c;
            }
            float pitchOffset(float count,float phase,float r){
              float z=abs(vLocal.z)<.000001?.000001:-vLocal.z;
              float turn=(atan(vLocal.y,z)-phase)*.159154943;
              return (fract(turn*count+.5)-.5)*(6.283185307*r/count);
            }
            vec3 brakeSteel(vec3 c,int m,vec3 light,vec3 reflection,float r,float aa,float detail){
              float R=uWheelFinish.x*.782,u=r/R;
              float axis=sat(abs(vWheel.y)/r);
              float streak=axis*axis;
              float lap=smoothstep(.492,.581,u)*(1.-smoothstep(.902,.977,u));
              float broad=cos(r*392.)*(1.-smoothstep(.002,.0048,aa));
              float fine=cos(r*1594.)*(1.-smoothstep(.00045,.0013,aa));
              vec3 iron=vec3(.313,.296,.278)*light+reflection*.124;
              iron*=.815+.168*lap+.497*streak*streak+.052*broad+.045*fine;
              iron*=.32+.927*vFinish.y;
              if(m==17)iron=mix(c,iron,.739);
              else if(detail>.001){
                vec2 row=u<.626?vec2(.571,0.):u<.729?vec2(.681,.081):
                         u<.829?vec2(.777,.162):vec2(.881,.243);
                vec2 bore=vec2(pitchOffset(14.,row.y,r),r-R*row.x);
                float d=length(bore);
                float cut=1.-smoothstep(.0028-aa,.0036+aa,d);
                float glint=inkBand(d,.00396,.0008,aa)*sat(.65+bore.y*109.);
                iron=iron*(1.-.895*detail*cut)+light*(.169*detail*glint);
              }
              return iron;
            }
            void forgedParts(inout vec3 c,int m,vec3 ambient,vec3 reflection,float shade,float r,float aa){
              float lip=uWheelFinish.x,width=uWheelFinish.z;
              float R=lip*.782,x=vLocal.x;
              vec3 light=ambient+.16*uSunColor*shade;
              float detail=(1.-smoothstep(.0011,.0058,aa))*(1.-smoothstep(.0007,.087,vWheel.x));
              if((m==17||m==3)&&x<.05){
                c=brakeSteel(c,m,light,reflection,r,aa,detail);
                return;
              }
              if(m==15){
                if(x>.02&&x<.044&&r>.967*R&&r<1.01*R){
                  float slot=.723;
                  if(detail>.001){
                    float s2=pitchOffset(36.,0.,r)+.32*(x-.033);
                    slot=mix(slot,inkBand(s2,0.,.061*R,aa),detail);
                  }
                  c=c*(1.-.819*slot*inkBand(x,.0325,.0058,aa))
                     +light*.126*inkBand(abs(x-.0325),.008,.0015,aa);
                  return;
                }
                if(x>.042&&x<.056&&r>.346*R&&r<.50*R&&detail>.001){
                  float d=length(vec2(pitchOffset(10.,.15,r),r-.432*R));
                  c+=light*detail*(.311*inkBand(d,.0062,.0021,aa)-.09*inkBand(d,0.,.004,aa));
                }
                if(r>lip-.026&&x<width*.763)c*=.61;
              }
              if(m==17&&uWheelFinish.w!=1.&&detail>.001){
                bool dish=x<.1;
                float core=dish?.19:.045;
                vec2 delta=abs(vec2(pitchOffset(dish?25.:5.,dish?0.:.62831853,r),r-core));
                float hex=max(delta.x,dot(delta,vec2(.5,.8660254)));
                float size=dish?.0027:.0043;
                c=c*(1.-.793*detail*inkBand(hex,0.,size,aa))
                    +light*.349*detail*inkBand(hex,size+.0013,.0013,aa);
              }else if(m==16){
                float key=float(vLocal.y>0.)*inkBand(vLocal.z,0.,.0021,aa);
                c+=light*(vec3(.12,.012,.003)+.461*detail*key);
                c*=1.-.336*inkBand(r,.036,.0016,aa);
              }else if(r>lip-.018&&x>width*.874){
                float rim=inkBand(r,lip-.002,.0017,aa)-.73*inkBand(r,lip-.009,.0014,aa);
                c+=light*.19*rim*(1.-smoothstep(.002,.006,aa));
              }else if((m==4||m==13||m==17)&&r>.068){
                float cut=cos(r*1397.)*(1.-smoothstep(.00045,.0015,aa));
                c+=light*(.078+.029*cut)*abs(vFace.x);
              }
              c=max(c,vec3(.002));
            }
            vec3 rollingSurface(vec3 c,int m,vec3 ambient,vec3 reflection,float shade){
              float lip=uWheelFinish.x,radius=uWheelFinish.y,width=uWheelFinish.z;
              float r=length(vLocal.yz);
              float aa=clamp(.53*fwidth(r),.00045,.022);
              float detail=1.-smoothstep(.002,.012,aa);
              float h=vWheel.y/radius;
              float cavity=(.54+.46*smoothstep(-1.,-.51,h))*(1.-.24*smoothstep(.42,.95,h));
              if(m==6||(m==3&&r>lip)){
                if(uLite>.5){
                  float wall=smoothstep(.79*width,.968*width,vLocal.x);
                  float radial=r-lip;
                  float outer=(radius-lip)*.663;
                  float bead=inkBand(radial,.011,.0022,aa);
                  float seam=inkBand(radial,outer,.0015,aa)-.7*inkBand(radial,outer-.0033,.0013,aa);
                  float typeMark=float(m==3&&r<radius-.019);
                  float wet=sat(.71*uDamp+.67*uRain);
                  vec3 gum=ambient*(.027+.019*wall)+reflection*(.009+.037*wet*wall);
                  c+=gum;
                  c+=ambient*detail*wall*(.064*bead+.038*seam);
                  c=mix(c,ambient*(.166-.065*vWheel.x)+gum,typeMark*.86);
                }else{
                  c=radialTyre(c,m,ambient,reflection,shade,r,aa);
                  cavity*=.66+.34*smoothstep(-1.,-.78,h);
                }
              }else{
                if(uLite>.5){
                  float disc=float(m==17&&vLocal.x<.051);
                  float score=abs(fract(r*176.)-.5);
                  c*=1.-disc*(.248+.12*(score-.25)*detail);
                }else{
                  forgedParts(c,m,ambient,reflection,shade,r,aa);
                }
                if(vWheel.x>.0&&vLocal.x>.012){
                  float travel=smoothstep(.039,.078,r)*(1.-smoothstep(.822,.946,r/lip));
                  float face=.311+.234*(1.-smoothstep(.066,.14,r))+.164*smoothstep(.57,.84,r/lip);
                  float barrel=1.-smoothstep(.724,.802,r/lip);
                  vec3 light=uAmbient*(.83-.41*uUnder)+uSunColor*(.212*shade);
                  vec3 rim=uWheelFinish.w==2.?vec3(.474,.297,.129):vec3(.303,.311,.326);
                  if(uCoach.z>.5)rim=mix(rim,forgedRim(uCoach.z),.67);
                  float pad=smoothstep(.086,.112,vWheel.z)*(1.-smoothstep(.175,.21,vWheel.z))
                    *(1.-smoothstep(.071,.109,abs(vWheel.y)))*float(uWheelFinish.w<1.5);
                  vec3 inside=mix(vec3(.051+.168*barrel),vec3(.69,.051,.016),pad);
                  vec3 mean=mix(inside,rim,face)*light+reflection*.046;
                  c=mix(c,mean,vWheel.x*travel);
                }
              }
              if(uLite<.5&&vDistress.x>.001&&vLocal.x>width*.66){
                float split=smoothstep(.745,.982,vDistress.y);
                float amount=vDistress.x*detail*(1.-vWheel.x*.8);
                vec3 abrasion=textureLod(uFields,vLocal.yz*2.163,clamp(aa*620.-.42,0.,4.)).rgb;
                if(m==4||m==15||m==17){
                  float lipHit=smoothstep(lip-.018,lip+.003,r+.009*(abrasion.g-.5));
                  float grooves=.5+.5*cos(r*1627.+abrasion.r*7.);
                  float exposed=amount*lipHit*smoothstep(.34,.783,.51*split+.49*abrasion.b+.27*grooves);
                  c=mix(c,(ambient+.21*uSunColor*shade)*(.18+.28*grooves)+.18*reflection,exposed);
                }else if(m==3||m==6){
                  float band=smoothstep(.023,.055,r-lip)*(1.-smoothstep(radius-.026,radius-.003,r));
                  float tear=split*amount*band;
                  float fray=smoothstep(.37,.69,abrasion.r+.242*sin(481.*r+6.*abrasion.g));
                  c=c*(1.-tear*(.86-.48*fray))+ambient*vec3(.132,.12,.099)*tear*fray*abrasion.b;
                }
              }
              return c*cavity;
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
              if(m==15)return vWheel.x>=0.&&uCoach.z>.5?forgedRim(uCoach.z):vec3(.126,.14,.164);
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
              if(m==0&&uCoach.x>.5)base=racingPaint(base,vLocal);
              float satin=float(m==0&&uCoach.y==1.);
              float nacre=float(m==0&&uCoach.y==2.);
              float clear=float(m==0||m==1||m==2||m==7||m==14);
              float metal=float(m==4||m==5||m==15||m==17);
              if(uLite>.5&&vWheel.x>=0.&&uCoach.z>.5&&(m==4||(m==17&&vLocal.x>.1)))
                base=mix(base,forgedRim(uCoach.z),.59);
              if(uLite<.5&&vWheel.x>=0.){
                if(m==13||m==16)metal=.59;
                if(uCoach.z>.5&&(m==13||m==4||(m==17&&vLocal.x>.1))){
                  float rr=dot(vLocal.yz,vLocal.yz);
                  if(rr>.00436&&rr<sq(uWheelFinish.x-.011))
                    base=mix(forgedRim(uCoach.z),vec3(.649,.668,.691),.178);
                }
              }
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
              vec3 ref=R;
              if(uLite<.5){
                vec3 pole=uPlayerPos+vec3(0.,1.224,0.);
                vec3 relief=P-pole;
                vec3 shell=vec3(9.2,12.7,14.);
                vec3 reach=(shell-sign(R)*relief)/max(vec3(.003),abs(R));
                float hit=min(min(reach.x,reach.y),reach.z);
                ref=normalize(relief*.72+R*max(3.,hit));
              }
              vec3 env=envMap(ref,blur);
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
              if(vWheel.x>=0.)color=rollingSurface(color,m,ambient,reflection,shade);
              else color*=mix(.59,1.,smoothstep(.0,.47,vLocal.y+float(m==6||m==15||m==4)*.3));
              if(uLite<.5&&m==3&&vWheel.x<0.)color=archLiner(color,ambient);
              if(vHeat>.0001){
                float patina=.943+.057*cos(length(vLocal.yz)*989.);
                float t=vHeat*patina;
                color+=vec3(1.48*t,.686*t*t,.113*t*t*t);
              }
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
