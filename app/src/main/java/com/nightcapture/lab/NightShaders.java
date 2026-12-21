package com.nightcapture.lab;

/**
 * GLSL ES 3.00 programs of the night pipeline. All intermediate images are
 * stored in linear light (camera gamma approximated as 2.0) in half-float
 * textures, so averaging many dark frames keeps precision.
 *
 * Passes per camera frame:
 *  1. INPUT    camera OES texture -> linear RGB ("cur")
 *  2. ANALYSIS cur -> small luma image read back by the CPU (FrameAnalyzer)
 *  3. TEMPORAL cur + aligned history -> new history (motion-adaptive average)
 *  4. FINISH   history -> edge-aware spatial denoise, chroma cleanup, gain,
 *              highlight roll-off, back to gamma ("final", 8 bit)
 *  5. OUTPUT   final (or cur, for the A/B comparison) -> screen and encoder
 */
final class NightShaders {
    private NightShaders() { }

    static final String VERTEX =
            "#version 300 es\n" +
            "in vec4 aPos; in vec4 aTex;\n" +
            "uniform mat4 uTexMatrix; uniform vec2 uPosScale;\n" +
            "out vec2 vUv;\n" +
            "void main(){ gl_Position=vec4(aPos.xy*uPosScale,0.0,1.0); vUv=(uTexMatrix*aTex).xy; }\n";

    static final String INPUT =
            "#version 300 es\n" +
            "#extension GL_OES_EGL_image_external_essl3 : require\n" +
            "precision highp float;\n" +
            "uniform samplerExternalOES uTex; in vec2 vUv; out vec4 o;\n" +
            "void main(){ vec3 c=texture(uTex,vUv).rgb; o=vec4(c*c,1.0); }\n";

    /** Box-filtered luma, gamma encoded; G carries an 8x boost for precision in the dark. */
    static final String ANALYSIS =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "uniform sampler2D uTex; uniform vec2 uTexel; in vec2 vUv; out vec4 o;\n" +
            "void main(){\n" +
            "  vec3 s=vec3(0.0);\n" +
            "  for(int y=-1;y<=1;y+=2) for(int x=-1;x<=1;x+=2)\n" +
            "    for(int j=0;j<2;j++) for(int i=0;i<2;i++)\n" +
            "      s+=texture(uTex,vUv+uTexel*vec2(float(x)*(1.0+2.0*float(i)),float(y)*(1.0+2.0*float(j)))).rgb;\n" +
            "  float l=dot(s/16.0,vec3(0.299,0.587,0.114));\n" +
            "  float g=sqrt(max(l,0.0));\n" +
            "  o=vec4(g,clamp(g*8.0,0.0,1.0),0.0,1.0);\n" +
            "}\n";

    static final String TEMPORAL =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "uniform sampler2D uCur; uniform sampler2D uHist;\n" +
            "uniform vec2 uShift; uniform vec2 uTexel;\n" +
            "uniform float uAlphaMin; uniform float uNoiseK; uniform float uReset; uniform float uCountScale;\n" +
            "in vec2 vUv; out vec4 o;\n" +
            "float lum(vec3 c){return dot(c,vec3(0.299,0.587,0.114));}\n" +
            "vec3 smooth3(sampler2D t,vec2 uv){ vec2 d=uTexel*0.5;\n" +
            "  return 0.25*(texture(t,uv+vec2(-d.x,-d.y)).rgb+texture(t,uv+vec2(d.x,-d.y)).rgb\n" +
            "             +texture(t,uv+vec2(-d.x,d.y)).rgb+texture(t,uv+d).rgb); }\n" +
            "void main(){\n" +
            "  vec3 cur=texture(uCur,vUv).rgb;\n" +
            "  vec2 hu=vUv+uShift;\n" +
            "  bool inside=all(greaterThanEqual(hu,vec2(0.0)))&&all(lessThanEqual(hu,vec2(1.0)));\n" +
            "  vec4 h=texture(uHist,hu);\n" +
            "  float n=h.a/uCountScale;\n" +
            "  if(!inside||uReset>0.5){ o=vec4(cur,0.0); return; }\n" +
            "  vec3 sc=smooth3(uCur,vUv); vec3 sh=smooth3(uHist,hu);\n" +
            "  float lc=lum(sc);\n" +
            "  float sigma=uNoiseK*sqrt(max(lc,1e-5))+0.0015;\n" +
            "  float diff=abs(lc-lum(sh));\n" +
            "  float cdiff=length((sc-lc)-(sh-lum(sh)));\n" +
            "  float motion=max(smoothstep(2.0*sigma,5.0*sigma,diff),smoothstep(3.0*sigma,7.0*sigma,cdiff));\n" +
            "  float a=max(1.0/(n+1.0),uAlphaMin);\n" +
            "  a=mix(a,1.0,motion);\n" +
            "  float nn=min(mix(n+1.0,0.0,motion),30.0);\n" +
            "  o=vec4(mix(h.rgb,cur,a),nn*uCountScale);\n" +
            "}\n";

    static final String FINISH =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "uniform sampler2D uTex; uniform vec2 uTexel;\n" +
            "uniform float uGain; uniform float uBlack; uniform float uSpatial; uniform float uChroma;\n" +
            "uniform float uSat; uniform float uCountScale;\n" +
            "in vec2 vUv; out vec4 o;\n" +
            "float lum(vec3 c){return dot(c,vec3(0.299,0.587,0.114));}\n" +
            "void main(){\n" +
            "  vec4 c=texture(uTex,vUv);\n" +
            "  float n=c.a/uCountScale;\n" +
            "  float lc=lum(c.rgb);\n" +
            "  // Pixels with little temporal history (moving areas) get more spatial denoise.\n" +
            "  float strength=uSpatial*(1.0-0.6*clamp(n/8.0,0.0,1.0));\n" +
            "  float sig=max(strength*(0.06*sqrt(max(lc,1e-5))+0.002),1e-5);\n" +
            "  vec3 sum=c.rgb; float ws=1.0;\n" +
            "  for(int y=-1;y<=1;y++) for(int x=-1;x<=1;x++){\n" +
            "    if(x==0&&y==0) continue;\n" +
            "    vec3 s=texture(uTex,vUv+uTexel*vec2(float(x),float(y))*1.5).rgb;\n" +
            "    float d=lum(s)-lc; float w=exp(-d*d/(2.0*sig*sig));\n" +
            "    sum+=s*w; ws+=w;\n" +
            "  }\n" +
            "  vec3 den=sum/ws;\n" +
            "  float L=lum(den);\n" +
            "  vec3 wide=vec3(0.0); vec2 e=uTexel*3.0;\n" +
            "  wide+=texture(uTex,vUv+vec2(-e.x,-e.y)).rgb; wide+=texture(uTex,vUv+vec2(e.x,-e.y)).rgb;\n" +
            "  wide+=texture(uTex,vUv+vec2(-e.x,e.y)).rgb;  wide+=texture(uTex,vUv+e).rgb;\n" +
            "  wide=(wide+den*2.0)/6.0;\n" +
            "  vec3 chroma=mix(den-L,wide-lum(wide),uChroma);\n" +
            "  vec3 lin=max(vec3(L)+chroma,0.0);\n" +
            "  lin=max(lin*uGain-uBlack,0.0)/(1.0-uBlack);\n" +
            "  // Highlight roll-off: identity below 0.6, smooth shoulder above.\n" +
            "  vec3 over=max(lin-0.6,0.0);\n" +
            "  lin=min(lin,0.6)+0.4*(1.0-exp(-over/0.4));\n" +
            "  float Y=lum(lin);\n" +
            "  lin=max(mix(vec3(Y),lin,uSat),0.0);\n" +
            "  o=vec4(sqrt(lin),1.0);\n" +
            "}\n";

    /** Final blit; uLinear=1 converts a linear texture (A/B "original" view) back to gamma. */
    static final String OUTPUT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "uniform sampler2D uTex; uniform float uLinear; in vec2 vUv; out vec4 o;\n" +
            "void main(){ vec3 c=texture(uTex,vUv).rgb; if(uLinear>0.5) c=sqrt(max(c,0.0)); o=vec4(c,1.0); }\n";
}
