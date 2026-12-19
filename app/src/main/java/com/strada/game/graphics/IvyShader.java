package com.strada.game.graphics;

/**
 * Rock-host ivy and saxifrage ({@code ivy.js} vertex/fragment): a 32-slot
 * rig array (4 hosts x 8 simultaneous copies) drives lobed blades and
 * joint grasses pinned to the rock surface with a wind pulse on their
 * flexible tips. Fragment handles the folded blade kinds (midrib + lateral
 * veins, edge veins, grass blades, rosette leaves), surfaceLight shadow,
 * back-lit sunShaft transmission and damp gloss.
 *
 * <p>Substitutions: three.js cameraPosition/viewMatrix/projectionMatrix
 * become uEye/uMVP; common() names map to ShaderCommon.HEAD
 * (sun -> uLightDir, keyLight -> uSunColor, bounce -> uAmbient,
 * damp -> uDamp); fog uses the linear uFogStart/uFogEnd aerial().
 */
public final class IvyShader {
    private IvyShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aBlade;
            layout(location=2) in vec4 aProfile;
            layout(location=3) in vec4 aPigment;
            layout(location=4) in vec2 aAnatomy;
            layout(location=5) in float aRig;
            uniform mat4 uIvyRigs[32];
            uniform vec2 uIvyUnits;
            uniform mat4 uMVP;
            uniform vec3 uEye;
            uniform float uClock,uRain;
            out vec3 vP,vN,vC;
            out vec4 vLeaf;
            void main(){
              mat4 transform=uIvyRigs[int(aRig+.5)];
              mat3 m=mat3(transform);
              vec3 surface=transform[3].xyz;
              float phase=transform[1].w;
              float end=transform[3].w;
              float range=length(surface-uEye);
              float growth=1.-smoothstep(end*.736,end,range);
              vec3 anchor=aPos*uIvyUnits.x;
              vec3 offset=aBlade*(uIvyUnits.y*transform[0].w*growth);
              vec3 P=m*(anchor+offset)+surface;
              vec3 scale=vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]));
              vec3 N=normalize(m*(aProfile.xyz/scale));
              // The branch and all of its petioles remain pinned to their rock.
              // Flexible tips catch the same gust with a small spatial phase shift.
              float pulse=sin(dot(P.xz,vec2(.543,.813))+uClock*2.613+phase);
              float wave=sin(P.y*6.28+uClock*3.4-phase*.6);
              float lift=aPigment.a*growth*(.0079+.0041*uRain);
              P.xz+=vec2(.73*pulse+.39*wave,.511*pulse-.27*wave)*lift;
              P.y+=.397*wave*lift;
              vec2 uv0=aAnatomy*.01;
              float hue=sin(phase);
              vec3 tone=vec3(1.+.129*hue,1.+.037*hue,1.-.142*hue);
              vC=aPigment.rgb*tone*transform[2].w;
              vLeaf=vec4(uv0,aProfile.w,aPigment.a);
              vP=P;
              vN=N;
              gl_Position=uMVP*vec4(P,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform float uDamp;
            in vec3 vP,vN,vC;
            in vec4 vLeaf;
            out vec4 fragColor;
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            void main(){
              vec3 n=normalize(vN);
              vec3 view=safeNorm(uEye-vP);
              if(dot(view,n)<0.)n=-n;
              float kind=floor(vLeaf.z+.5);
              float x=abs(vLeaf.x),y=vLeaf.y;
              vec3 c=vC;
              float vein=0.,gloss=.011;
              float ao=.722+.213*vLeaf.w;
              float edge=0.;
              if(kind==1.){
                // A pale midrib divides the folded blade. Two lateral pairs of
                // veins run out to its terminal lobes. Widen only at subpixel scale.
                float rib=min(x,min(abs(y-.646*x-.029),abs(y+.336*x-.014)));
                float fw=clamp(fwidth(rib),.002,.145);
                vein=1.-smoothstep(.007,.026+fw,rib);
                vein*=.027/(.026+fw);
                c=mix(c,vec3(.511,.593,.281),.48*vein);
                ao+=.093+.084*y;
                edge=max(x*1.516,y*.902);
                gloss=.114+.327*uDamp;
              }else if(kind==2.||kind==3.){
                c*=.93+.131*x;
                edge=.378*y;
                ao=.571+.46*y;
                gloss=kind==2.?.032:.144;
              }else if(kind>3.){
                ao=1.167;
              }else{
                ao=.617;
              }
              float shade=surfaceLight(vP,n*.712+vec3(0.,.368,0.));
              float diff=dot(n,uLightDir);
              float through=sunShaft(-view);
              float light=.147+.671*max(0.,diff)+.376*abs(diff)+.287*through;
              vec3 ambient=uAmbient*(.897+.173*n.y);
              vec3 direct=uSunColor*(shade*light);
              vec3 colour=c*(ambient+direct)*ao;
              float shine=pow(max(0.,dot(n,safeNorm(view+uLightDir))),29.);
              colour+=uSunColor*(shade*(shine*gloss+.097*through*edge));
              colour+=vec3(.039,.042,.016)*vein*shade;
              fragColor=vec4(aerial(colour,vP),1.);
            }
            """;
}
