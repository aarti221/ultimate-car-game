package com.strada.game.graphics;

/**
 * Hero-car lamp hardcoat covers (lamp-glass.js): transparent shell over
 * the opaque optical stack with seal/edge/kind/shoulder finish codes,
 * moisture beads on the lens pane, fine flutes on sealed-beam cassettes,
 * concentric tail-lens steps, Fresnel clearcoat reflection, sun glint and
 * tunnel ceiling-light pools.
 *
 * <p>Substitution: the cube probe sample is the analytic sky/sun gradient
 * (R7 cube probe pass pending); fog matches the renderer convention.
 */
public final class LampGlassShader {
    private LampGlassShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec4 aFinish;
            uniform mat4 uModel,uViewProj;
            uniform vec3 uEye;
            out vec3 vSurface,vView,vLocal;
            out vec4 vGlass;
            void main(){
              vec4 world=uModel*vec4(aPos,1.0);
              vView=uEye-world.xyz;
              vSurface=mat3(uModel)*aNormal;
              vLocal=aPos;
              vGlass=aFinish/vec4(255.,255.,1.,255.);
              gl_Position=uViewProj*world;
            }
            """;

    public static final String FRAGMENT = """
            uniform sampler2D uBeads;
            uniform vec3 uTunnelHue,uPlayerPos,uPlayerDir;
            uniform float uOdometer,uLensMoisture,uUnder;
            in vec3 vSurface,vView,vLocal;
            in vec4 vGlass;
            out vec4 fragColor;
            vec3 probeEnv(vec3 R,float blur){
              vec3 zenith=mix(uAmbient*1.7,uSunColor*.45,.4);
              vec3 col=mix(uFogColor*.92,zenith,smoothstep(-.08,.65,R.y));
              col+=uSunColor*pow(sat(dot(R,uLightDir)),24.)*.85;
              float rough=clamp(blur*.16,0.,.8);
              return mix(col,(uFogColor+uAmbient)*.5,rough);
            }
            void main(){
              vec3 V=normalize(vView),N=normalize(vSurface);
              vec3 P=uEye-vView;
              float seal=vGlass.x,edge=vGlass.y,kind=vGlass.z,shoulder=vGlass.w;
              float rear=step(2.5,kind),classic=step(3.5,kind)+1.-step(.4,abs(kind-2.));
              // The lens data is in metres. Map the sloped forward domes in a
              // diagonal plane instead of stretching the drops across the crowns.
              vec2 pane=vLocal.xy;
              if(kind<1.5)pane.y=dot(vLocal.yz,vec2(.694,.72));
              vec4 bead=texture(uBeads,pane*.899,-.096);
              float water=uLensMoisture*smoothstep(.103,.69,bead.b)*(.527+.238*N.y);
              vec3 T=normalize(cross(N,abs(N.y)<.8?vec3(0,1,0):vec3(0,0,1)));
              vec3 B=cross(N,T);
              vec2 slope=(bead.rg-.5)*water*1.35;

              // Fine upright flutes on a sealed-beam cassette, concentric steps on
              // the round tail lenses. Fade them into the finish below pixel scale.
              float x=abs(vLocal.x);
              float c=x<.6?.486:.713;
              float u=c/.894;
              vec2 radial=vec2(x-c,vLocal.y-.663-.013*(.78*u*u+.22*pow(u,8.)));
              float phase=mix(x*149.,length(radial)*267.,rear);
              float ripple=classic*(1.-smoothstep(.162,.485,fwidth(phase)))*sin(phase*6.2831853);
              slope+=mix(vec2(1.,0.),radial/max(.005,length(radial)),rear)
                     *ripple*(.003+.036*shoulder);
              N=normalize(N+slope.x*T+slope.y*B);
              vec3 R=reflect(-V,N);
              float nv=sat(dot(N,V)),f1=sat(1.-nv),f2=f1*f1;
              float f=f2*f2*f1;
              // Match the projected reflection volume of the surrounding clearcoat.
              vec3 delta=P-uPlayerPos-vec3(0.,1.224,0.);
              vec3 reach=(vec3(9.2,12.7,14.)-sign(R)*delta)/max(vec3(.003),abs(R));
              vec3 ref=R*max(3.,min(reach.x,min(reach.y,reach.z)))+.72*delta;
              vec3 reflection=probeEnv(ref,.113+seal*2.7);
              reflection=max(vec3(.0),(reflection-.192)*1.23+.188);
              if(uUnder>.01){
                vec3 spot=P+R*((6.28+uPlayerPos.y-P.y)/max(.035,R.y));
                float lateral=abs(dot(spot-uPlayerPos,vec3(-uPlayerDir.z,0.,uPlayerDir.x)));
                float station=uOdometer+dot(spot-uPlayerPos,uPlayerDir);
                float gap=max(0.,abs(mod(station,8.)-4.)-1.);
                reflection+=uTunnelHue*uUnder*smoothstep(.11,.384,R.y)
                  *exp(-abs(lateral-2.42)*2.454-gap*1.477)*1.53;
              }
              vec3 H=safeNorm(V+uLightDir);
              float nh=sat(dot(N,H));
              vec3 span=fwidth(N);
              float focus=1./(1.+146.*dot(span,span));
              float glint=focus*pow(nh,1840.*focus)+.056*pow(nh,132.);
              if(glint>.0004)glint*=surfaceLight(P,N);
              vec3 spectral=mix(vec3(.939,.987,1.),vec3(.902,.926,1.),f);
              spectral=mix(spectral,vec3(1.,.959,.913),classic*.52);
              // Premultiplied intensity permits a bright pin highlight without
              // whitening the transmitted light pipes. The smoked rear cover has
              // slightly higher absorption, especially around the perimeter.
              float front=1.-rear;
              float coat=(.093+.023*front+.458*f+.067*shoulder+.201*edge+(.213-.071*front)*water)
                         *(1.-.249*rear);
              float absorption=.018+.024*rear+.029*shoulder;
              float alpha=coat+(1.-coat)*absorption;
              vec3 color=spectral*(reflection*coat+uSunColor*glint*(.842+.69*water));
              color+=vec3(.078,.106,.145)*(edge+.083*shoulder+.067*water);
              // The internal return catches a thin line of skylight along the
              // curved front cover. Keep the projector axes and rear blades clear.
              float rim=front*f*(.226+.774*f)*(1.-.56*uUnder);
              color+=vec3(.235,.307,.376)*rim*(.352+.391*sat(N.y)+.465*reflection.g);
              vec3 bond=vec3(.016,.022,.028)+reflection*(.071+.176*f);
              fragColor=vec4(mix(color,bond,seal),mix(alpha,.977,seal));
            }
            """;
}
