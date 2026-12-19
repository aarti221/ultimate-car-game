package com.strada.game.graphics;

/**
 * Passo habitat rocks (vegetation.js cliffFrag, ROCK material): the four
 * pass.bin boulders and two scree beds shaded with folded schist/slate
 * beds, silty laminae, cross joints and cleavage shelves, quartz and
 * calcite veins, moss colonies, highland snow/firn, bosco grain array
 * micro-relief and damp sheen, plus the low-cluster taper and
 * distance bury from the ROCK vertex stage.
 *
 * <p>Substitutions: soil-tile groundContact is approximated from the
 * player distance as in HillShader (W23 streaming pending); the
 * reflection pass (passId > 0.5) is not drawn here, so that branch is
 * removed; the falesia proxy flag is unused.
 */
public final class CliffShader {
    private CliffShader() {}

    public static final String VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=1) in vec3 aNormal;
            layout(location=2) in vec2 aUv;
            layout(location=3) in vec4 aInfo;
            layout(location=4) in mat4 iMatrix;
            layout(location=8) in vec3 aColor;
            uniform mat4 uMVP;
            uniform vec3 uPlayerPos;
            out vec3 P,N,Vcolor;
            out vec2 coord;
            out vec4 vMode;
            void main(){
              coord=aUv;
              vMode=aInfo;
              Vcolor=aColor;
              vec3 q=iMatrix[3].xyz;
              mat3 m=mat3(iMatrix);
              vec3 p=aPos;
              float span=iMatrix[0].w;
              if(span>1.){
                float grow=1.-smoothstep(.644*span,span,length(uPlayerPos.xz-q.xz));
                if(grow<.0001){gl_Position=vec4(3.,3.,3.,1.);return;}
                p*=grow;
                coord=vec2(iMatrix[2].w,grow);
              }else if(span< -1.){
                float edge=-span;
                float bury=smoothstep(.731*edge,edge,length(uPlayerPos.xz-q.xz));
                if(bury>.999){gl_Position=vec4(3.,3.,3.,1.);return;}
                p.y-=bury*.98;
                p*=1.-bury;
              }
              vec3 local=m*p;
              vec3 scale=vec3(dot(m[0],m[0]),dot(m[1],m[1]),dot(m[2],m[2]));
              N=normalize(m*(aNormal/scale));
              P=q+local;
              gl_Position=uMVP*vec4(P,1.);
            }
            """;

    public static final String FRAGMENT = ShaderCommon.HEAD + """
            uniform sampler2D uSchist,uSlate,uFields;
            uniform highp sampler2DArray uBosco;
            uniform float uDamp,uForest,uRainCloud,uShadePixel;
            uniform vec3 uPlayerPos;
            in vec3 P,N,Vcolor;
            in vec2 coord;
            in vec4 vMode;
            out vec4 fragColor;
            float sq(float x){return x*x;}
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
            // Soil-tile contact is approximated like HillShader (W23 pending).
            vec4 groundContact(vec3 p){
              vec2 offset=p.xz-uPlayerPos.xz;
              float zone=1.-smoothstep(324.,691.,dot(offset,offset));
              return vec4(0.,zone*.35,zone*.55,zone);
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
              // Coverage and projections use one continuous outward normal. Per-face
              // derivatives would redraw every edge of the source triangulation in snow.
              vec3 n=safeNorm(N);
              float alpine=highPass(P);
              vec3 view=safeNorm(uEye-P);
              float shade=dot(n,uLightDir);
              vec4 foot=groundContact(P);

              // Local dip and strike, in metres. A common folded bed cuts through
              // adjacent outcrops and continues across the smaller pieces of scree.
              const vec3 across=vec3(.893,0.,-.45);
              const vec3 along=vec3(.45,0.,.893);
              const vec3 plane=vec3(.358,1.,.197);
              vec2 h=vec2(dot(across,P),dot(along,P));
              float dip=dot(plane,P);
              vec4 bed=texture(uFields,vec2(h.y*.053+h.x*.023,P.y*.047+h.x*.031));
              float slip=smoothstep(.472,.548,bed.a+.172*(bed.r-.5));
              float level=dip+.638*(bed.g-.5)+.284*slip;
              vec3 axis=vec3(dot(across,n),n.y,dot(along,n));
              vec3 tr=axis*axis*(.35+.65*abs(axis));
              tr/=max(.001,tr.x+tr.y+tr.z);
              vec3 p=vec3(.134*h.x,.254*dip,.119*h.y)+.018*(bed.bgr-.5);
              vec4 a=texture(uSlate,p.zy);
              vec4 b=texture(uSlate,p.xz+vec2(.341,.238));
              vec4 c=texture(uSlate,p.xy+vec2(.193,.693));
              vec4 t=a*tr.x+b*tr.y+c*tr.z;

              // Silty laminae weather much faster than the blue-grey quartzite.
              // Elongate their grain along strike. Runoff instead follows gravity.
              vec4 fine=texture(uSchist,vec2(.459*h.x+.74*h.y,dip*1.873)+.081*(bed.ba-.5));
              vec4 seam=texture(uFields,vec2(.173*h.y+.067*h.x,.031*P.y)+vec2(.038,.106)*(bed.rg-.5));
              float channel=smoothstep(.489,.719,.69*seam.r+.231*seam.a+.079*fine.a);
              float joint=1.-smoothstep(.153,.416,t.b+.084*(fine.a-.5));
              float basin=foot.x+.177*(t.a-.53)+.251*(fine.b-.57)+.194*(seam.b-.53);
              float growth=(1.-smoothstep(.047,.42+.161*uForest,basin))*foot.w;
              float dampFoot=(1.-smoothstep(.02,.211,basin))*foot.w;

              // A filtered comparison on a long steep face can hit the same face
              // one texel uphill. Bound the filter footprint in metres along n for
              // the 110 x 66 m orthographic shadow map. Retain tight soil contacts.
              vec2 slopeXY=(mat3(uLightVP)*n).xy*vec2(55.,33.);
              vec2 texel=slopeXY*(vec2(110.,105.6)*uShadePixel);
              float span=max(abs(dot(texel,vec2(.749,.36))),abs(dot(texel,vec2(-.36,.749))));
              span+=.939*(abs(texel.x)+abs(texel.y));
              float bias=clamp(span-.033-.034*shade,0.,.062)*(1.-.681*dampFoot-.16*growth);
              float sh=surfaceLight(P+n*bias,n);

              // Calcite tends to fill one side of the joint, leaving a dark recessed
              // lip opposite it. Use the projected footprint of the bed to filter both
              // edges before the hairline fractures shrink below a pixel.
              float width=min(.26,.65*fwidth(level)+.003);
              vec2 band=fract(level*vec2(1.317,4.217)+vec2(.17,.61)+
                              vec2(.234*bed.r+.051*t.a,.357*seam.g+.093*fine.a))-.5;
              float bedDetail=1.-smoothstep(.034,.144,width);
              float bands=bedDetail*smoothstep(.323,.618,bed.r+.12*(fine.a-.5));
              float split=bands*(1.-smoothstep(.006,.057+width,abs(band.x+.035)));
              float quartz=bands*(1.-smoothstep(.0,.032+width,abs(band.x-.021)));
              float lamina=(1.-smoothstep(.009,.051,width))*(1.-smoothstep(.0,.112+width,abs(band.y)));
              lamina*=smoothstep(.387,.619,.526*bed.b+.474*seam.b);
              // Cross joints split selected beds into angular plates. The edge
              // above a flaked plate catches the sun, its recessed seam stays wet.
              const vec3 cleave=vec3(.606,-.278,.719);
              float fault=dot(P,cleave)*.777+.436*bed.r-.327*bed.g+.103*slip+.071*t.a;
              float footprint=.003+min(.138,.583*fwidth(fault));
              float edge=fract(fault)-.5;
              float recess=smoothstep(.392,.628,.556*seam.r+.253*bed.a+.191*t.a)*(1.-smoothstep(.032,.122,footprint));
              float notch=recess*(1.-smoothstep(.001,.024+footprint,abs(edge+.014)));
              float flank=recess*(1.-smoothstep(.027,.164+footprint,abs(edge-.073)));
              float shelf=bedDetail*(1.-smoothstep(.084,.267,abs(band.x-.14)))*smoothstep(.348,.633,bed.b+.264*(seam.g-.5));
              float slab=smoothstep(.379,.583,.412*bed.a+.335*seam.g+.253*t.a+.134*shelf-.101*flank);
              float jointWet=sat(.66*joint+.76*split+.61*notch+.42*(1.-vMode.y));
              float wet=sat(uDamp*(.274+.436*channel+.236*jointWet+.219*dampFoot)+.51*coord.x);

              // Bluish fresh cleavages, rusty inclusions and pale carbonate shelves.
              // Break up the fine dark cracks, exposing some broad quiet slabs.
              float carbonate=sat(.47+1.714*(bed.b-.5)+.548*(t.a-.5)+.383*(fine.a-.5));
              float stain=smoothstep(.531,.769,.72*bed.g+.28*seam.b+.146*channel);
              float bleach=sat(.534*n.y+.716*shade)*sh*(1.-wet)*(.439+.561*bed.r);
              float rough=smoothstep(.232,.729,.593*bed.a+.407*seam.g);
              vec3 granite=mix(vec3(.242,.266,.291),vec3(.575,.544,.495),carbonate);
              granite=mix(granite,vec3(.179,.211,.242),slab*.412);
              granite=mix(granite,vec3(.473,.338,.24),stain*.477);
              granite=mix(granite,vec3(.319,.343,.332),coord.x*.652);
              granite*=max(.186,1.023+(.484+.452*rough)*(t.b-.558)+.649*(fine.b-.529)+.195*(seam.g-.5));
              granite*=max(.147,1.-.109*channel-.137*joint-.165*wet-.443*split-.217*lamina-.394*notch);
              granite+=vec3(.216,.219,.205)*(quartz*(.546+.876*fine.b)+.573*bleach+.274*flank);

              // Dark olive moss spreads out from sheltered seams, ledges and banks.
              // Sparse lichens survive higher up the dry, exposed face.
              float heel=1.-smoothstep(.196,.653,vMode.w);
              float ledge=.389*n.y+.311*(t.a-.5)+.306*(bed.r-.5)+.352*(fine.a-.5);
              ledge+=.123*uForest+.143*channel+.111*heel+.168*jointWet+.219*growth-.129*bleach;
              // Cool wall fissures trap a few moist cushions of moss, broken
              // into individual patches by the grit on their margins.
              float pockets=notch*smoothstep(.351,.599,bed.b+.291*(fine.a-.5));
              float shelter=.57*(1.-smoothstep(.271,.791,vMode.y))+.381*jointWet+.307*pockets+.153*channel;
              float colonies=smoothstep(.341,.596,shelter+.46*(fine.a-.5)+.37*(t.a-.5)+.123*(1.-sh));
              float mask=max(smoothstep(.329,.596,ledge),.894*colonies)*(1.-.799*alpine);
              float lichen=smoothstep(.559,.704,.41*seam.g+.427*fine.a+.163*bed.b+.082*joint);
              vec3 moss=mix(vec3(.112,.129,.054),vec3(.289,.346,.109),sat(.67*fine.a+.33*bed.r));
              moss=mix(moss,vec3(.153,.177,.084),colonies*.594);
              moss*=1.+.794*(fine.b-.529)+.416*(seam.b-.5)-.147*wet;
              vec3 col=mix(granite,moss,.918*mask+.266*lichen*(1.-mask));
              float living=uForest*.535+.285*mask+.172*uDamp+.096*(1.-alpine);
              vec3 shale=mossAndGravel(vec3(.172,.156,.121),vec3(.328,.302,.273),P,fine.b,bed.b,
                                       .571+.43*(t.a-.5),living);
              col=mix(col,shale,growth*(.52+.457*foot.z)*(1.-.7*alpine));
              vec3 splinters;
              float dist=length(P-uEye);
              vec4 mica=bedGrains(P,n,view,(bed.ba-.5)*.19,dist,1.,splinters);
              // Exposed clefts take a polished edge, while mineral fragments
              // collected in the shadows of the face retain softer, damp highlights.
              float flakes=(1.-smoothstep(8.,22.,dist))*(.236+.503*growth+.129*mask);
              float fissure=1.-smoothstep(.096,.311,mica.b+.155*seam.r);
              float exposed=mica.b-.51-.112*fissure+.19*(mica.a-.57);
              col*=1.+flakes*(exposed*1.347);
              float strand=mask*smoothstep(.57,.846,seam.a+.416*exposed);
              col=mix(col,col*vec3(1.35,1.47,.847),strand*.693);
              float snow=snowField(P,n,alpine,t.b,.054,.691*fine.a+.309*seam.g);
              col=mix(col*(1.-.263*snow),firn(fine.b,sh),snow);

              // Project the layered normal map onto the local tangent plane. This
              // retains the broad silhouette without cutting hard facets into the light.
              vec3 slopes=across*((b.r-.5)*tr.y+(c.r-.5)*tr.z)+
                          along*((a.r-.5)*tr.x+(b.g-.5)*tr.y)+plane*((a.g-.5)*tr.x+(c.g-.5)*tr.z);
              slopes*=(.496+.36*rough)*(1.-.224*slab);
              slopes+=cleave*(.193*flank-.299*notch)+plane*(.127*shelf-.091*slab);
              slopes+=vec3(.744,0.,.451)*((fine.r-.5)*.409)+
                      plane*((fine.g-.5)*.638+.237*quartz-.291*split-.139*lamina);
              slopes+=splinters*flakes*1.172;
              slopes-=n*dot(n,slopes);
              n=safeNorm(n+slopes*(1.042-.841*snow));
              float diff=sat(dot(n,uLightDir))*smoothstep(-.216,.056,shade);
              float spec=pow(sat(dot(n,safeNorm(uLightDir+view))),32.);
              float occlusion=mix(sat(.131+.95*vMode.y),.951,snow*.391);
              occlusion*=1.-dampFoot*(.171+.163*foot.y)-.086*growth;
              col*=1.-coord.x*(.129+.164*(1.-smoothstep(.108,.873,vMode.w)));
              col*=(ambientLight(n,P)+uSunColor*(diff+.073)*sh)*occlusion;
              float sheen=pow(1.-sat(dot(view,n)),3.)*.081+.032;
              float lobe=sq(sq(sq(spec)));
              col+=uSunColor*(.51+.693*uRainCloud)*sh*lobe*wet*(1.-.747*mask);
              col+=uSunColor*(spec*sh*wet*(.127+.164*channel+.394*coord.x)*(1.-.691*mask)*(1.-.844*snow));
              col+=uAmbient*sheen*wet*(.579+.74*sh)*(.68+.911*coord.x)*(.75+.4*n.y);
              fragColor=vec4(aerial(col*Vcolor*vMode.z,P),1.);
            }
            """;

    /** Instanced depth-only program for the shadow pass. */
    public static final String DEPTH_VERTEX = """
            #version 300 es
            layout(location=0) in vec3 aPos;
            layout(location=4) in mat4 iMatrix;
            uniform mat4 uLightVP;
            void main(){
              gl_Position=uLightVP*iMatrix*vec4(aPos,1.);
            }
            """;

    public static final String DEPTH_FRAGMENT = """
            #version 300 es
            precision highp float;
            void main(){}
            """;
}
