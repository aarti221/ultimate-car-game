package com.strada.game.graphics;

/**
 * Road-sign material (surface.js signFrag): reflective printed plates
 * from the canvas atlas (SignAtlas) with lamp-beam glow and near-field
 * foil/dust, galvanized alloy hardware by material code, bearing the
 * plate shadow bias of the original.
 */
public final class SignShader {
    private SignShader() {}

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
            uniform sampler2D uSigns,uFields;
            uniform vec3 uPlayerPos,uPlayerDir;
            uniform float uLampsOn,uDamp,uShadePixel;
            in vec3 vP;
            in vec3 vN;
            in vec2 vCoord;
            in vec3 vPaint;
            out vec4 fragColor;
            void main(){
              vec3 P=vP;
              vec3 n=safeNorm(vN);
              vec3 view=normalize(uEye-P);
              float near=1.-smoothstep(27.,78.,length(uEye-P));
              float nl=sat(dot(n,uLightDir));
              bool plate=vPaint.z<.5||abs(vPaint.z-3.)<.5;
              float span=212.*uShadePixel*sqrt(max(0.,1.-nl*nl));
              float bias=plate?clamp(span-.036-.034*nl,0.,.126):0.;
              float sh=surfaceLight(P+n*bias,n);
              if(plate)sh*=smoothstep(0.,.14,nl);
              vec3 amb=ambientLight(n,P);
              vec3 ambient=amb+uSunColor*(.135+nl*.614)*sh;
              vec3 c;
              if(vPaint.z<.5){
                vec3 base=texture(uSigns,vCoord).rgb;
                vec3 delta=P-uPlayerPos;
                float along=dot(delta,uPlayerDir);
                float across=abs(dot(delta.xz,vec2(-uPlayerDir.z,uPlayerDir.x)));
                float beam=smoothstep(.7,8.,along)*(1.-smoothstep(42.,96.,along));
                beam*=1.-smoothstep(.15,.43,across/max(1.,along));
                float glow=pow(sat(dot(n,view)),6.)*(.053+.114*uDusk+.054*uRain+.146*uLampsOn*beam);
                c=base*min(vec3(1.014),ambient+(.357+glow));
                if(near>.0){
                  vec2 xy=vPaint.xy;
                  vec3 foil=texture(uFields,xy*vec2(4.23,1.67)+.23).rgb;
                  float dust=(1.-smoothstep(-.44,-.203,xy.y))*(.27+.73*foil.g);
                  float satin=.975+.05*foil.r-.044*dust;
                  float flash=pow(sat(dot(safeNorm(view+uLightDir),n)),42.);
                  c*=mix(1.,satin,near);
                  c+=near*((.068+.08*uDamp)*sh*flash+.012*glow)*uSunColor;
                }
              }else{
                vec3 R=reflect(-view,n);
                float h=pow(sat(dot(n,safeNorm(uLightDir+view))),82.);
                float k=vPaint.z;
                vec3 alloy=k<1.5?vec3(.341,.363,.393):k<2.5?vec3(.631,.662,.701):
                    k<3.5?vec3(.253,.276,.297):k<4.5?vec3(.173,.186,.203):k<5.5?vec3(.483,.507,.542):vec3(.054,.059,.067);
                float grain=texture(uFields,(P.xy+P.zy*.623)*.583).b;
                c=alloy*(ambient*(.901+.215*grain)+uAmbient*.377*smoothstep(-.39,.6,R.y));
                c+=uSunColor*(.069+.712*sh)*h*step(k,5.5);
              }
              fragColor=vec4(aerial(c,P),1.);
            }
            """;
}
