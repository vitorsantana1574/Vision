package com.nightcapture.lab;

/**
 * GLSL ES 3.00 programs of the night pipeline, written for the Redmi 15C's
 * Mali-G52 MC2: half precision (mediump) arithmetic, few texture reads, no
 * exp() per tap. The camera frame is kept as 8-bit gamma ("cur", exactly what
 * the camera delivers); the temporal history is linear light in RGBA16F so
 * averaging dark frames keeps precision. Gamma is approximated as 2.0.
 *
 * Passes per camera frame:
 *  1. INPUT    camera OES texture -> cur (RGBA8, gamma)
 *  2. ANALYSIS cur -> small luma image read back by the CPU (FrameAnalyzer)
 *  3. TEMPORAL cur + aligned history -> new history (motion-adaptive average)
 *  4. FINISH   history -> light edge-aware denoise, chroma cleanup, gain,
 *              highlight roll-off, back to gamma ("final", 8 bit)
 *  5. OUTPUT   final (or cur, for the A/B comparison) -> screen and encoder
 */
final class NightShaders {
    private NightShaders() { }

    static final String VERTEX =
            "#version 300 es\n" +
            "in vec4 aPos; in vec4 aTex;\n" +
            "uniform mat4 uTexMatrix; uniform vec2 uPosScale;\n" +
            "out highp vec2 vUv;\n" +
            "void main(){ gl_Position=vec4(aPos.xy*uPosScale,0.0,1.0); vUv=(uTexMatrix*aTex).xy; }\n";

    static final String INPUT =
            "#version 300 es\n" +
            "#extension GL_OES_EGL_image_external_essl3 : require\n" +
            "precision mediump float;\n" +
            "uniform samplerExternalOES uTex; in highp vec2 vUv; out vec4 o;\n" +
            "void main(){ o=vec4(texture(uTex,vUv).rgb,1.0); }\n";

    /** 8x8 box average in linear light; output gamma luma, G carries an 8x boost for dark precision. */
    static final String ANALYSIS =
            "#version 300 es\n" +
            "precision highp float;\n" +
            "uniform sampler2D uTex; uniform vec2 uTexel; in highp vec2 vUv; out vec4 o;\n" +
            "void main(){\n" +
            "  float s=0.0;\n" +
            "  for(int j=-3;j<=3;j+=2) for(int i=-3;i<=3;i+=2){\n" +
            "    vec3 c=texture(uTex,vUv+uTexel*vec2(float(i),float(j))).rgb;\n" +
            "    s+=dot(c*c,vec3(0.299,0.587,0.114));\n" +
            "  }\n" +
            "  float g=sqrt(s/16.0);\n" +
            "  o=vec4(g,clamp(g*8.0,0.0,1.0),0.0,1.0);\n" +
            "}\n";

    static final String TEMPORAL =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "uniform sampler2D uCur; uniform sampler2D uHist;\n" +
            "uniform highp vec2 uShift; uniform highp vec2 uTexel;\n" +
            "uniform float uAlphaMin; uniform float uNoiseK; uniform float uReset; uniform float uCountScale;\n" +
            "in highp vec2 vUv; out vec4 o;\n" +
            "const vec3 W=vec3(0.299,0.587,0.114);\n" +
            "void main(){\n" +
            "  vec3 g=texture(uCur,vUv).rgb; vec3 cur=g*g;\n" +
            "  highp vec2 hu=vUv+uShift;\n" +
            "  if(uReset>0.5||any(lessThan(hu,vec2(0.0)))||any(greaterThan(hu,vec2(1.0)))){ o=vec4(cur,0.0); return; }\n" +
            "  vec4 h=texture(uHist,hu);\n" +
            "  highp vec2 d=uTexel*0.5;\n" +
            "  // 3x3 smoothed copies (4 bilinear reads each) make the motion test robust to noise.\n" +
            "  vec3 a=texture(uCur,vUv-d).rgb, b=texture(uCur,vUv+d).rgb;\n" +
            "  vec3 c=texture(uCur,vUv+vec2(d.x,-d.y)).rgb, e=texture(uCur,vUv+vec2(-d.x,d.y)).rgb;\n" +
            "  vec3 sc=0.25*(a*a+b*b+c*c+e*e);\n" +
            "  vec3 sh=0.25*(texture(uHist,hu-d).rgb+texture(uHist,hu+d).rgb\n" +
            "              +texture(uHist,hu+vec2(d.x,-d.y)).rgb+texture(uHist,hu+vec2(-d.x,d.y)).rgb);\n" +
            "  float lc=dot(sc,W), lh=dot(sh,W);\n" +
            "  float sigma=uNoiseK*sqrt(max(lc,1e-4))+0.0015;\n" +
            "  float m1=smoothstep(2.0*sigma,5.0*sigma,abs(lc-lh));\n" +
            "  float m2=smoothstep(3.0*sigma,7.0*sigma,length((sc-lc)-(sh-lh)));\n" +
            "  // Unsmoothed test catches thin objects (cables, edges) that smoothing would hide.\n" +
            "  float m3=smoothstep(5.0*sigma,10.0*sigma,abs(dot(cur,W)-dot(h.rgb,W)));\n" +
            "  float motion=max(max(m1,m2),m3);\n" +
            "  float n=h.a/uCountScale;\n" +
            "  float alpha=mix(max(1.0/(n+1.0),uAlphaMin),1.0,motion);\n" +
            "  float nn=min(mix(n+1.0,0.0,motion),30.0);\n" +
            "  o=vec4(mix(h.rgb,cur,alpha),nn*uCountScale);\n" +
            "}\n";

    static final String FINISH =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "uniform sampler2D uTex; uniform highp vec2 uTexel;\n" +
            "uniform float uGain; uniform float uBlack; uniform float uSpatial; uniform float uChroma;\n" +
            "uniform float uSat; uniform float uCountScale;\n" +
            "in highp vec2 vUv; out vec4 o;\n" +
            "const vec3 W=vec3(0.299,0.587,0.114);\n" +
            "void main(){\n" +
            "  vec4 c=texture(uTex,vUv);\n" +
            "  vec3 den=c.rgb;\n" +
            "  float L=dot(den,W);\n" +
            "  vec3 chroma=den-L;\n" +
            "  if(uSpatial>0.0){\n" +
            "    // Pixels with little temporal history (moving areas) get more spatial denoise.\n" +
            "    float n=c.a/uCountScale;\n" +
            "    float s=uSpatial*(1.0-0.6*clamp(n/8.0,0.0,1.0))*(0.06*sqrt(max(L,1e-4))+0.002);\n" +
            "    float inv=1.0/max(s*s,1e-7);\n" +
            "    highp vec2 e=uTexel*1.5;\n" +
            "    vec3 p0=texture(uTex,vUv+vec2(e.x,0.0)).rgb, p1=texture(uTex,vUv-vec2(e.x,0.0)).rgb;\n" +
            "    vec3 p2=texture(uTex,vUv+vec2(0.0,e.y)).rgb, p3=texture(uTex,vUv-vec2(0.0,e.y)).rgb;\n" +
            "    float d0=dot(p0,W)-L, d1=dot(p1,W)-L, d2=dot(p2,W)-L, d3=dot(p3,W)-L;\n" +
            "    float w0=1.0/(1.0+d0*d0*inv), w1=1.0/(1.0+d1*d1*inv), w2=1.0/(1.0+d2*d2*inv), w3=1.0/(1.0+d3*d3*inv);\n" +
            "    vec3 sum=den+p0*w0+p1*w1+p2*w2+p3*w3;\n" +
            "    den=sum/(1.0+w0+w1+w2+w3);\n" +
            "    L=dot(den,W);\n" +
            "    // Colour noise is the ugliest part in the dark: average chroma over a wider area.\n" +
            "    vec3 wide=0.25*(p0+p1+p2+p3);\n" +
            "    chroma=mix(den-L,wide-dot(wide,W),uChroma);\n" +
            "  }\n" +
            "  vec3 lin=max(vec3(L)+chroma,0.0);\n" +
            "  lin=max(lin*uGain-uBlack,0.0)/(1.0-uBlack);\n" +
            "  vec3 over=max(lin-0.6,0.0);\n" +
            "  lin=min(lin,0.6)+0.4*(1.0-exp(-over*2.5));\n" +
            "  float Y=dot(lin,W);\n" +
            "  lin=max(mix(vec3(Y),lin,uSat),0.0);\n" +
            "  o=vec4(sqrt(lin),1.0);\n" +
            "}\n";

    /** Final blit; uLinear=1 converts a linear texture back to gamma. */
    static final String OUTPUT =
            "#version 300 es\n" +
            "precision mediump float;\n" +
            "uniform sampler2D uTex; uniform float uLinear; in highp vec2 vUv; out vec4 o;\n" +
            "void main(){ vec3 c=texture(uTex,vUv).rgb; if(uLinear>0.5) c=sqrt(max(c,0.0)); o=vec4(c,1.0); }\n";
}
