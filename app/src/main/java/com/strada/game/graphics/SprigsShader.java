package com.strada.game.graphics;

/**
 * Tree-host branchlets ({@code sprigs.js} vertex/fragment): tree-side
 * shoots growing from real terminal sockets of the five detailed tree
 * specimens. Each instance matrix carries the host frame x socket local
 * frame with the branch phase in [0].w and the host colour in the
 * remaining diagonal slots; vertex growth fades toward the root
 * (shootRange = density factor), wind gust and blade flutter displace
 * the shoot, and the fragment shares the broad-leaf/fir needle material
 * (negative vein.y distinguishes needles) with surfaceLight shadow,
 * rim transmission, venation, damp glint and sun-facing sheen.
 *
 * <p>Substitutions: three.js built-ins become uMVP/uPlayerPos/uEye;
 * common() names map to ShaderCommon.HEAD (sun -> uLightDir,
 * keyLight -> uSunColor, bounce -> uAmbient, damp -> uDamp);
 * linear fog aerial() instead of exponential fogTint.
 */
public final class SprigsShader {
    private SprigsShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aVein;
            layout(location=3) in vec4 aPigment;
            layout(location=4) in mat4 iMatrix;
            uniform mat4 uMVP;
            uniform vec3 uPlayerPos,uEye;
            uniform float uClock,uShootRange;
            out vec3 vP,vN,vBase;
            out vec2 vUV;
            void main(){
              vec3 start=iMatrix[3].xyz;
              float dist=length(start.xz-uPlayerPos.xz);
              float phase=iMatrix[0].w;
              float growth=1.-smoothstep(10.24,17.8,dist/uShootRange);
              if(growth<.009){
                gl_Position=vec4(3.,3.,3.,1.);
                return;
              }
              vec3 p=aPos*growth;
              vec3 delta=mat3(iMatrix)*p;
              float wind=sin(dot(start.xz,vec2(.651,.159))+uClock*1.35);
              wind+=.5*sin(start.z*.13-uClock*2.83);
              float blade=sin(phase+uClock*3.47+aPos.z*5.15);
              float flex=.024*wind*max(0.,-p.z);
              delta.x+=flex;
              delta.z+=.51*flex;
              delta.y+=.0105*blade*aPigment.a*growth;
              vN=normalize(mat3(iMatrix)*(aNormal+vec3(.041,.062,.047)*blade*aPigment.a));
              vP=delta+start;
              vBase=aPigment.rgb*vec3(iMatrix[1].w,iMatrix[2].w,iMatrix[3].w);
              vUV=aVein;
              gl_Position=uMVP*vec4(vP,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform float uDamp;
            in vec3 vP,vN,vBase;
            in vec2 vUV;
            out vec4 fragColor;
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            void main(){
              vec3 v=normalize(uEye-vP);
              vec3 n=normalize(vN);
              float facing=dot(n,v);
              float side=facing*inversesqrt(facing*facing+.025);
              float light=surfaceLight(vP,vec3(0.,.77,0.)+n*.211);
              float incidence=dot(n,uLightDir)*side;
              float front=max(0.,incidence),back=max(0.,-incidence);
              float rim=sunShaft(-v);
              float lamina=smoothstep(.0,.11,abs(vUV.y));
              // Fade fine venation under minification before it turns into aliasing.
              float x=abs(vUV.x),w=max(.016,fwidth(vUV.x));
              float midrib=sat(.5+(.021-x)/w)*min(1.,.042/w);
              float pitch=4.75*vUV.y-.74*x;
              float branching=(1.-smoothstep(.018,.089,abs(fract(pitch)-.5)))*
                (1.-smoothstep(.12,.49,fwidth(pitch)))*(1.-x);
              float veins=step(0.,vUV.y)*lamina*(.184*midrib+.092*branching);
              vec3 c=vBase*(.953+.065*n.y*side+veins);
              vec3 sky=uAmbient*(.741+.156*n.y*side+.091*light);
              float direct=.174+front*.68+back*(.323+.536*rim)*lamina;
              float glint=pow(abs(dot(n,safeNorm(uLightDir+v))),32.)*front;
              c*=sky+uSunColor*(direct*light);
              c+=uSunColor*(glint*light*lamina*(.083+.175*uDamp));
              fragColor=vec4(aerial(c,vP),1.);
            }
            """;
}
