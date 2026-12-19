package com.strada.game.graphics;

/**
 * Terrain hill surface (surface.js groundFrag + bosco.js grain/diff +
 * alpine.js snow): schist/slate triplanar-ish rock, fields-texture
 * grass/soil mats, chip flint, strata banding, liverwort colonies and
 * lake of moss, with soil darkening, bosco duff grain (512x512x2 array
 * texture) and the high-pass snowline. Vertex layout matches
 * TerrainSystem (position/normal/biome colour/road-frame uv=(l,d)).
 *
 * <p>Substitutions: soil-tile groundContact is approximated (zone from
 * distance to the player, mid occlusion) since the worker soil tiles
 * are not generated (W23); the far highlandColour reach blend is
 * dropped (terrain window is ±256 m); the biome vertex tint multiplies
 * the result to preserve the port's elevation/forest variation.
 */
public final class HillShader {
    private HillShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec3 aColor;
            layout(location=3) in vec2 aUv;
            uniform mat4 uMVP;
            out vec3 vNormal;
            out vec3 vColor;
            out vec3 vWorld;
            out vec2 vUv;
            void main(){
              vWorld=aPos;
              vNormal=aNormal;
              vColor=aColor;
              vUv=aUv;
              gl_Position=uMVP*vec4(aPos,1.0);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uSchist,uSlate,uChip,uFields;
            uniform highp sampler2DArray uBosco;
            uniform float uDamp,uForest;
            uniform vec3 uPlayerPos;
            in vec3 vNormal;
            in vec3 vColor;
            in vec3 vWorld;
            in vec2 vUv;
            out vec4 fragColor;
            vec4 bedGrains(vec3 p,vec3 n,vec3 view,vec2 warp,float dist,float layer,out vec3 bend){
              vec3 u=vec3(.937,.436,.278);
              vec3 v=vec3(-.278,.16,.937);
              vec2 tex=.574713*vec2(dot(p,u),dot(p,v))+warp;
              vec2 dx=dFdx(tex),dy=dFdy(tex);
              u-=n*dot(u,n);
              v-=n*dot(v,n);
              vec4 crest=textureGrad(uBosco,vec3(tex,layer),dx,dy);
              float nearWeight=1.-smoothstep(4.,12.5,dist);
              if(nearWeight>.001){
                vec2 shift=vec2(dot(u,view),dot(v,view))*(.011/max(.288,dot(n,view)));
                tex+=shift*((crest.b-.46)*nearWeight);
                vec4 resolved=textureGrad(uBosco,vec3(tex,layer),dx,dy);
                crest=mix(crest,resolved,.744);
              }
              bend=(crest.x-.5)*u+(crest.y-.5)*v;
              return crest;
            }
            void duff(inout vec3 col,inout vec3 slope,vec3 p,vec3 normal,vec3 view,
                      vec4 mass,vec4 cut,float dist,float forestCover,float weight){
              vec3 stones,stems;
              vec4 mica=bedGrains(p,normal,view,(mass.ba-.5)*.19,dist,1.,stones);
              vec4 bark=bedGrains(p,normal,view,(mass.ga-.5)*.19,dist,0.,stems);
              float warm=smoothstep(.57,.786,bark.a);
              float cup=1.-smoothstep(.078,.207,bark.a);
              float loam=smoothstep(.243,.596,bark.a)*(1.-warm);
              vec3 oldLeaf=mix(vec3(.244,.138,.059),vec3(.573,.381,.139),sat(1.47*mass.r-.23));
              vec3 fern=mix(vec3(.091,.137,.04),vec3(.269,.342,.101),mass.g);
              vec3 clay=mix(vec3(.176,.144,.097),vec3(.398,.328,.221),cut.g);
              vec3 litter=mix(vec3(.136,.117,.072),clay,loam);
              litter=mix(litter,fern,cup);
              litter=mix(litter,oldLeaf,warm);
              vec3 mineral=mix(vec3(.198,.175,.138),vec3(.462,.469,.443),mica.a);
              mineral*=.86+.25*mass.b;
              vec3 pigment=mix(mineral,litter,forestCover);
              float height=mix(mica.b-.504,bark.b-.456,forestCover);
              float intensity=mix(.427,.468,forestCover);
              vec3 base=mix(col,pigment,intensity);
              vec3 pigmentHi=base*(1.+1.027*height)+max(0.,height)*vec3(.08,.071,.061);
              col=mix(col,pigmentHi,weight);
              slope+=mix(stones,stems,forestCover)*weight*1.34;
            }
            vec3 mossAndGravel(vec3 soil,vec3 rock,vec3 p,float grain,float veins,float level,float green){
              vec3 speckle=texture(uFields,p.xz*.431+p.y*vec2(.124,.163)).rgb;
              float strata=veins*.38+grain*.25+speckle.r*.37;
              float coverage=smoothstep(.22,.703,level+(.523-strata)*.884);
              float cover=sat(green+(.43-speckle.b)*.89+(.5-grain)*.311);
              vec3 base=mix(soil,rock,coverage);
              vec3 moss=mix(vec3(.107,.112,.049),vec3(.303,.338,.12),speckle.g+.19*grain);
              return mix(base,moss,cover*.854)*(.752+.364*speckle.b+.103*grain);
            }
            float highPass(vec3 p){
              float latitude=smoothstep(14460.,15740.,-p.z)*(1.-smoothstep(17450.,18890.,-p.z));
              return latitude*smoothstep(291.,362.,p.y);
            }
            float snowField(vec3 p,vec3 n,float height,float grit,float bank,float flecks){
              if(height<.047)return 0.;
              vec2 slope=p.xz*vec2(.0241,.0293)+p.y*vec2(.0097,.0132);
              vec4 detail=texture(uFields,slope);
              float wind=.681*(detail.r-.5)+.243*(detail.g-.5)+.151*(detail.a-.5);
              float grains=.142*(grit-.524)+.287*(flecks-.5);
              float shelf=sat(n.y+.397*grains);
              float shade=1.-smoothstep(-.097,.661,dot(n,uLightDir));
              float level=height*.608+shelf*.406+.111*shade+wind+grains+bank*.484;
              return smoothstep(.964,1.166,level)*smoothstep(.077,.556,shelf);
            }
            float snowDepth(vec3 p,vec3 n,float height,float grit,float bank){
              return snowField(p,n,height,grit,bank,.5);
            }
            vec3 firn(float grain,float shade){
              return mix(vec3(.686,.752,.824),vec3(.883,.892,.891),shade)*(.919+.141*grain);
            }
            void main(){
              vec3 P=vWorld;
              if(P.y<.3)discard;
              vec3 n=normalize(vNormal);
              float alpine=highPass(P);
              vec3 r=normalize(uEye-P);
              vec2 pdiff=P.xz-uPlayerPos.xz;
              float zone=1.-smoothstep(324.,691.,dot(pdiff,pdiff));
              vec4 imprint=vec4(0.,zone*.35,zone*.55,zone);
              vec2 tuv=vUv;
              vec2 uv=vec2(abs(tuv.x)+P.y*.32,tuv.y);
              vec2 vert=vec2(tuv.y+P.x*.132,P.y+abs(tuv.x)*.264);
              vec4 rock=texture(uSchist,uv*.513);
              vec4 stone=mix(texture(uSlate,vert*.158),texture(uSchist,uv*.203),smoothstep(.247,.867,n.y));
              vec4 large=texture(uFields,uv*.027);
              vec4 flint=texture(uChip,uv*.743);
              vec2 runoff=vert*vec2(.256,.032)+vec2(large.g*.038,large.a*.123);
              vec4 seam=texture(uFields,runoff);
              float dist=length(uEye-P);
              float nearRock=1.-smoothstep(27.,72.,dist);
              float wall=1.-smoothstep(.42,.82,n.y);
              float detail=stone.b*.6+rock.b*.35+large.y*.21-.56;
              float fine=(flint.b-.475)*nearRock;
              float edge=smoothstep(.22,1.,abs(tuv.x)-4.21);
              float exposed=stone.a*.53+rock.b*.25+large.b*.22;
              float ravine=smoothstep(.54,.77,seam.r*.63+seam.a*.24+rock.a*.13);
              float channel=ravine*wall;
              float band=abs(large.a-.51+.11*(stone.b-.51)+.17*(rock.a-.5));
              float strata=(1.-smoothstep(.013,.029+fwidth(band),band))*wall;
              float dampStone=uDamp*(.32+.46*ravine+.19*wall);
              float shelf=n.y+.32*(stone.a-.5)+.47*(large.r-.5)+.31*(rock.a-.5)+.12*uForest;
              vec2 growthUV=vert*vec2(.082,.126)+vec2(.063,.126)*(seam.ra-.5);
              vec3 matNoise=texture(uFields,growthUV).rgb;
              float shelter=smoothstep(.411,.633,.52*matNoise.g+.271*matNoise.b+.209*seam.g+
                                        .21*(stone.b-.49)+.179*(flint.b-.47));
              float colony=edge*wall*shelter*(1.-alpine);
              float m=smoothstep(.503,.817,shelf+.13*ravine+.226*colony);
              float moss=smoothstep(.59,.75,seam.g+.22*(rock.b-.52)+.22*channel);
              vec3 grass=mix(vec3(.107,.117,.037),vec3(.287,.327,.105),sat(stone.a+large.r*.6-.33));
              grass+=.335*detail+.206*fine;
              float litter=smoothstep(.41,.736,large.b*.601+rock.a*.399+.34*fine)*uForest;
              grass=mix(grass,vec3(.247,.17,.092)+.41*detail+.29*fine,litter*.74);
              vec3 sand=vec3(.287,.253,.209)+detail*.275+fine*.38;
              vec3 granite=mix(vec3(.192,.211,.228),vec3(.571,.492,.398),exposed);
              granite+=detail*.612+.31*fine;
              granite*=1.-.281*strata-.31*channel;
              vec3 calcite=vec3(.397,.389,.348)*(.788+.597*seam.g+.638*fine);
              granite=mix(granite,calcite,wall*smoothstep(.469,.733,matNoise.r+.147*detail)*.679);
              vec3 velvet=mix(vec3(.143,.153,.045),vec3(.371,.398,.149),sat(.117+.69*rock.a+.211*large.b));
              granite=mix(granite,velvet*(.829+.411*stone.b+.47*detail+.54*fine),colony*.792);
              granite=mix(granite,grass,moss*(.204+.401*uForest+.158*ravine));
              grass=mix(grass,grass*vec3(1.12,.94,.82),alpine);
              float talus=smoothstep(.528,.79,large.g*.39+flint.a*.253+rock.a*.357+.197*(1.-edge));
              float lip=(1.-smoothstep(5.2,8.4,abs(tuv.x)))*(1.-wall);
              vec3 col=mix(sand,mix(granite,grass,m),edge);
              col=mix(col,sand*vec3(.964,1.,1.054),talus*lip);
              float crease=sat(imprint.z+(stone.a-.5)*.51*imprint.z);
              float concavity=imprint.y*(.793+.312*rock.a+.238*(seam.r-.532));
              float green=uForest*.57+.353*moss+.149*uDamp+.153*channel+.092*(1.-alpine)+.33*colony;
              vec3 shale=mossAndGravel(vec3(.172,.156,.121),vec3(.328,.302,.273),P,rock.b,stone.b,
                                       .581+.35*(stone.a-.5),green);
              col=mix(col,shale,crease*.865*(1.-.7*alpine));
              float mulch=concavity*(1.-crease)*uForest;
              col=mix(col,vec3(.191,.126,.062)*(.52+flint.b),mulch*.481);
              col*=1.-dampStone*(.217-.099*m);
              col*=clamp(vColor*2.6,vec3(.55),vec3(1.15));
              float sh=surfaceLight(P,n);
              float snow=snowField(P,n,alpine,stone.b,clamp(vColor.r*2.7468,0.,1.),.68*flint.a+.32*seam.g)*edge;
              vec3 micro=vec3(rock.r-.5,stone.g-.5,stone.r-.5);
              micro.xz+=(flint.rg-.5)*nearRock*.277;
              micro.y+=strata*.143-channel*.086;
              float duffAmount=sat(uForest*(.417+.52*m+.291*litter)+.307*moss-.391*crease-.257*wall+.566*colony);
              float weight=(1.-smoothstep(10.,27.,dist))*(.943-.197*m)*(1.-.625*wall);
              duff(col,micro,P,n,r,large,seam,dist,duffAmount,weight);
              col=mix(col,firn(rock.b,sh),snow);
              micro-=n*dot(micro,n);
              n=normalize(n+micro*(1.036-.751*snow));
              float nl=max(0.,dot(n,uLightDir));
              col*=ambientLight(n,P)+uSunColor*(nl+.163)*sh;
              col*=mix(.706+.429*large.b,.868+.143*large.b,snow);
              col*=1.-min(.562,.49*concavity)*(1.-.39*snow);
              float glimmer=pow(sat(dot(n,safeNorm(uLightDir+r))),32.);
              col+=uSunColor*(sh*dampStone*glimmer*(.021+.155*ravine)*(1.-m*.71)*(1.-snow));
              fragColor=vec4(aerial(col,P),1.);
            }
            """;
}
