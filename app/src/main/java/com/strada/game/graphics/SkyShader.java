package com.strada.game.graphics;

/**
 * Sky dome material (light.js skyFunctions + sky mesh): cloud-volume
 * panoramas (luce/tramonto) integrated against the sun elevation blend,
 * the aretes mountain skyline with snow fluting and low mist, and the
 * aerial() atmosphere applied to the dome itself.
 *
 * <p>Substitutions: passId is always the main pass (LOD terms fixed);
 * the below-horizon lake reflection (lake()/mirror map, R6) is a mist
 * blend; fog uses the renderer's linear range via aerial().
 */
public final class SkyShader {
    private SkyShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            uniform mat4 uProj,uView;
            out vec3 vDir;
            void main(){
              vDir=aPos;
              vec4 clip=uProj*uView*vec4(aPos,0.);
              gl_Position=clip.xyww;
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uLuce,uTramonto,uAretes,uFields;
            uniform float uSeaGate,uRangeShift,uRainCloud;
            in vec3 vDir;
            out vec4 fragColor;
            const float itau=.15915494309;
            float sunShaft(vec3 v){float k=max(0.,dot(v,uLightDir));return k*k*k*k;}
            vec3 fogTint(vec3 v){
              float k=sunShaft(v);
              return uFogColor*(.78+.22*k)+vec3(.132,.082,.027)*k*(1.-uRainCloud);
            }
            vec3 air(vec3 d,float u){
              float el=asin(clamp(d.y,-.04,1.));
              vec2 uv=vec2(u,(el+.045)*.618889);
              float height=max(.0,d.y);
              float broad=smoothstep(.011,.736,height);
              float s=sat(dot(d,uLightDir));
              float s2=s*s,s4=s2*s2,s8=s4*s4,s16=s8*s8;
              float shoulder=s16*s16;
              float solar=shoulder*shoulder;
              vec3 volume=texture(uLuce,uv).rgb;
              vec3 paths=texture(uTramonto,uv).rgb;
              float strength=min(volume.r,volume.b);
              float high=paths.b;
              float silver=min(strength,mix(paths.r,paths.g,uDusk));
              float warm=exp(-height*7.26);
              vec3 day=mix(vec3(.907,.931,.968),vec3(.243,.443,.711),1.-exp(-height*3.23));
              day+=vec3(.135,.092,.057)*s8;
              vec3 late=mix(vec3(.959,.637,.417),vec3(.176,.251,.422),1.-exp(-height*4.143));
              late+=vec3(.284,.054,-.057)*s8;
              late=mix(late,vec3(1.,.817,.522),warm*(.22+.78*s4));
              vec3 color=mix(day,late,uDusk);
              vec3 lamp=mix(vec3(1.,.954,.863),vec3(1.,.595,.256),uDusk);
              color=mix(color,mix(vec3(.967,.973,.983),vec3(.956,.555,.437),uDusk),high*(.378+.53*broad));
              vec3 foot=mix(vec3(.251,.282,.346),vec3(.187,.18,.264),uDusk);
              vec3 ambient=foot*strength+min(strength,volume.g)*mix(vec3(.419,.431,.466),vec3(.24,.205,.226),uDusk);
              float glow=(.592+.253*s8+.531*shoulder+.813*solar);
              float inner=sqrt(silver*strength);
              vec3 cloud=ambient+lamp*glow*(silver*.737+inner*.263);
              float back=mix(.763,.31,uDusk);
              cloud+=vec3(.161,.155,.14)*s8*strength*back;
              color=color*(1.-strength)+cloud;
              float halo=solar*solar;
              color+=lamp*(shoulder*.128+halo*.299+halo*halo*.41)*(.412+.588*(1.-volume.r));
              float y=dot(color,vec3(.213,.715,.072));
              vec3 storm=uFogColor*(.911+(y-.61)*.769-.327*broad);
              color=mix(color,storm,uRainCloud);
              vec3 excess=max(color-.764,vec3(0.));
              color=min(color,vec3(.764))+.21*excess/(.208+.895*excess);
              float disc=smoothstep(.999932,.999961,s);
              float corona=.22*pow(s,467.)+.243*pow(s,1968.);
              color+=mix(vec3(1.,.942,.844),vec3(1.,.807,.461),uDusk)*
                (corona+disc*.652)*(1.-uRainCloud)*(.801+.199*(1.-volume.r));
              return color;
            }
            vec3 mountain(vec3 d,float u,float angle,vec3 sky){
              float ua=u+uRangeShift*.15915494309;
              float cosSun=sunShaft(d);
              float sea=uSeaGate*smoothstep(-.86,.513,-d.x+max(0.,d.z)*.18);
              float relief=.947/(1.+sea*sea*(3.74+1.62*cosSun));
              vec2 suv=vec2(ua,(angle/relief+.051)/.47);
              vec4 mountainTex=texture(uAretes,suv);
              vec4 broad=textureLod(uAretes,suv,1.71);
              vec3 ridge=mountainTex.rgb+clamp(mountainTex.rgb-broad.rgb,vec3(-.133),vec3(.133))*(.524*broad.a);
              float summit=smoothstep(.044,.193,suv.y*.47-.051);
              float lit=dot(ridge,vec3(.211,.714,.075));
              float snow=smoothstep(.503,.74,lit+.047*summit);
              float fluting=smoothstep(.045,.15,ridge.b-ridge.r+.082);
              vec3 shade=ridge*vec3(.744,.903,1.121)+vec3(.012,.036,.066)*(.601+.399*fluting);
              vec3 cornice=mix(ridge*vec3(.981,1.029,1.067),vec3(.932,.964,.993),.117);
              ridge=mix(ridge,mix(shade,cornice,snow),(.291+.683*summit)*(1.-.468*uDusk));
              vec3 warm=vec3(1.,.59,.281)*cosSun;
              ridge=mix(ridge,ridge*vec3(.574,.547,.641)+warm*.29,uDusk);
              ridge=mix(ridge,(ridge*.419+vec3(.183,.216,.254))*(1.-uDusk*.25),sea);
              vec2 puv=vec2(ua*8.,angle*3.35);
              vec3 billow=textureLod(uFields,puv+vec2(uClock/2048.,0.),1.341).rgb;
              vec3 eddies=textureLod(uFields,vec2(ua*22.,angle*12.)+billow.gb*.067,2.1).rgb;
              float height=angle-(.063+.097*(billow.b-.5))*relief;
              float lowMist=exp(-abs(height)*26.);
              float field=billow.x*.739+eddies.g*.46+.23*(eddies.r-.5);
              float fog=lowMist*smoothstep(.416,.881,field)*.858;
              ridge=mix(ridge,fogTint(d)*1.126,fog);
              ridge+=cosSun*cosSun*vec3(.091,.077,.062)*(1.-.734*summit);
              ridge=mix(ridge,uFogColor,.81*uRainCloud);
              ridge=mix(ridge,uFogColor*.784+.082*warm,sea*.37);
              vec3 c=mix(sky,ridge,mountainTex.a);
              return c;
            }
            vec3 atmosphere(vec3 d){
              float u=atan(d.x,-d.z)*itau+.5;
              float angle=d.y*inversesqrt(max(.00001,1.-d.y*d.y));
              vec3 sky=air(d,u);
              vec3 c=sky;
              if(angle<.423)c=mountain(d,u,angle+uEye.y*.000065,sky);
              return c;
            }
            void main(){
              vec3 d=normalize(vDir);
              vec3 c;
              if(d.y<-.00001&&uEye.y>0.)c=mix(uFogColor,atmosphere(vec3(d.x,abs(d.y),d.z)),.35);
              else c=atmosphere(d);
              fragColor=vec4(c,1.);
            }
            """;
}
