package com.strada.game.graphics;

/**
 * Punta Stella materials (stella.js): masonry / limewash / enamel / copper
 * atlas by tile id, cypress and oleander boughs (BOUGHS branch selected by
 * uBoughs), schist/slate outcrops, contact-shade paving with lamp pools,
 * pennant wave, window interiors and the emissive lantern glass, plus the
 * additive twin Fresnel beams and halo.
 */
public final class StellaShader {
    private StellaShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec4 aPigment;
            uniform mat4 uMVP,uModel;
            uniform float uClock,uWind,uBoughs;
            out vec3 vP,vN,vTint,vSite;
            out vec2 vRepeatUV;
            flat out float vTile;
            void main(){
              vec3 p=aPos;
              vRepeatUV=aUv/256.;
              vTint=aPigment.rgb/220.;
              vTile=aPigment.a;
              if(vTile==32.){
                float span=vRepeatUV.x;
                float roll=span*10.4-uClock*(3.25+uWind)+vRepeatUV.y*.94;
                p.z+=span*(.278*sin(roll)+.106*sin(roll*1.912));
                p.y+=span*(.132*cos(roll*.51)+.047*cos(roll*1.729));
              }
              if(uBoughs>.5){
                float phase=uClock*2.35+dot(p.xz,vec2(.75,.393));
                p.z+=vRepeatUV.y*(.031+.036*uWind)*(sin(phase)+.253*cos(phase*3.1));
                p.x+=vRepeatUV.y*(.021+.025*uWind)*cos(phase*.75);
              }
              vSite=p;
              vN=mat3(uModel)*aNormal;
              vP=(uModel*vec4(p,1.)).xyz;
              gl_Position=uMVP*vec4(p,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uStella,uContact,uSchist,uSlate,uFields;
            uniform float uDamp,uBoughs;
            in vec3 vP,vN,vTint,vSite;
            in vec2 vRepeatUV;
            flat in float vTile;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            void main(){
              float id=mod(vTile,16.);
              vec2 st=vec2(mod(id,4.),3.-floor(id*.25))*.25;
              vec2 dx=dFdx(vRepeatUV),dy=dFdy(vRepeatUV);
              float spread=min(.065,.432*max(length(dx),length(dy)));
              vec2 f=clamp(fract(vRepeatUV),vec2(spread),vec2(1.-spread));
              vec2 uv0=st+(f*504.+4.)/2048.;
              vec4 im=textureGrad(uStella,uv0,clamp(dx,-.097,.097)*.24609375,clamp(dy,-.097,.097)*.24609375);
              vec2 pad=min(vRepeatUV,vec2(1.)-vRepeatUV);
              if(uBoughs>.5&&im.a*smoothstep(.004,.072,min(pad.x,pad.y))<.361)discard;
              vec3 n=safeNorm(vN);
              vec3 V=safeNorm(uEye-vP);
              float range=length(uEye-vP);
              float shade=surfaceLight(vP,n);
              vec3 base=im.rgb*vTint;
              if(vTile==12.||vTile==28.||vTile==15.||vTile==31.){
                if(vTile==31.)base=mix(base,vec3(base.r*.877,base.g*1.07,base.r*.904),smoothstep(.045,.327,base.r-base.g));
                // Tip translucency lets the last sun come through the trees.
                float wrap=sat(dot(n,uLightDir)*.537+.56);
                float tips=vTile==28.?0.:1.;
                float edge=pow(sat(dot(-V,uLightDir)),6.)*tips;
                vec3 beam=uSunColor*(.72*wrap+.318*edge)*mix(.17,1.,shade);
                vec3 col=base*(ambientLight(n,vP)+beam);
                fragColor=vec4(aerial(col,vP),1.);
                return;
              }
              if(vTile==16.||vTile==21.||vTile==29.){
                float l=vTile==21.?1.75:vTile==16.?1.:.671;
                float fresnel=vTile==16.?.72+.28*cos(vSite.y*75.):1.;
                vec3 warm=vec3(1.47,.964,.436)*l*fresnel;
                if(vTile==29.)warm*=.613+.439*pow(abs(dot(n,V)),3.);
                vec3 col=warm*(.419+1.12*uDusk+.53*uRain);
                fragColor=vec4(aerial(col,vP),1.);
                return;
              }
              n*=dot(n,V)<0.?-1.:1.;
              vec3 noise=texture(uFields,vP.xz*.052+vP.y*vec2(.023,.126)).rgb;
              if(range<94.&&(vTile<=6.||vTile==8.||vTile==11.)){
                // Shallow relief on split rock, roof tiles, mortar beds and treads.
                vec3 rx=cross(dFdy(vP),n),ry=cross(n,dFdx(vP));
                float det=dot(dFdx(vP),rx);
                float value=dot(im.rgb,vec3(.39,.5,.11));
                vec3 slope=(dFdx(value)*rx+dFdy(value)*ry)*sign(det)/max(abs(det),.0000001);
                float relief=vTile==11.?.094:vTile==1.?.026:vTile==8.?.019:vTile==3.?.017:.007;
                relief*=1.-smoothstep(42.,94.,range);
                n=safeNorm(n-clamp(relief*slope,vec3(-.2),vec3(.2)));
              }
              if(vTile==27.||vTile==33.){
                vec2 uv=vec2(vSite.z+.283*vSite.x,vSite.y+.222*vSite.x);
                vec4 fine=texture(uSchist,uv*.546);
                vec4 seams=texture(uSlate,uv*vec2(.159,.196));
                vec3 moss=mix(vec3(.096,.117,.037),vec3(.307,.342,.109),seams.a+.49*noise.r-.269);
                float detail=seams.b*.581+fine.b*.352+noise.y*.23-.577;
                if(vTile==27.){
                  vec3 granite=mix(vec3(.223,.227,.232),vec3(.574,.503,.412),seams.a);
                  granite+=detail*.647;
                  float cover=smoothstep(.48,.92,n.y+.29*(seams.a-.5)+.37*(noise.r-.5));
                  base=mix(base,mix(granite,moss,cover),.603);
                  n=safeNorm(n+vec3(fine.r-.5,seams.g-.5,seams.r-.5)*.947);
                }else{
                  float trace=smoothstep(.51,.89,seams.a*.653+noise.b*.322+detail*.217);
                  base=mix(base*(.899+.367*detail),moss,trace*.751);
                  n=safeNorm(n+vec3(fine.r-.5,seams.g-.5,seams.r-.5)*.493);
                }
              }
              vec3 R=reflect(-V,n);
              float nl=sat(dot(n,uLightDir));
              float grit=dot(noise-.5,vec3(.183,.07,.092));
              vec3 fill=ambientLight(n,vP)+vec3(.089,.069,.042)*(1.-max(0.,n.y));
              vec3 beam=uSunColor*(.102+.758*nl)*shade;
              vec3 col=base*(fill+beam)*(.987+grit);
              if(vTile==0.){
                // Salt streaks follow the tower. Sky bounce lights the shaded face.
                vec3 crust=texture(uFields,vec2(vP.x+vP.z,vP.y*.233)*.628).rgb;
                float leak=smoothstep(.55,.925,crust.r*.67+noise.b*.33);
                col*=1.-.196*leak;
                col+=base*vec3(.132,.129,.124);
                if(length(vSite.xz-vec2(-41.6,-67.2))<3.6){
                  vec2 uv=vec2(vP.x-.463*vP.z,vP.y*.06);
                  vec4 fleck=texture(uSchist,uv*.342);
                  float run=smoothstep(.425,.713,.65*fleck.a+.35*crust.r);
                  float rim=1.-smoothstep(.0,1.82+run,12.541-vSite.y);
                  col*=1.-.113*run-.224*rim*(.35+run);
                  col+=vec3(.075,.052,.026)*smoothstep(.642,.75,fleck.b*.68+crust.b*.32);
                }
              }
              if(vTile==32.){
                float fold=.88+.16*cos(vRepeatUV.x*10.4-uClock*3.25+vRepeatUV.y*.94);
                col=fold*base*(fill+.392*uSunColor);
              }
              if(vTile==7.){
                float occupied=step(.24,hash21(floor(vSite.xz*.13)));
                vec3 inside=vec3(1.29,.692,.238)*uDusk*(.331+.553*occupied);
                vec3 sky=uAmbient*smoothstep(-.32,.623,R.y)*(.251+.71*pow(1.-sat(dot(V,n)),4.));
                col+=(sky+inside)*(1.-im.a);
              }
              if(vTile==8.){
                float puddle=smoothstep(.27,.649,noise.g*.53+noise.r*.47)*uDamp;
                col*=.89-.183*puddle;
                col+=puddle*sat(n.y)*uAmbient*shade*(.203+.13*pow(sat(dot(R,uLightDir)),4.));
                if(vSite.x>-16.){
                  vec2 pool=texture(uContact,vec2((vSite.x+16.)/16.,(82.-vSite.z)/190.)).rg;
                  col+=base*vec3(.474,.265,.089)*pool.y*(uDusk+.39*uRain);
                  col*=1.-pool.x;
                }else{
                  float rho=length(vSite.xz-vec2(-41.6,-67.2));
                  col*=.51+.49*smoothstep(3.76,5.93,rho);
                  col*=1.-.43*smoothstep(14.68,16.76,rho);
                }
              }
              if(vTile==9.||vTile==10.||vTile==14.){
                // Slightly brighter enamel makes the landmark legible at speed.
                col+=base*vec3(.26,.26,.27);
              }
              if(vTile==4.||vTile==5.||vTile==13.||vTile==8.||vTile==9.||vTile==10.){
                float spec=pow(sat(dot(R,uLightDir)),vTile==8.?26.:71.);
                col+=spec*shade*uSunColor*(vTile==8.?.251:.68);
                float grazing=pow(1.-sat(dot(V,n)),4.);
                col+=uAmbient*grazing*.164*smoothstep(-.134,.45,R.y);
              }
              if(vTile==11.)col*=.729+.437*noise.r;
              fragColor=vec4(aerial(col,vP),1.);
            }
            """;

    /** Lantern haze: view-facing halo quad + two light-shaft quads. */
    public static final String GLOW_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            uniform mat4 uModel,uVP,uView;
            uniform vec3 uEye;
            out vec2 vCoord;
            out float vFacing,vRange;
            flat out float vGlow;
            void main(){
              vGlow=1.-abs(aPos.z);
              vec3 center=uModel[3].xyz;
              vec3 eye=uEye-center;
              vRange=length(eye);
              eye/=max(.1,vRange);
              vec3 dir=normalize(mat3(uModel)*vec3(1.,0.,0.));
              vec3 axis=normalize(dir*aPos.z-vec3(0.,.042,0.));
              vFacing=abs(dot(eye,dir));
              vec3 p;
              if(vGlow>.5){
                vec3 right=vec3(uView[0][0],uView[1][0],uView[2][0]);
                vec3 up=vec3(uView[0][1],uView[1][1],uView[2][1]);
                vCoord=vec2(2.*aPos.x-1.,aPos.y);
                p=center+eye*2.319+(right*vCoord.x+up*vCoord.y)*5.128;
              }else{
                vCoord=aPos.xy;
                vec3 side=cross(axis,eye);
                side*=inversesqrt(max(.00001,dot(side,side)));
                float lengthM=min(83.,vRange*.753);
                float disp=1.893+lengthM*aPos.x;
                p=center+axis*disp+side*aPos.y*(.669+.053*disp);
              }
              gl_Position=uVP*vec4(p,1.);
            }
            """;

    public static final String GLOW_FRAGMENT = """
            #version 300 es
            precision highp float;
            in vec2 vCoord;
            in float vFacing,vRange;
            flat in float vGlow;
            uniform float uDusk,uRain;
            out vec4 fragColor;
            void main(){
              float flash=smoothstep(.907,.997,vFacing);
              float airFactor=.192+.673*uDusk+.56*uRain;
              float visibility=exp(-vRange*(.0011+.0051*uRain));
              float a;
              if(vGlow>.5){
                float r=length(vCoord);
                float lens=exp(-r*r*14.5)+.277*exp(-r*r*5.2);
                float star=exp(-abs(vCoord.y)*38.)*exp(-abs(vCoord.x)*3.2);
                a=(.238+.527*flash)*lens+.231*star;
              }else{
                float profile=exp(-vCoord.y*vCoord.y*4.44);
                float along=(1.-vCoord.x)*exp(-vCoord.x*1.666);
                a=.243*profile*along*(.66+.431*flash);
              }
              fragColor=vec4(1.,.693,.317,a*airFactor*visibility);
            }
            """;
}
