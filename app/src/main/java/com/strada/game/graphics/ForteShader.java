package com.strada.game.graphics;

/**
 * Rocca dell'Airone island material (forte.js): the hand-drawn masonry /
 * shutter / planting atlas with metric course projection, clock hands,
 * moored-boat heave, pennant billow, terrain staining, grass and fir
 * clusters, emissive lanterns and the open-shore distance extinction.
 * Reflection-camera and passId branches are simplified to the main pass.
 */
public final class ForteShader {
    private ForteShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec4 aProfile;
            layout(location=2) in vec4 aFinish;
            layout(location=3) in vec2 aCourse;
            layout(location=4) in float aTier;
            uniform mat4 uMVP,uModel;
            uniform float uClock,uDusk,uUvScale;
            uniform vec2 uDial;
            uniform vec4 uHands;
            uniform vec3 uCoverage;
            out vec2 vMetric;
            out vec3 vP,vN,vInk;
            out vec4 vPaint;
            void main(){
              vec3 local=aPos,normal0=aProfile.xyz/127.;
              vMetric=aCourse*uUvScale;
              float code=aProfile.w;
              if(code>63.5){
                // A soft heave and pitch about the mooring, in metres.
                code-=64.;
                float rock=.0089*sin(uClock*1.178+.83)+.0036*sin(uClock*1.712);
                local.y+=.047*sin(uClock*1.834)+(local.x-34.84)*rock;
                local.x-=local.y*rock;
                local.z+=local.y*.0068*cos(uClock*1.321);
              }
              if(code==44.){
                // Billow from the hoist, leaving the full attachment edge still.
                float q=vMetric.x;
                float wave=19.*q+3.1*vMetric.y-uClock*4.12+local.y*.127;
                local.z+=q*(.387*sin(wave)+.147*sin(wave*1.92));
                local.y+=q*(.124*sin(7.*q-uClock*2.6)+.041*sin(wave*2.15));
                normal0.x-=q*.36*cos(wave);
              }else if(code==22.||code==23.){
                vec2 phase=code==22.?uHands.xy:uHands.zw;
                mat2 spin=mat2(phase.x,-phase.y,phase.y,phase.x);
                local.xy=uDial+spin*(local.xy-uDial);
                normal0.xy=spin*normal0.xy;
              }
              vP=(uModel*vec4(local,1.)).xyz;
              vN=mat3(uModel)*normal0;
              float bits=aFinish.w;
              float day=mod(floor(bits/64.),2.);
              float evening=step(128.,bits);
              float visibility=aTier<.5?uCoverage.x:aTier<1.5?uCoverage.y:uCoverage.z;
              vInk=vec3(mod(bits,64.)/63.,mix(day,evening,uDusk),visibility);
              vPaint=vec4(aFinish.rgb/255.,code);
              gl_Position=uMVP*vec4(local,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uFortes,uFields;
            in vec2 vMetric;
            in vec3 vP,vN,vInk;
            in vec4 vPaint;
            out vec4 fragColor;
            float sq(float x){return x*x;}
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            vec3 fogTint(vec3 v){
              float k=sunShaft(v);
              return uFogColor*(.78+.22*k)+vec3(.132,.082,.027)*k*(1.-uRain);
            }
            vec4 surface(float k){
              // Measure derivatives before wrapping the four by four sheet so thin
              // edges sample the correct finish, even when a course spans a seam.
              vec2 dx=dFdx(vMetric),dy=dFdy(vMetric);
              float footprint=max(length(dx),length(dy))*372.;
              float limitGrad=min(1.,23.4/max(.001,footprint));
              float edge=clamp(footprint-3.,0.,19.8)/372.;
              vec2 local=k<8.?fract(vMetric):vMetric;
              vec2 tile=vec2(mod(k,4.),3.-floor(k*.25))*.25;
              vec2 sampleUV=tile+(6.+372.*clamp(local,edge,1.-edge))/1536.;
              return textureGrad(uFortes,sampleUV,dx*(.2421875*limitGrad),dy*(.2421875*limitGrad));
            }
            void main(){
              vec3 v=vP-uEye;
              float dist=length(v);
              vec3 dir=v/max(.01,dist);
              float code=floor(vPaint.w+.5);
              float k=mod(code,32.);
              vec4 texel=k<16.?surface(k):vec4(1.);
              vec2 coord=vec2(vP.x-vP.z*.71,vP.y+(vP.x+vP.z)*.18);
              vec4 stain=texture(uFields,coord*vec2(.042,.039));
              vec3 dx=dFdx(vP),dy=dFdy(vP);
              vec2 height=vec2(dFdx(texel.a),dFdy(texel.a));
              if(vP.y<.012)discard;
              if(vInk.z<.9999){
                float rank=fract(52.982*.9999*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
                if(rank>vInk.z)discard;
              }
              if(k>=8.&&k<16.&&texel.a<(k<13.?.114:.321))discard;
              vec3 n=safeNorm(vN);
              if(dot(n,dir)>.0)n=-n;
              vec3 pigment=texel.rgb*vPaint.rgb;
              float ao=.508+.504*vInk.x;
              float visibility=vInk.y;
              float low=1.-smoothstep(.064,1.922,vP.y+.476*stain.y);
              vec3 glow=vec3(0.);
              float gloss=.038;
              float duskLight=smoothstep(.243,.971,uDusk+.235*uRain);
              if(k<8.){
                if(dist<431.){
                  vec3 a=cross(dy,n),b=cross(n,dx);
                  float det=dot(dx,a);
                  vec3 grad=sign(det)*(height.x*a+height.y*b)/max(abs(det),.00001);
                  n=safeNorm(n-grad*(k==5.?.224:.093));
                }
                float grime=smoothstep(.274,.743,stain.x+.161*stain.z-.096);
                pigment*=.842+.193*stain.y+.081*stain.w;
                if(k<4.||k==5.){
                  float age=grime*(1.-smoothstep(6.,49.,vP.y));
                  pigment*=1.-vec3(.273,.204,.35)*age;
                  pigment*=1.-vec3(.398,.308,.181)*low;
                }
                if(k==4.)pigment*=vec3(1.11,1.066,.983);
                if(k==6.)gloss=.249;
                gloss+=low*.177+uRain*.071;
              }else if(k<11.){
                float glass=smoothstep(.298,.607,texel.a);
                if(code>31.)glow+=vec3(1.,.624,.236)*glass*(.084+1.22*duskLight);
                gloss+=.241*glass;
              }else if(k==12.){
                glow+=pigment*vec3(.318,.229,.124)*sunShaft(dir);
              }else if(k>=13.&&k<16.){
                // Fir and ivy clusters have their own painted canopy occlusion.
                float tip=vMetric.y;
                ao=mix(.57,1.072,tip);
                vec3 canopy=vec3(vMetric.x-.5,.82*tip-.196,.146);
                n=safeNorm(n*.446+canopy);
                visibility=.37+.41*tip;
                glow+=uSunColor*vec3(.124,.118,.043)*sunShaft(dir)*tip;
                gloss=.0;
              }else if(k==17.){
                gloss=.311;
              }else if(k==18.){
                glow=pigment*(.691+1.295*duskLight);
              }else if(k>=20.){
                gloss=.193;
                if(k>20.)glow+=pigment*(.244+.551*duskLight);
              }
              float lambert=max(0.,dot(n,uLightDir));
              float rim=max(0.,dot(-n,uLightDir));
              float shine=pow(max(0.,dot(reflect(dir,n),uLightDir)),47.);
              vec3 fill=uAmbient*(.869+.226*n.y+.055*n.x)*ao;
              vec3 warm=vec3(.098,.073,.048)*(.227+.773*rim)*(.87+.43*uDusk)*(1.-uRain);
              vec3 direct=uSunColor*(.056+.815*lambert*visibility)*(.61+.39*ao);
              vec3 c=pigment*(fill+direct+warm*ao)+glow;
              c+=uSunColor*(visibility*shine*gloss);
              // Distance extinction follows the open shore, including in its
              // reflection. A low bank of rain closes the view in storm weather.
              float haze=1.-exp(-dist*(.00059+uRain*.0045));
              float glint=sunShaft(dir);
              c+=vec3(1.,.721,.357)*glint*glint*(.018+.031*uDusk)*(1.-uRain);
              fragColor=vec4(mix(c,fogTint(dir),haze),1.);
            }
            """;
}
