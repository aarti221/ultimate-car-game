package com.strada.game.graphics;

/**
 * Shared GLSL prelude for the waterfall and cable-car programs: the
 * lighting/fog helpers of the original light.js {@code common} block,
 * restated against this renderer's uniform names (uLightDir/uSunColor/
 * uAmbient/uFogColor, the unit-2 shadow map) so both systems light exactly
 * like the rest of the world. Fog is the linear uFogStart/uFogEnd mix used
 * by every other ported shader rather than the original exponential haze.
 */
public final class ShaderCommon {
    private ShaderCommon() {}

    /** Uniform declarations plus sat/safeNorm/hash21/ambient/surface/aerial.
     *  Fragment prelude only: it carries the #version/precision header the
     *  composed fragment shaders need. */
    public static final String HEAD = """
            #version 300 es
            precision highp float;
            uniform vec3 uLightDir,uSunColor,uAmbient,uFogColor,uEye;
            uniform float uFogStart,uFogEnd,uClock,uDusk,uRain;
            uniform mat4 uLightVP;
            uniform sampler2D uShadowMap;
            uniform float uShadowEnabled;
            float sat(float x){return clamp(x,0.,1.);}
            vec3 safeNorm(vec3 x){return x*inversesqrt(max(1.e-8,dot(x,x)));}
            float hash21(vec2 p){
              vec3 q=fract(vec3(p.xyx)*.1031);
              q+=dot(q,q.yzx+33.33);
              return fract((q.x+q.y)*q.z);
            }
            vec3 ambientLight(vec3 n,vec3 p){
              return uAmbient*(.847+.306*n.y+.055*n.x);
            }
            float surfaceLight(vec3 p,vec3 n){
              if(uShadowEnabled<.5) return 1.;
              vec4 lp=uLightVP*vec4(p+n*.036+uLightDir*.034,1.);
              vec3 proj=lp.xyz/lp.w*.5+.5;
              if(proj.x<0.||proj.x>1.||proj.y<0.||proj.y>1.||proj.z>1.) return 1.;
              float depth=texture(uShadowMap,proj.xy).r;
              float bias=clamp(.002*(1.1-dot(n,uLightDir)),.0004,.004);
              return proj.z-bias>depth?.3:1.;
            }
            vec3 aerial(vec3 col,vec3 p){
              float f=clamp((distance(p,uEye)-uFogStart)/(uFogEnd-uFogStart),0.,1.);
              return mix(col,uFogColor,f);
            }
            """;
}
