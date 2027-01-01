// L'auto in 3D: disegna il modello di car3d.js con WebGL, senza librerie. Si ruota con un dito, si ingrandisce con due.
// Nel modello x va dal muso alla coda, y verso la destra dell'auto, z in alto.
var AUTO3D = (function(){
  var VS = 'attribute vec3 p;attribute vec3 n;attribute float m;uniform mat4 V,N;uniform float K;varying vec3 w,q,o;varying float t;void main(){vec3 a=p/5000.;a.z-=K;o=a;vec4 b=N*vec4(a,1.);w=b.xyz;q=mat3(N)*n;t=m;gl_Position=V*b;}';
  // Uno studio fotografico finto: soffitto chiaro con due pannelli luminosi, orizzonte sfumato e pavimento scuro, riflessi nella vernice e nei vetri.
  var FS = 'precision highp float;varying vec3 w,q,o;varying float t;uniform vec3 E,C,B;uniform float G,K,L;' +
    'vec3 studio(vec3 r){float u=r.z;vec3 c=mix(vec3(.30,.32,.36),vec3(.74,.78,.84),smoothstep(-.05,.75,u));c=mix(vec3(.16,.165,.175),c,smoothstep(-.25,.05,u));' +
    'float s=smoothstep(.50,.58,u)*(1.-smoothstep(.80,.88,u));float e=smoothstep(.20,.34,abs(r.y));c+=vec3(1.15)*s*e*(1.-smoothstep(.75,.95,abs(r.x)));' +
    'c+=vec3(.32)*smoothstep(.06,.22,u)*(1.-smoothstep(.24,.42,u))*smoothstep(.45,.9,abs(r.y));return c;}' +
    'void main(){vec3 n=normalize(q),v=normalize(E-w);if(dot(n,v)<0.&&G>.5)n=-n;vec3 r=reflect(-v,n);float f=pow(1.-max(dot(n,v),0.),5.);' +
    'if(K>0.&&o.z<1.03+.036*(o.x-1.5))discard;' +
    'vec3 l=normalize(vec3(-.35,.45,.9)),l2=normalize(vec3(.5,-.7,.5));float d=max(dot(n,l),0.)*.62+max(dot(n,l2),0.)*.28,a=.34+.22*n.z,h=pow(max(dot(r,l),0.),60.);' +
    'float ao=mix(.42,1.,smoothstep(.05,.55,w.z));vec3 c;float A=1.;vec3 s=studio(r);' +
    'if(t<.5){c=C*(.70+.13*n.z+d*.17)+s*(.075+.75*f)*mix(1.,2.,1.-max(C.r,max(C.g,C.b)))+h*.22;c*=mix(.80,1.,smoothstep(.12,.55,w.z));}' +
    'else if(t<1.5){c=vec3(.03,.038,.042)+s*(.12+.8*f);A=clamp(.62+f*.4+h,0.,1.);}' +
    'else if(t<2.5){c=vec3(.018)+s*(.05+.6*f);}' +
    'else if(t<3.5){c=vec3(.11,.116,.128)*(a+d)*ao+s*.05;}' +
    'else if(t<4.5){c=vec3(.10)*(a+d)+s*.80;}' +
    'else if(t<5.5){c=vec3(.045)*(a+d)*1.3+s*.012;}' +
    'else if(t<6.5){c=vec3(.02,.022,.026)+s*(.10+.6*f)+h*.6+vec3(.50,.52,.56)*L*(1.-smoothstep(0.,.16,min(length(o-vec3(.199,sign(o.y)*.587,.79)),length(o-vec3(.302,sign(o.y)*.718,.798)))));}' +
    'else if(t<7.5){c=vec3(.24,.012,.02)*(a+d*.8)+vec3(.04,.0,.0)+s*(.08+.6*f);}' +
    'else if(t<8.5){c=vec3(.17,.175,.19)*(a+d*.8)*mix(.55,1.,smoothstep(.3,1.1,w.z));}' +
    'else if(t<9.5){vec2 g=vec2(o.y/.030,o.z/.017);g.x+=.5*mod(floor(g.y),2.);vec2 h2=abs(fract(g)-.5);float m=smoothstep(.36,.44,max(h2.x*.9+h2.y*.45,h2.y));c=mix(vec3(.008),vec3(.075)+s*.05,m);}' +
    'else if(t<10.5){c=vec3(.66,.67,.69)*(.52+.45*a+.6*d)+s*.34+h*.3;}' +
    'else if(t>17.5){if(G>.5&&!gl_FrontFacing)discard;c=s*(.05+.75*f)+h*.5;A=clamp(max(c.r,max(c.g,c.b)),.02,1.);c/=A;}else if(t>16.5){c=vec3(.80,.81,.82)*(.6+.4*a+.35*d)+s*.10;}else if(t>15.5){c=vec3(.012,.19,.52)*(.6+.5*a+.5*d)+s*.10;}else if(t>14.5){c=vec3(.045,.010,.014)+s*(.09+.6*f);}else if(t>13.5){c=vec3(.50,.02,.028)*(a+d)+vec3(.09+.95*L,.07*L,.05*L)+s*(.08+.5*f);}else if(t>12.5){c=vec3(.02)+C*.34;}else if(t>11.5){c=mix(vec3(.50,.52,.55)*(.55+.5*a+.4*d)+s*.12,vec3(1.3,1.34,1.4),L);}else {c=vec3(.10,.105,.115)*(a+d)+s*.09;}' +
    'c=c/(1.+.12*c);gl_FragColor=vec4(pow(max(c,0.),vec3(.88))*A,A);}';
  // Il pavimento: solo l'ombra morbida sotto l'auto, sopra lo sfondo della pagina.
  var FV = 'attribute vec2 p;uniform mat4 V;varying vec2 u;void main(){u=p;gl_Position=V*vec4(p,0.,1.);}';
  var FF = 'precision mediump float;varying vec2 u;uniform float S,L;void main(){vec2 d=abs(u-vec2(2.18,0.))-vec2(1.95,.72);float e=length(max(d,0.))+min(max(d.x,d.y),0.);float a=1.-smoothstep(-.30,.62,e);vec2 g=(u-vec2(-.95,0.))/vec2(1.9,1.25);float q=L*.34*pow(max(0.,1.-dot(g,g)),1.5)*(1.-a*a);gl_FragColor=vec4(vec3(1.,.97,.90)*q,max(q,a*a*S));}';
  // L'alone di fari e luci posteriori, solo quando sono accesi.
  var GV = 'attribute vec4 p;uniform mat4 V;uniform vec3 E;uniform float Z;varying vec4 k;void main(){vec3 d=E-p.xyz;float l=length(d),s=p.w>0.?1.:-1.;float a=smoothstep(.05,.8,dot(d/l,normalize(vec3(-s,.45*sign(p.y),0.))));k=vec4(p.w>0.?vec3(1.,.98,.94):vec3(1.,.10,.07),a);gl_Position=V*vec4(p.xyz+d/l*.16,1.);gl_PointSize=min(Z*abs(p.w)/l,250.);}';
  var GF = 'precision mediump float;varying vec4 k;uniform float L;void main(){float r=length(gl_PointCoord-.5)*2.,a=pow(max(0.,1.-r),2.6)*k.a*L*.9;gl_FragColor=vec4(k.rgb*a,a);}';
  var HINGE = {door_fr: [1.39, .86, 0, 'z', 1, 58], door_fl: [1.39, -.86, 0, 'z', -1, 58], door_rr: [2.44, .86, 0, 'z', 1, 60], door_rl: [2.44, -.86, 0, 'z', -1, 60],
    bonnet: [1.21, 0, 1.03, 'y', -1, 46], boot: [3.72, 0, 1.40, 'y', 1, 74]};
  function mul(a, b){ var o = new Float32Array(16), i, j, k; for (i = 0; i < 4; i++) for (j = 0; j < 4; j++) for (k = 0; k < 4; k++) o[j * 4 + i] += a[k * 4 + i] * b[j * 4 + k]; return o; }
  function turn(h, v){
    var a = h[4] * h[5] * v * Math.PI / 180, c = Math.cos(a), s = Math.sin(a), x = h[0], y = h[1], z = h[2];
    return new Float32Array(h[3] === 'z' ? [c, s, 0, 0, -s, c, 0, 0, 0, 0, 1, 0, x - c * x + s * y, y - s * x - c * y, 0, 1] : [c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, x - c * x + s * z, 0, z - s * x - c * z, 1]);
  }
  var ONE = new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1]);

  /** Prepara l'auto nel canvas (moved riceve da dove la si guarda, per lo sfondo); restituisce null se il telefono non ha WebGL. */
  function create(cv, data, moved){
    var opt = {antialias: true, alpha: true, premultipliedAlpha: true, powerPreference: 'low-power'}, gl = cv.getContext('webgl', opt) || cv.getContext('experimental-webgl', opt);
    if (!gl || !gl.getExtension('OES_element_index_uint')) return null;
    function prog(v, f, names){
      var p = gl.createProgram();
      [[gl.VERTEX_SHADER, v], [gl.FRAGMENT_SHADER, f]].forEach(function(s){ var h = gl.createShader(s[0]); gl.shaderSource(h, s[1]); gl.compileShader(h); gl.attachShader(p, h); });
      gl.linkProgram(p);
      return {p: p, names: names};
    }
    // I programmi si compilano da soli sulla scheda grafica: chiedere com'è andata fa aspettare, quindi lo si fa solo al primo disegno.
    function linked(o){
      if (!o.names) return;
      if (!gl.getProgramParameter(o.p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error(gl.getProgramInfoLog(o.p));
      o.names.forEach(function(n){ o[n] = gl.getUniformLocation(o.p, n); }); o.names = null;
    }
    var bin = atob(data.b), raw = new Uint8Array(bin.length), i;
    for (i = 0; i < raw.length; i++) raw[i] = bin.charCodeAt(i);
    var car, floor, glow, gp, vp, vn, ix, fl, state = {}, goal = {}, view = {yaw: 0, pitch: 0, dist: 0}, home = {yaw: -.72, pitch: .20, dist: 1}, spin = 0, paint = [.9, .9, .9], back = [0, 0, 0], shade = .5, frame = 0, sharp = 4, slow = 0, again = 0, dead = false, last = 0, to = null;
    view.yaw = home.yaw; view.pitch = home.pitch; view.dist = home.dist;
    function setup(){
      car = prog(VS, FS, ['V', 'N', 'E', 'C', 'G', 'K', 'L']); floor = prog(FV, FF, ['V', 'S', 'L']); glow = prog(GV, GF, ['V', 'E', 'Z', 'L']);
      function buf(kind, d){ var b = gl.createBuffer(); gl.bindBuffer(kind, b); gl.bufferData(kind, d, gl.STATIC_DRAW); return b; }
      vp = buf(gl.ARRAY_BUFFER, new Uint8Array(raw.buffer, 0, data.n * 6)); vn = buf(gl.ARRAY_BUFFER, new Uint8Array(raw.buffer, data.n * 6, data.n * 4));
      ix = buf(gl.ELEMENT_ARRAY_BUFFER, new Uint8Array(raw.buffer, data.n * 10, data.t * 12)); fl = buf(gl.ARRAY_BUFFER, new Float32Array([-3, -3, 6, -3, -3, 3, 6, 3]));
      var at = []; [1, -1].forEach(function(s){ at.push(.199, s * .587, .79, .62, .302, s * .718, .798, .62, 4.16, s * .745, 1.01, -.55); }); gp = buf(gl.ARRAY_BUFFER, new Float32Array(at));
    }
    setup();
    function camera(){
      var r = cv.width / cv.height, tall = Math.min(1, r / 1.5), d = 5.6 / tall * view.dist, cx = 2.16, cz = .62, cp = Math.cos(view.pitch), sp = Math.sin(view.pitch),
        e = [cx - Math.cos(view.yaw) * cp * d, -Math.sin(view.yaw) * cp * d, cz + sp * d], f = [(cx - e[0]) / d, -e[1] / d, (cz - e[2]) / d],
        s = [f[1], -f[0], 0], l = Math.sqrt(s[0] * s[0] + s[1] * s[1]) || 1; s = [s[0] / l, s[1] / l, 0];
      var u = [s[1] * f[2], -s[0] * f[2], s[0] * f[1] - s[1] * f[0]], t = 1 / Math.tan(.30), n = Math.max(.3, d - 4), z = d + 6;
      function dot(a){ return -(a[0] * e[0] + a[1] * e[1] + a[2] * e[2]); }
      return {e: e, d: d, m: mul(new Float32Array([t / r, 0, 0, 0, 0, t, 0, 0, 0, 0, -(z + n) / (z - n), -1, 0, 0, -2 * z * n / (z - n), 0]),
        new Float32Array([s[0], u[0], -f[0], 0, s[1], u[1], -f[1], 0, s[2], u[2], -f[2], 0, dot(s), dot(u), -dot(f), 1]))};
    }
    function draw(){
      linked(car); linked(floor); linked(glow);
      var c = camera();
      if (moved) moved(view.yaw, view.pitch, c.d);
      gl.viewport(0, 0, cv.width, cv.height); gl.clearColor(0, 0, 0, 0);
      // depthMask prima di clear: spento dal disegno precedente, le profondità vecchie resterebbero e la carrozzeria non si vedrebbe.
      gl.depthMask(true); gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT); gl.enable(gl.DEPTH_TEST); gl.disable(gl.BLEND);
      gl.useProgram(car.p); gl.uniformMatrix4fv(car.V, false, c.m); gl.uniform3fv(car.E, c.e); gl.uniform3fv(car.C, paint); gl.uniform1f(car.L, state.lights || 0);
      var a = ['p', 'n', 'm'].map(function(x){ var k = gl.getAttribLocation(car.p, x); gl.enableVertexAttribArray(k); return k; });
      gl.bindBuffer(gl.ARRAY_BUFFER, vp); gl.vertexAttribPointer(a[0], 3, gl.SHORT, false, 6, 0);
      gl.bindBuffer(gl.ARRAY_BUFFER, vn); gl.vertexAttribPointer(a[1], 3, gl.BYTE, true, 4, 0); gl.vertexAttribPointer(a[2], 1, gl.BYTE, false, 4, 3);
      gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, ix);
      function mat(k){ var h = HINGE[k.replace('window', 'door')]; return h && state[k.replace('window', 'door')] ? turn(h, state[k.replace('window', 'door')]) : ONE; }
      // Prima tutto il resto, poi i vetri (trasparenti), dal più lontano.
      var glass = [];
      data.nodes.forEach(function(n){
        var m = mat(n[0]), drop = /^window/.test(n[0]) ? (state[n[0]] || 0) * .42 : 0;
        if (n[3]) glass.push([n, m, drop]);
        if (n[2] > (n[3] || 0)){ gl.enable(gl.CULL_FACE); gl.uniform1f(car.G, 0); gl.uniform1f(car.K, 0); gl.uniformMatrix4fv(car.N, false, m); gl.drawElements(gl.TRIANGLES, (n[2] - (n[3] || 0)) * 3, gl.UNSIGNED_INT, (n[1] + (n[3] || 0)) * 12); }
      });
      a.forEach(function(k){ gl.disableVertexAttribArray(k); });
      gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.disable(gl.CULL_FACE); gl.depthMask(false);
      if (c.e[2] > 0){
        gl.useProgram(floor.p); gl.uniformMatrix4fv(floor.V, false, c.m); gl.uniform1f(floor.S, shade); gl.uniform1f(floor.L, state.lights || 0);
        var fp = gl.getAttribLocation(floor.p, 'p'); gl.enableVertexAttribArray(fp); gl.bindBuffer(gl.ARRAY_BUFFER, fl); gl.vertexAttribPointer(fp, 2, gl.FLOAT, false, 0, 0); gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4); gl.disableVertexAttribArray(fp);
      }
      gl.useProgram(car.p); a.forEach(function(k){ gl.enableVertexAttribArray(k); });
      gl.bindBuffer(gl.ARRAY_BUFFER, vp); gl.vertexAttribPointer(a[0], 3, gl.SHORT, false, 6, 0);
      gl.bindBuffer(gl.ARRAY_BUFFER, vn); gl.vertexAttribPointer(a[1], 3, gl.BYTE, true, 4, 0); gl.vertexAttribPointer(a[2], 1, gl.BYTE, false, 4, 3);
      gl.uniform1f(car.G, 1);
      [gl.FRONT, gl.BACK].forEach(function(side){ gl.enable(gl.CULL_FACE); gl.cullFace(side); glass.forEach(function(g){ gl.uniformMatrix4fv(car.N, false, g[1]); gl.uniform1f(car.K, g[2]); gl.drawElements(gl.TRIANGLES, g[0][3] * 3, gl.UNSIGNED_INT, g[0][1] * 12); }); });
      gl.cullFace(gl.BACK);
      a.forEach(function(k){ gl.disableVertexAttribArray(k); });
      if (state.lights){
        gl.useProgram(glow.p); gl.uniformMatrix4fv(glow.V, false, c.m); gl.uniform3fv(glow.E, c.e); gl.uniform1f(glow.L, state.lights); gl.uniform1f(glow.Z, cv.height / 2 / Math.tan(.30));
        var q = gl.getAttribLocation(glow.p, 'p'); gl.enableVertexAttribArray(q); gl.bindBuffer(gl.ARRAY_BUFFER, gp); gl.vertexAttribPointer(q, 4, gl.FLOAT, false, 0, 0); gl.drawArrays(gl.POINTS, 0, 6); gl.disableVertexAttribArray(q);
      }
    }
    function size(){
      var k = Math.min(window.devicePixelRatio || 1, sharp), w = Math.round(cv.clientWidth * k), h = Math.round(cv.clientHeight * k);
      if (w && h && (cv.width !== w || cv.height !== h)){ cv.width = w; cv.height = h; again = 1; }
    }
    // Vero se al centro, dove c'è la carrozzeria, l'immagine è piena.
    function full(){ var x = new Uint8Array(4); gl.readPixels(cv.width >> 1, cv.height >> 1, 1, 1, gl.RGBA, gl.UNSIGNED_BYTE, x); return x[3] > 250; }
    // Si ridisegna solo quando qualcosa si muove.
    function step(now){
      frame = 0;
      if (dead) return;
      var gap = last ? now - last : 16, dt = Math.min(.05, gap / 1000), more = false; last = now;
      // Tutti i punti dello schermo, finché il telefono ci sta dietro; se arranca si scende a una nitidezza più leggera.
      if (sharp > 2 && gap < 400){ slow = gap > 34 ? slow + 1 : Math.max(0, slow - 1); if (slow > 10){ sharp = Math.max(2, Math.min(sharp, window.devicePixelRatio || 1) - .75); slow = 0; } }
      Object.keys(goal).forEach(function(k){
        var s = state[k] || 0, d = goal[k] - s;
        if (Math.abs(d) < .002) state[k] = goal[k]; else { state[k] = s + d * (1 - Math.exp(-dt * 5)); more = true; }
      });
      if (to !== null && !held){ var w = to - view.yaw; if (Math.abs(w) < .004){ view.yaw = to; to = null; } else { view.yaw += w * (1 - Math.exp(-dt * 3.5)); more = true; } }
      if (Math.abs(spin) > .002 && !held){ view.yaw += spin * dt; spin *= Math.exp(-dt * 3.2); more = true; }
      size(); if (!gl.isContextLost() && cv.width) draw();
      if (again > 0){ again--; more = true; } else if (shown && (full() || now > limitAt)){ var f = shown; shown = null; f(); }
      if (more || shown) ask(); else last = 0;
    }
    function ask(){ if (!frame && !dead) frame = requestAnimationFrame(step); }
    // ---- Dita
    var shown = null, limitAt = 0, held = 0, was = null, tap = 0;
    function read(e){ var t = e.touches; return t.length > 1 ? {n: 2, x: (t[0].clientX + t[1].clientX) / 2, y: (t[0].clientY + t[1].clientY) / 2, d: Math.hypot(t[0].clientX - t[1].clientX, t[0].clientY - t[1].clientY)} : t.length ? {n: 1, x: t[0].clientX, y: t[0].clientY} : null; }
    function limit(){ view.pitch = Math.max(-.02, Math.min(1.45, view.pitch)); view.dist = Math.max(.45, Math.min(1.5, view.dist)); }
    cv.addEventListener('touchstart', function(e){
      e.preventDefault(); held = e.touches.length; was = read(e); was.t = e.timeStamp; spin = 0; to = null;
      if (held === 1){ if (e.timeStamp - tap < 300){ view.yaw = home.yaw; view.pitch = home.pitch; view.dist = home.dist; ask(); } tap = e.timeStamp; } else tap = 0;
    }, {passive: false});
    cv.addEventListener('touchmove', function(e){
      e.preventDefault(); var a = read(e); if (!was || !a) return;
      if (a.n === was.n){
        var dx = (a.x - was.x) / cv.clientWidth * 3.6, dy = (a.y - was.y) / cv.clientWidth * 2.6, dt = Math.max(.008, (e.timeStamp - was.t) / 1000);
        view.yaw -= dx; view.pitch += dy; if (a.n === 1) spin = spin * .4 - dx / dt * .6;
        if (a.n === 2 && a.d > 10) view.dist *= was.d / a.d;
        if (Math.abs(dx) + Math.abs(dy) > .02) tap = 0;
        limit(); ask();
      }
      a.t = e.timeStamp; was = a;
    }, {passive: false});
    function up(e){ held = e.touches.length; if (!held && was && e.timeStamp - was.t > 80) spin = 0; spin = Math.max(-7, Math.min(7, spin)); was = read(e); if (was) was.t = e.timeStamp; ask(); }
    cv.addEventListener('touchend', up); cv.addEventListener('touchcancel', up);
    cv.addEventListener('webglcontextlost', function(e){ e.preventDefault(); });
    cv.addEventListener('webglcontextrestored', function(){ setup(); ask(); });
    return {
      /** Cosa è aperto, da 0 a 1: door_fl, window_rr, bonnet, boot… Con now salta l'animazione. */
      show: function(open, now){ data.nodes.forEach(function(n){ goal[n[0]] = open[n[0]] || 0; if (now) state[n[0]] = goal[n[0]]; }); ask(); },
      lights: function(on, now){ goal.lights = on ? 1 : 0; if (now) state.lights = goal.lights; ask(); },
      paint: function(hex, dark){ paint = [0, 2, 4].map(function(i){ return Math.pow(parseInt(hex.substr(i, 2), 16) / 255, 1.6); }); shade = dark ? .75 : .42; ask(); },
      /** Da dove si parte e dove riporta il doppio tocco. */
      home: function(y){ home.yaw = view.yaw = y; to = null; ask(); },
      /** Gira da sola, per la via più breve, fino a guardare da lì. */
      face: function(y){ home.yaw = y; if (!held){ spin = 0; to = y + Math.round((view.yaw - y) / (2 * Math.PI)) * 2 * Math.PI; ask(); } },
      look: function(y, p, d){ view.yaw = y; view.pitch = p; view.dist = d || 1; spin = 0; ask(); },
      draw: function(){ size(); draw(); }, ask: ask,
      /** Disegna e chiama f quando l'immagine è completa. */
      start: function(f){ size(); draw(); again = 1; shown = f; limitAt = performance.now() + 1500; ask(); },
      /** Vero quando si può disegnare senza far aspettare. */
      ready: function(){ var x = gl.getExtension('KHR_parallel_shader_compile'); return !x || [car, floor, glow].every(function(o){ return !o.names || gl.getProgramParameter(o.p, x.COMPLETION_STATUS_KHR); }); },
      lost: function(){ return gl.isContextLost(); },
      /** Schermata chiusa: l'auto resta pronta, ma senza tenere occupata la memoria dell'immagine. */
      rest: function(){ cancelAnimationFrame(frame); frame = 0; last = 0; spin = 0; to = null; held = 0; shown = null; cv.width = cv.height = 1; view.pitch = home.pitch; view.dist = home.dist; },
      close: function(){ dead = true; cancelAnimationFrame(frame); var x = gl.getExtension('WEBGL_lose_context'); if (x) x.loseContext(); }
    };
  }
  return {create: create};
})();
