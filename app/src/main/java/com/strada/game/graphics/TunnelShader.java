package com.strada.game.graphics;

/**
 * Tunnel material (tunnels.js fragment): enamel atlas layers by finish
 * code (gallerie texture), relief bumps, grime/runoff ageing, the two
 * nearest luminaire pools with lens traces and halo, emergency-exit
 * washes, vehicle lamp pools, and in-bore smoke haze. Traffic lamp
 * pools and the crash light are player-only simplifications.
 */
public final class TunnelShader {
    private TunnelShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aPackedNormal;
            layout(location=2) in vec4 aFinish;
            layout(location=3) in vec4 aSurvey;
            layout(location=4) in vec2 aRake;
            layout(location=5) in vec2 aMetres;
            uniform mat4 uMVP;
            uniform vec3 uEye;
            out vec3 vP;
            out vec3 vN;
            out vec3 vStation;
            out vec4 vPigment;
            out vec4 vBasis;
            out vec2 vUv0;
            flat out float vCode;
            void main(){
              vCode=aPackedNormal.w;
              vN=normalize(aPackedNormal.xyz);
              vP=aPos-uEye;
              vPigment=aFinish;
              vUv0=aMetres/1536.;
              vStation=aSurvey.xyz/vec3(1024.,64.,1024.);
              float a=aSurvey.w/16384.;
              vBasis=vec4(cos(a),sin(a),aRake.x/768.,aRake.y/1536.);
              gl_Position=uMVP*vec4(aPos,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uGallerie,uChip,uFields;
            uniform vec3 uLampTint,uPlayerPos,uPlayerDir;
            uniform float uLengthM,uLampsOn,uBrakePower,uDamp,uUnder;
            in vec3 vP;
            in vec3 vN;
            in vec3 vStation;
            in vec4 vPigment;
            in vec4 vBasis;
            in vec2 vUv0;
            flat in float vCode;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            vec3 layer(float kind,vec2 du,vec2 dv){
              float cell=kind;
              vec2 p=vUv0;
              if(kind<12.){
                p=fract(vUv0);
              }else if(kind<24.){
                p.y=1.-(5.+(1.-p.y)*114.+mod(kind,4.)*124.)/496.;
                cell=12.+floor((kind-12.)*.25);
                du.y*=.22984;dv.y*=.22984;
              }else{
                p=vec2(4.+p.x*240.+mod(kind,2.)*248.,492.-(1.-p.y)*240.-floor((kind-24.)*.5)*248.)/496.;
                cell=15.;
                du*=.48387;dv*=.48387;
              }
              vec2 sheet=vec2(mod(cell,4.),3.-floor(cell*.25))*.25;
              vec2 uv=sheet+(p*496.+8.)/2048.;
              return textureGrad(uGallerie,uv,clamp(du,-.109,.109)*.2421875,clamp(dv,-.109,.109)*.2421875).rgb;
            }
            vec3 relief(vec3 n,float h,float amp){
              vec3 dp=dFdx(vP),dq=dFdy(vP);
              vec3 x=cross(dq,n),y=cross(n,dp);
              float det=dot(dp,x);
              vec3 slope=dFdx(h)*x+dFdy(h)*y;
              return safeNorm(n-sign(det)*amp*slope/max(abs(det),1.e-10));
            }
            float opal(vec3 n,vec3 r,float dt){
              vec3 f=r+vec3(vBasis.y,vBasis.z,-vBasis.x)*dt;
              float rr=max(dot(f,f),.001);
              vec3 dir=f*inversesqrt(rr);
              float cut=1.-smoothstep(.42,7.58,abs(dt));
              float cone=.043+.957*smoothstep(.126,.806,dir.y);
              float present=step(.01,vStation.y+dt)*step(vStation.y+dt,uLengthM-.01);
              return cut*cone*present*(.171+.829*sat(dot(n,dir)))*13.87/(7.3+rr);
            }
            float lensTrace(vec3 r,float blur){
              float across=dot(r.xz,vBasis.xy);
              float forward=dot(r.xz,vec2(vBasis.y,-vBasis.x));
              float up=r.y-across*vBasis.w-forward*vBasis.z;
              float trip=(6.28-vStation.z)/max(.002,up);
              float y=vStation.y+trip*forward;
              float x=abs(vStation.x+trip*across);
              float d=abs(mod(y,8.)-4.);
              float w=.074+blur*min(31.,abs(trip));
              vec2 hit=max(vec2(0.),vec2(abs(x-2.42),d)-vec2(.132,1.128));
              float visible=step(.01,up)*step(.0,trip)*step(.0,y)*step(y,uLengthM);
              return visible*exp2(-dot(hit,hit)/(w*w))/(1.+1.41*w);
            }
            float opalHalo(vec3 view,float dist){
              float across=dot(view.xz,vBasis.xy);
              float forward=dot(view.xz,vec2(vBasis.y,-vBasis.x));
              float up=view.y-across*vBasis.w-forward*vBasis.z;
              float trip=(vStation.z-6.28)/max(.002,-up);
              float y=vStation.y+trip*forward;
              float x=abs(vStation.x+trip*across);
              float avail=step(.02,-up)*step(.0,y)*step(y,uLengthM);
              avail*=1.-smoothstep(6.6,15.,abs(trip));
              vec2 d=max(vec2(0.),vec2(abs(x-2.42)-.143,abs(mod(y,8.)-4.)-1.13));
              d.y*=max(.119,-up);
              float radius=.119+.0028*min(dist,45.);
              float q=dot(d,d)/(radius*radius);
              return avail*(.194*exp2(-q)+.067*exp2(-.179*q));
            }
            vec3 vehicle(vec3 p,vec3 car,vec3 axis,float brake,float lamps){
              vec3 v=p-car;
              float t=dot(v,axis);
              float dx=abs(dot(v.xz,vec2(-axis.z,axis.x)))-.75;
              float y=v.y-.687;
              float a=max(t-.518,0.);
              float cone=smoothstep(.57,2.88,a)*(1.-smoothstep(12.,44.,a));
              float excess=max(.0,y-.167);
              float hot=cone*exp2(-sq(dx)/(.459+sq(a)*.045)-sq(excess)/(.592+.006*sq(a)));
              float red=(.069+.693*brake)/(1.31+sq(dx)+sq(y)+sq(t+2.03));
              return vec3(1.,.051,.023)*red+vec3(1.,.935,.788)*hot*(.06+.744*lamps);
            }
            void main(){
              float dist=length(vP);
              vec3 v=-vP/max(.001,dist);
              vec3 n=safeNorm(vN);
              if(dot(n,v)<0.)n=-n;
              vec3 world=vP+uEye;
              float code=vCode;
              float kind=mod(code,32.);
              bool exterior=code>=32.;
              float t=vStation.y;
              float z=vStation.z;
              float edge=min(t,uLengthM-t);
              float inBore=exterior?0.:smoothstep(-2.2,6.8,edge);
              float shelter=vPigment.a;
              vec3 paint=vPigment.rgb;
              vec2 dx=dFdx(vUv0),dy=dFdy(vUv0);
              float metal=0.;
              float gloss=.038;
              float signEdge=0.;
              vec3 emission=vec3(0.);
              if(kind<12.){
                vec3 m=layer(kind,dx,dy);
                vec3 grime=texture(uFields,vec2(t*.038+vStation.x*.052,z*.062+vStation.x*.037)).rgb;
                float grain=texture(uChip,vec2(t+vStation.x,z+.14*t-.37*vStation.x)*.711).b-.5;
                float runoff=smoothstep(.517,.864,grime.y+.128*(m.b-.5));
                float reliefM=.008;
                float tone=1.+1.51*(m.x-.5)+.13*grain+.107*(grime.g-.5);
                if(!exterior&&abs(vStation.x)>5.27&&z<3.36){
                  float rim=exp2(-sq(z-2.65)*14.);
                  float soot=smoothstep(.444,.875,grime.y+.147*grime.x);
                  float ageing=.6+.271*sin(t*.0973)+.18*grime.g;
                  float scar=texture(uFields,vec2(t*.404,z*.098)).x;
                  float chalk=smoothstep(.55,.771,scar+.089*grain);
                  float dampWall=soot*ageing*(.051+.334*rim+.256*chalk);
                  tone*=1.-dampWall-.188*rim;
                  tone+=chalk*grime.r*.064;
                  paint=mix(paint,vec3(.317,.244,.134),dampWall*.373);
                }
                if(kind==5.||kind==4.){
                  metal=kind==5.?1.:.48;
                  reliefM=.0024;
                  gloss=kind==5.?.454:.253;
                  if(kind==4.){
                    float rust=smoothstep(.39,.91,m.z)*(.246+.646*grime.y);
                    paint=mix(paint,vec3(.376,.187,.116),rust*.607);
                  }
                  tone*=1.-runoff*.125;
                }else if(kind==7.){
                  gloss=.176;
                  reliefM=.0046;
                  tone*=1.-runoff*.192;
                }else if(kind==1.||kind==2.||kind==10.){
                  reliefM=kind==10.?.143:.029;
                  paint+=vec3(.102,.063,-.051)*(m.z-.5);
                  float moss=smoothstep(.491,.818,grime.z+m.z*.214);
                  if(kind==10.)paint=mix(paint,vec3(.182,.208,.093),moss*.774);
                  else paint*=1.-moss*.153;
                  tone*=1.-runoff*.129;
                }else if(kind==11.){
                  metal=.362;gloss=.128;
                  reliefM=.017;
                }else{
                  tone*=1.-.199*runoff;
                  if(kind==3.)gloss=.093;
                  if(kind==8.)tone*=1.-.113*m.z;
                }
                float grimeLine=1.-smoothstep(.067,.81,z+.144*grime.r-.077*m.z);
                tone*=1.-.27*grimeLine;
                paint*=max(.021,tone);
                n=relief(n,m.y,reliefM*(1.-smoothstep(29.,94.,dist)));
              }else if(kind<28.){
                vec3 decal=layer(kind,dx,dy);
                paint=decal;
                if(kind<=21.)paint=pow(paint,vec3(1.328));
                if(kind<24.||kind==27.)signEdge=1.;
                if(kind==22.||kind==23.)emission=decal*(.992+.129*uDusk);
                if(kind==24.)emission=decal*.218;
                if(kind==25.)emission=decal*uLampTint*.242;
                if(kind==26.){
                  emission=decal*vec3(.176,.13,.084);
                  gloss=.258;metal=.59;
                }else gloss=.098;
              }else{
                if(kind==28.){
                  vec2 uv=abs(vUv0-.5);
                  float rim=smoothstep(.33,.51,max(uv.x,uv.y));
                  float hot=.5+.5*cos(uv.x*21.);
                  emission=uLampTint*(1.145+.133*hot-.316*rim)*shelter;
                  emission+=vec3(.11,.092,.057)*(1.-rim);
                }else if(kind==29.)emission=paint*(.801+.229*uDusk+.163*inBore);
                else if(kind==30.)emission=paint*(.383+.506*inBore+.127*uDusk);
                else emission=paint*1.038;
                paint*=.177;
              }
              vec3 r=reflect(-v,n);
              float grazing=pow(1.-sat(dot(v,n)),4.);
              float shine=0.;
              vec3 day=vec3(0.);
              if(inBore<.999){
                float vis=surfaceLight(world,n);
                float facing=sat(dot(n,uLightDir));
                day=uAmbient*(.867+.247*n.y+.056*n.x)+uSunColor*(.134+.857*facing)*vis;
                if(exterior&&kind<10.)day+=uLampTint*vec3(.102,.098,.088)*(1.-.86*vis);
                shine=pow(sat(dot(r,uLightDir)),mix(42.,139.,metal))*vis;
                vec3 sky=mix(vec3(.092,.091,.088),uAmbient*1.17,smoothstep(-.12,.64,r.y));
                emission+=gloss*(uSunColor*shine+sky*(.166+.534*grazing))*(1.-inBore)*shelter;
              }
              vec3 glow=vec3(0.);
              if(!exterior){
                float dt=mod(t-4.,8.);
                float offset=sign(vStation.x)*2.42-vStation.x;
                vec3 side=vec3(vBasis.x,vBasis.w,vBasis.y)*offset;
                side.y+=6.28-z;
                float direct=opal(n,side,-dt)+opal(n,side,8.-dt);
                float high=smoothstep(3.39,6.92,z);
                float vault=smoothstep(2.42,4.87,z);
                float upLight=(.062+.041*sq(cos(.392699082*(t-4.))))*exp2(-sq(offset)*1.13)*high;
                float ambient=.165+.073*n.y+.066*vault-.011*high;
                direct=mix(direct,.119-.074*high,vault*.937);
                float spill=exp2(-.158*max(.0,edge));
                glow=uLampTint*(direct+ambient+upLight)+uAmbient*(.069+spill*.376);
                float count=floor(uLengthM/82.+.5);
                float bay=clamp(floor(t*count/uLengthM),0.,count-1.);
                float target=8.*floor((bay+.5)*uLengthM/count/8.+.5)-8.*sign(vStation.x);
                float area=exp2(-.46*sq(t-target)-.777*sq(z-2.238));
                if(abs(vStation.x)>3.46)glow+=area*(vStation.x>0.?vec3(.143,1.,.584):vec3(1.,.303,.086))*.243;
                if(gloss>.1){
                  float trace=lensTrace(r,.071-.037*metal);
                  emission+=uLampTint*gloss*trace*(.653+.621*grazing)*shelter;
                }
                emission+=gloss*(.063+.167*grazing)*glow;
                if(z>5.46&&dist<74.&&kind<28.){
                  float halo=opalHalo(v,dist)*(1.-smoothstep(52.,74.,dist));
                  emission+=uLampTint*halo;
                }
              }
              vec3 irradiance=mix(day,glow,inBore);
              irradiance+=signEdge*vec3(.336);
              vec3 local=vec3(0.);
              if(dist<71.)local=vehicle(world,uPlayerPos,uPlayerDir,uBrakePower,uLampsOn)*(1.-smoothstep(56.,71.,dist));
              vec3 color=paint*irradiance*shelter+emission;
              color+=local*(.118+.361*gloss+paint*(.693+1.12*signEdge));
              vec3 air=aerial(color,world);
              if(!exterior){
                float smoke=1.-exp2(-dist*.00237);
                vec3 haze=uLampTint*(.238+.061*uDusk)+uAmbient*.077;
                air=mix(air,mix(color,haze,smoke),inBore*(.318+.682*uUnder));
              }
              fragColor=vec4(air,1.);
            }
            """;
}
