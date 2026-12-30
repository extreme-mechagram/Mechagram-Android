precision highp float;

// Mechagram's mark: glossy violet, or white where the screen's top itself is violet.
uniform float f_alpha;
uniform mat4 world;
uniform float white;

varying vec3 vNormal;
varying vec2 vUV;
vec3 lin(vec3 c){return c*c;}
float box(vec3 r,vec3 d,vec3 u,vec2 s,float e){vec3 v=normalize(cross(u,d));vec3 w=cross(d,v);float k=dot(r,d);vec2 q=abs(vec2(dot(r,v),dot(r,w))/max(k,.05))-s;return step(.05,k)*(1.-smoothstep(-e,e,q.x))*(1.-smoothstep(-e,e,q.y));}
void main(){
 vec3 n=normalize(vec3(world*vec4(vNormal,0.))),v=vec3(0,0,1),r=reflect(-v,n);float nv=max(dot(n,v),0.);
 float g=clamp(.5-.651*(vUV.x-.5)+.249*(.5-vUV.y),0.,1.);
 vec3 a=mix(lin(vec3(.36,.05,.97)),lin(vec3(.66,.33,1.)),g);
 vec3 lav=lin(mix(vec3(.88,.82,1.),vec3(1.0,.985,1.),white));
 a=mix(a,lav,white);
 float l=dot(n,normalize(vec3(-.45,.75,.6)));
 float d=.26+1.02*max(l*.75+.25,0.);
 d*=mix(1.,.72+.28*n.y,.8);
 vec3 c=a*d*mix(vec3(.93,.86,1.05),vec3(1.),max(l,0.));
 c+=mix(a,vec3(.35,.18,1.),.5)*.75*pow(max(dot(n,normalize(vec3(.75,-.6,.2))),0.),2.);
 float f=.075+.8*pow(1.-nv,4.);
 float e=.10+.18*smoothstep(-.4,.9,r.y);
 e+=2.6*box(r,normalize(vec3(-.55,.70,.55)),vec3(0,1,0),vec2(.42,.20),.10);
 e+=1.1*box(r,normalize(vec3(.95,.15,.25)),vec3(0,1,0),vec2(.14,.7),.12);
 c+=vec3(.93,.88,1.)*e*f*1.;
 c+=vec3(.95,.92,1.)*.30*box(r,normalize(vec3(-.55,.70,.55)),vec3(0,1,0),vec2(.42,.20),.10);
 c=c/(1.+max(c-.8,0.)*.6);
 gl_FragColor=vec4(sqrt(clamp(c,0.,1.)),1.)*f_alpha;}

