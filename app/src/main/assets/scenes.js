// Sfondi dietro l'auto, disegnati qui (nessuna foto). Misure della scheda: 356 x 206, orizzonte a 96 come nella foto BMW;
// le linee a terra vanno verso il punto di fuga della foto (a sinistra, fuori dal disegno), così l'auto poggia sulla strada.
var SCENES = (function(){
  var HX = -429, HY = 96;
  function grad(id, stops, x2, y2){
    return '<linearGradient id="' + id + '" x1="0" y1="0" x2="' + (x2 || 0) + '" y2="' + (y2 === undefined ? 1 : y2) + '">' + stops.map(function(s){ return '<stop offset="' + s[0] + '" stop-color="' + s[1] + '"' + (s[2] === undefined ? '' : ' stop-opacity="' + s[2] + '"') + '/>'; }).join('') + '</linearGradient>';
  }
  function glow(id, color, max){
    return '<radialGradient id="' + id + '"><stop offset="0" stop-color="' + color + '" stop-opacity="' + (max || 1) + '"/><stop offset=".45" stop-color="' + color + '" stop-opacity="' + (max || 1) * .35 + '"/><stop offset="1" stop-color="' + color + '" stop-opacity="0"/></radialGradient>';
  }
  // Riga a terra tra due pendenze: a x = 178 passa per ya e yb.
  function y(x, at){ return HY + (at - HY) * (x - HX) / (178 - HX); }
  function band(ya, yb, fill, x0, x1){
    x0 = x0 === undefined ? 0 : x0; x1 = x1 === undefined ? 356 : x1;
    return '<path fill="' + fill + '" d="M' + x0 + ' ' + y(x0, ya).toFixed(1) + 'L' + x1 + ' ' + y(x1, ya).toFixed(1) + 'L' + x1 + ' ' + y(x1, yb).toFixed(1) + 'L' + x0 + ' ' + y(x0, yb).toFixed(1) + 'Z"/>';
  }
  function dashes(ya, yb, fill, step, len){
    var s = '';
    for (var x = -10; x < 366; x += step) s += band(ya, yb, fill, x, x + len);
    return s;
  }
  function rnd(seed){ return function(){ seed = (seed * 16807) % 2147483647; return seed / 2147483647; }; }
  function hills(seed, base, amp, step, fill){
    var r = rnd(seed), d = 'M-10 206L-10 ' + base, x = -10, py = base;
    while (x < 366){ var nx = x + step * (.7 + r() * .6), ny = base - amp * r(); d += 'C' + (x + step * .4) + ' ' + py + ' ' + (nx - step * .4) + ' ' + ny + ' ' + nx + ' ' + ny; x = nx; py = ny; }
    return '<path fill="' + fill + '" d="' + d + 'L' + x + ' 206Z"/>';
  }
  function svg(defs, body){ return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 356 206" preserveAspectRatio="xMidYMid slice"><defs>' + defs + '</defs>' + body + '</svg>'; }

  function blue(){
    var b = '<rect width="356" height="206" fill="url(#a)"/><ellipse cx="190" cy="74" rx="230" ry="92" fill="url(#g)"/>';
    [[-40, 26, .1], [40, 60, .07], [170, 34, .09], [262, 80, .06]].forEach(function(l){ b += '<path fill="#fff" opacity="' + l[2] + '" d="M' + l[0] + ' 0h' + l[1] + 'l-70 118h-' + l[1] + 'z"/>'; });
    return svg(grad('a', [[0, '#1f6fd6'], [.5, '#0f3f92'], [1, '#081a3e']]) + glow('g', '#7fc1ff', .75) + grad('f', [[0, '#0b2a63'], [.35, '#0a2150'], [1, '#061230']]) + glow('r', '#69aefc', .55),
      b + band(116, 330, 'url(#f)') + '<ellipse cx="190" cy="150" rx="190" ry="26" fill="url(#r)"/>' + band(115.6, 116.6, '#9fd0ff" opacity=".55'));
  }
  // Meteo: "sky" va sopra il cielo e sotto il paesaggio, "over" sopra tutto. d: 'day', 'dusk' o 'night'.
  function cloudBank(seed, y0, n, size, fill, op){
    var r = rnd(seed), s = '', i, x, w;
    for (i = 0; i < n; i++){ x = -20 + i * 396 / n + r() * 20; w = size * (.8 + r() * .7); s += '<ellipse cx="' + x.toFixed(1) + '" cy="' + (y0 + r() * 12).toFixed(1) + '" rx="' + w.toFixed(1) + '" ry="' + (w * .42).toFixed(1) + '"/>'; }
    return '<g fill="' + fill + '" opacity="' + op + '">' + s + '</g>';
  }
  function sky(w, d){
    if (!w || w === 'clear') return '';
    var c = {day: ['#93a3b3', '#c3ced8', '#dde4ea', .8], dusk: ['#5a4a66', '#7b6079', '#a77f86', .68], night: ['#141a30', '#222a48', '#303a5c', .8]}[d], dark = w === 'storm' || w === 'rain';
    if (dark && d === 'day') c = w === 'storm' ? ['#4b5666', '#667282', '#7f8b9a', .92] : ['#7a8897', '#97a4b1', '#b4bec8', .88];
    if (w === 'fog') return '<rect width="356" height="206" fill="' + c[1] + '" opacity=".75"/>';
    return '<rect width="356" height="206" fill="' + c[0] + '" opacity="' + c[3] + '"/>' + cloudBank(31, 34, 9, 36, c[1], .75) + cloudBank(17, 10, 8, 44, c[2], .8) + cloudBank(5, -8, 7, 46, c[0], .9);
  }
  function over(w, d){
    if (w === 'rain') return '<rect width="356" height="206" fill="#1c2836" opacity="' + (d === 'day' ? .22 : .16) + '"/>';
    if (w === 'storm') return '<rect width="356" height="206" fill="#111827" opacity="' + (d === 'day' ? .36 : .25) + '"/>';
    if (w === 'fog') return '<rect width="356" height="206" fill="url(#mist)"/>';
    return '';
  }
  function mist(d){ var c = {day: '#e3e9ee', dusk: '#b79aa3', night: '#4a5678'}[d]; return grad('mist', [[0, c, .45], [.35, c, .8], [.55, c, .72], [.7, c, .35], [1, c, .15]]); }
  // Neve a terra: prati, tetti e bordi della strada.
  function snowy(w, d){ return w !== 'snow' ? '' : '<path fill="' + {day: '#f4f8fc', dusk: '#cfb6c6', night: '#7f8db8'}[d] + '" d="M0 107q60-5 120-2t120-2 116 2v101H0z"/>'; }
  function road(w, d){ return w !== 'snow' ? '' : band(118, 340, {day: '#dfe7ef', dusk: '#b39db4', night: '#5b678f'}[d] + '" opacity=".62') + band(132, 137, {day: '#8b97a3', dusk: '#6b5870', night: '#2f3860'}[d] + '" opacity=".45') + band(160, 168, {day: '#8b97a3', dusk: '#6b5870', night: '#2f3860'}[d] + '" opacity=".4'); }
  function sunset(w){
    var sun = '<circle cx="292" cy="78" r="120" fill="url(#g)"/><circle cx="292" cy="84" r="19" fill="#fff0c2"/>', clouds = '';
    [[40, 34, 70], [120, 22, 46], [210, 42, 84], [300, 28, 60], [84, 60, 60], [250, 62, 44]].forEach(function(c, i){ clouds += '<rect x="' + (c[0] - c[2] / 2) + '" y="' + c[1] + '" width="' + c[2] + '" height="' + (i % 2 ? 2.4 : 3.4) + '" rx="1.7" fill="' + (i > 2 ? '#ffd9a0' : '#ff9f8a') + '" opacity=".5"/>'; });
    return svg(grad('s', [[0, '#2f2a63'], [.2, '#6b3b7c'], [.36, '#d0586a'], [.46, '#ff9a5c'], [.52, '#ffc879']]) + glow('g', '#ffe0a0', .95) + grad('f', [[0, '#5b3b4c'], [.3, '#3c2b3d'], [1, '#241b2b']]) + mist('dusk'),
      '<rect width="356" height="206" fill="url(#s)"/>' + clouds + (w && w !== 'clear' ? '' : sun) + sky(w, 'dusk') + hills(11, 95, 20, 70, '#8a3f63') + hills(5, 101, 13, 52, '#5b2c50') + '<path fill="#3f2140" d="M0 104h356v102H0z"/>' + snowy(w, 'dusk') +
      band(117, 340, 'url(#f)') + band(116.4, 118, '#ffcf93" opacity=".7') + dashes(131, 133.4, '#ffd9ad" opacity=".55', 74, 38) + road(w, 'dusk') + over(w, 'dusk'));
  }
  function city(w0){
    var r = rnd(7), far = '', near = '', win = '', x = -6, w, h, i, j;
    while (x < 360){ w = 14 + r() * 18; h = 36 + r() * 44; far += '<path d="M' + x.toFixed(1) + ' ' + (108 - h).toFixed(1) + 'h' + w.toFixed(1) + 'v' + h.toFixed(1) + 'h-' + w.toFixed(1) + 'z"/>'; x += w + 1; }
    x = -10;
    while (x < 360){
      w = 24 + r() * 22; h = 26 + r() * 56;
      near += '<path d="M' + x.toFixed(1) + ' ' + (112 - h).toFixed(1) + 'h' + w.toFixed(1) + 'v' + h.toFixed(1) + 'h-' + w.toFixed(1) + 'z"/>';
      for (i = x + 4; i < x + w - 4; i += 5) for (j = 112 - h + 5; j < 106; j += 6.5) if (r() < .42) win += '<path fill="' + (r() < .72 ? '#ffd58a' : '#a9d4ff') + '" opacity="' + (.35 + r() * .6).toFixed(2) + '" d="M' + i.toFixed(1) + ' ' + j.toFixed(1) + 'h2.4v3h-2.4z"/>';
      x += w + (r() < .3 ? 8 : 2);
    }
    var stars = '', lights = '', wet = '';
    for (i = 0; i < 26; i++) stars += '<circle cx="' + (r() * 356).toFixed(1) + '" cy="' + (r() * 34).toFixed(1) + '" r="' + (.4 + r() * .5).toFixed(1) + '"/>';
    [[24, '#ffb45c'], [96, '#ffb45c'], [176, '#ffb45c'], [262, '#ffb45c'], [338, '#ffb45c'], [60, '#ff5c74'], [214, '#5cc8ff'], [304, '#b07bff']].forEach(function(l, k){
      lights += '<circle cx="' + l[0] + '" cy="' + (k < 5 ? 92 : 100) + '" r="' + (k < 5 ? 15 : 10) + '" fill="' + l[1] + '" opacity=".28"/><circle cx="' + l[0] + '" cy="' + (k < 5 ? 92 : 100) + '" r="' + (k < 5 ? 2.2 : 1.8) + '" fill="#fff3d9"/>';
      wet += '<ellipse cx="' + l[0] + '" cy="150" rx="' + (k < 5 ? 7 : 5) + '" ry="40" fill="' + l[1] + '" opacity=".13"/>';
    });
    return svg(grad('s', [[0, '#070b20'], [.3, '#17204a'], [.52, '#47407f']]) + grad('f', [[0, '#20264a'], [.35, '#151a35'], [1, '#0c0f22']]) + mist('night'),
      '<rect width="356" height="206" fill="url(#s)"/><g fill="#dfe8ff" opacity=".8">' + stars + '</g>' + sky(w0, 'night') + '<g fill="#232a5c">' + far + '</g><g fill="#0e1330">' + near + '</g>' + win + '<path fill="#10142e" d="M0 108h356v98H0z"/>' + snowy(w0, 'night') + band(116, 340, 'url(#f)') + lights + wet + band(115.4, 116.8, '#7d86c9" opacity=".6') + dashes(131, 133.2, '#c9d2ff" opacity=".4', 74, 38) + road(w0, 'night') + over(w0, 'night'));
  }
  function mountain(w){
    function peak(x, top, w, base, a, b){
      var h = base - top, l = x - w, k = .3;
      return '<path fill="' + a + '" d="M' + l + ' ' + base + 'L' + x + ' ' + top + 'L' + (x + w) + ' ' + base + 'Z"/><path fill="' + b + '" d="M' + x + ' ' + top + 'L' + (x + w) + ' ' + base + 'H' + (x + w * .12) + 'L' + (x - w * .06) + ' ' + (top + h * .55) + 'Z"/>' +
        '<path fill="#fff" d="M' + x + ' ' + top + 'L' + (x - w * k) + ' ' + (top + h * k) + 'l' + w * .12 + ' ' + -h * .05 + 'l' + w * .1 + ' ' + h * .1 + 'l' + w * .13 + ' ' + -h * .08 + 'l' + w * .11 + ' ' + h * .07 + 'L' + (x + w * k) + ' ' + (top + h * k) + 'Z"/>';
    }
    var r = rnd(23), trees = '';
    for (var x = -4; x < 360; x += 6 + r() * 9){ var h = 9 + r() * 11, b = 113 + r() * 2; trees += '<path d="M' + x.toFixed(1) + ' ' + b.toFixed(1) + 'l' + (h * .26).toFixed(1) + ' ' + (-h).toFixed(1) + 'l' + (h * .26).toFixed(1) + ' ' + h.toFixed(1) + 'z"/>'; }
    var cloud = '<g fill="#fff" opacity=".85"><path d="M36 34a8 8 0 0 1 14-5 10 10 0 0 1 18 2 7 7 0 0 1 9 7H32a5 5 0 0 1 4-4z"/><path transform="translate(208 -10) scale(.8)" d="M36 34a8 8 0 0 1 14-5 10 10 0 0 1 18 2 7 7 0 0 1 9 7H32a5 5 0 0 1 4-4z"/></g>';
    return svg(grad('s', [[0, '#4f9fe4'], [.52, '#d8eefb']]) + grad('f', [[0, '#7d858d'], [.3, '#687078'], [1, '#4c535a']]) + grad('v', [[0, '#86b85c'], [1, '#5d9443']]) + mist('day'),
      '<rect width="356" height="206" fill="url(#s)"/>' + (w && w !== 'clear' ? sky(w, 'day') : cloud) + peak(66, 40, 80, 106, '#8fa6bd', '#7890aa') + peak(300, 30, 96, 106, '#8fa6bd', '#7890aa') + peak(186, 48, 84, 106, '#a3b7ca', '#8ba1b8') + hills(3, 104, 11, 60, w === 'snow' ? '#cfdbe4' : '#6f9f63') + '<path fill="url(#v)" d="M0 107h356v99H0z"/>' + snowy(w, 'day') + '<g fill="' + (w === 'snow' ? '#5d7f78' : '#33683f') + '">' + trees + '</g>' +
      band(118, 340, 'url(#f)') + band(119.5, 121, '#fff" opacity=".85') + dashes(131, 133.4, '#fff" opacity=".8', 74, 38) + road(w, 'day') + over(w, 'day'));
  }
  function mix(a, b, k){ return '#' + [1, 3, 5].map(function(i){ var p = parseInt(a.substr(i, 2), 16), q = parseInt(b.substr(i, 2), 16); return ('0' + Math.round(p + (q - p) * k).toString(16)).slice(-2); }).join(''); }
  /** La via di città del secondo sfondo automatico: gli stessi palazzi di giorno, al tramonto e di notte; finestre e lampioni si accendono con il buio. */
  function town(d, w){
    var r = rnd(29), P = {day: ['#5aa7e8', '#cfe8f8', '#ffffff', 0, .05], dusk: ['#3a3270', '#ff9d68', '#4a2450', .5, .42], night: ['#060a1f', '#2a3263', '#080d28', .78, .58]}[d], dark = w === 'rain' || w === 'storm',
      lit = d === 'day' ? (dark ? .3 : P[4]) : P[4], on = d !== 'day' || dark || w === 'fog', clear = !w || w === 'clear', roof = {day: '#f4f8fc', dusk: '#cfb6c6', night: '#7f8db8'}[d], s = '', i, j, k, x, bw, h, top, c, c2, o;
    function tone(c){ return mix(c, P[2], P[3]); }
    function box(x, y, w, h, fill, more){ return '<rect x="' + x.toFixed(1) + '" y="' + y.toFixed(1) + '" width="' + w.toFixed(1) + '" height="' + h.toFixed(1) + '" fill="' + fill + '"' + (more || '') + '/>'; }
    s += '<rect width="356" height="206" fill="url(#s)"/>';
    if (clear && d === 'day') s += '<circle cx="306" cy="22" r="46" fill="url(#g)"/><circle cx="306" cy="22" r="9" fill="#fff8dc"/><g fill="#fff" opacity=".85"><path d="M150 26a8 8 0 0 1 14-5 10 10 0 0 1 18 2 7 7 0 0 1 9 7h-45a5 5 0 0 1 4-4z"/><path transform="translate(-16 6) scale(.7)" d="M36 34a8 8 0 0 1 14-5 10 10 0 0 1 18 2 7 7 0 0 1 9 7H32a5 5 0 0 1 4-4z"/></g>';
    if (clear && d === 'dusk') s += '<circle cx="230" cy="74" r="100" fill="url(#g)"/>';
    if (clear && d === 'night'){ s += '<g fill="#dfe8ff" opacity=".85">'; for (i = 0; i < 30; i++) s += '<circle cx="' + (r() * 356).toFixed(1) + '" cy="' + (r() * 48).toFixed(1) + '" r="' + (.4 + r() * .5).toFixed(1) + '"/>'; s += '</g><circle cx="306" cy="22" r="34" fill="url(#g)"/><circle cx="306" cy="22" r="8" fill="#f3f1dc"/>'; }
    r = rnd(29);
    s += sky(w, d);
    // Lontano: torri, una cupola e un campanile nella foschia.
    c = {day: '#a9c3d9', dusk: '#95587a', night: '#263069'}[d];
    s += '<g fill="' + c + '">';
    for (x = -6; x < 360; x += bw + 2){ bw = 13 + r() * 16; h = 40 + r() * 34; s += '<path d="M' + x.toFixed(1) + ' ' + (110 - h).toFixed(1) + 'h' + bw.toFixed(1) + 'V110h-' + bw.toFixed(1) + 'z"/>'; }
    s += '<path d="M118 110V44c0-12 9-19 18-20v-6h2v6c9 1 18 8 18 20v66zM246 110V30l6-12 6 12v80z"/></g>';
    // I palazzi della via.
    var walls = ['#d9a15f', '#e6cfa4', '#c9745a', '#e3b98a', '#b9c0c4', '#d88e6a', '#ecdcc0', '#c79a6b'], shop = ['#b23a3a', '#2f6d5a', '#2c5c94', '#b9812e'];
    for (x = -14, k = 0; x < 360; x += bw, k++){
      bw = 38 + Math.floor(r() * 3) * 9; h = 44 + Math.floor(r() * 4) * 9 + r() * 4; top = 113 - h; c = tone(walls[k % 8]);
      s += box(x, top, bw, h, c) + box(x + bw - 3, top, 3, h, '#000', ' opacity=".1"') + box(x - 1, top - 2, bw + 2, 3, tone('#8a6a52'));
      if (r() < .5) s += box(x + bw * .25, top - 7, 5, 5, tone('#8f5a45'));
      if (w === 'snow') s += '<rect x="' + (x - 1).toFixed(1) + '" y="' + (top - 4).toFixed(1) + '" width="' + (bw + 2) + '" height="3.2" rx="1.6" fill="' + roof + '"/>';
      for (j = top + 6; j < 113 - 21; j += 9) for (i = x + 5; i < x + bw - 6; i += 9){
        o = r() < lit; c2 = r() < .8;
        s += box(i, j, 3.8, 5.4, o ? (c2 ? '#ffd68c' : '#fff0cf') : tone('#5d7488')) + (o ? '' : box(i - 1.2, j, 1.1, 5.4, tone('#5f7a5c')) + box(i + 3.9, j, 1.1, 5.4, tone('#5f7a5c')));
      }
      // Negozi al piano terra, con la tenda.
      s += box(x + 4, 101, bw - 8, 12, on ? '#ffdf9e' : tone('#44525e'), on && d !== 'day' ? '' : ' opacity=".9"') + '<path fill="' + mix(shop[k % 4], P[2], P[3] * .6) + '" d="M' + (x + 3) + ' 98h' + (bw - 6) + 'l2 5h-' + (bw - 2) + 'z"/>' + box(x + bw / 2 - .6, 103, 1.2, 10, c);
    }
    s += '<path fill="' + tone('#b8b4ab') + '" d="M0 112h356v94H0z"/>' + snowy(w, d);
    // Alberi lungo il marciapiede.
    [[70, 1], [160, .9], [288, 1.05]].forEach(function(a){
      var g = 'translate(' + a[0] + ' 115) scale(' + a[1] + ')', leaf = w === 'snow' ? roof : tone('#5f9a4e');
      s += '<g transform="' + g + '"><path fill="' + tone('#6b4d38') + '" d="M-1.2 0h2.4v-18h-2.4z"/><g fill="' + leaf + '"><circle cy="-24" r="10"/><circle cx="-7" cy="-18" r="7"/><circle cx="7" cy="-19" r="7.5"/></g><circle cx="3" cy="-27" r="5" fill="#fff" opacity="' + (d === 'day' ? .16 : .05) + '"/></g>';
    });
    s += band(117, 340, 'url(#f)') + band(115.6, 117.4, tone('#e4e0d6')) + dashes(131, 133.4, '#fff" opacity="' + (d === 'day' ? .8 : .45), 74, 38) + road(w, d);
    // Lampioni: spenti di giorno, a meno che sia scuro per il temporale o la nebbia.
    [26, 114, 206, 330].forEach(function(l){
      if (on) s += '<circle cx="' + (l + 9) + '" cy="50" r="' + (d === 'day' ? 14 : 24) + '" fill="url(#h)"/>';
      s += '<path fill="none" stroke="' + mix('#3b444d', '#0a0d1c', P[3]) + '" stroke-width="1.6" stroke-linecap="round" d="M' + l + ' 116V52q0-6 8-6"/>' + '<path fill="' + (on ? '#fff3cf' : '#dfe5ea') + '" d="M' + (l + 5) + ' 47h8l1.4 3.4h-10.8z"/>';
      if (on && d !== 'day') s += '<ellipse cx="' + (l + 9) + '" cy="' + (dark ? 146 : 124) + '" rx="' + (dark ? 11 : 34) + '" ry="' + (dark ? 40 : 8) + '" fill="url(#h)" opacity="' + (dark ? .75 : .6) + '"/>';
    });
    return svg(grad('s', [[0, P[0]], [.3, mix(P[0], P[1], .5)], [.52, P[1]]]) + glow('g', {day: '#fff3c4', dusk: '#ffe0a0', night: '#c9d4ff'}[d], d === 'night' ? .4 : .9) + glow('h', '#ffc773', .7) + grad('f', {day: [[0, '#858b92'], [.3, '#6e757c'], [1, '#4f565d']], dusk: [[0, '#5a4257'], [.3, '#3f3045'], [1, '#262030']], night: [[0, '#262b48'], [.35, '#181c34'], [1, '#0d1022']]}[d]) + mist(d), s + over(w, d));
  }
  function garage(){
    var b = '<rect width="356" height="206" fill="url(#s)"/>', i;
    for (i = 0; i < 6; i++) b += '<path fill="none" stroke="#000" stroke-opacity=".28" d="M' + (i * 66 + 10) + ' 18v98"/><path fill="none" stroke="#fff" stroke-opacity=".05" d="M' + (i * 66 + 11) + ' 18v98"/>';
    [[34, 22], [146, 22], [258, 22]].forEach(function(l){ b += '<ellipse cx="' + (l[0] + 34) + '" cy="' + l[1] + '" rx="70" ry="36" fill="url(#g)"/><rect x="' + l[0] + '" y="' + (l[1] - 1.6) + '" width="68" height="3.2" rx="1.6" fill="#fff"/>'; });
    b += '<path fill="#1d6fe0" opacity=".9" d="M0 93h356v2.4H0z"/><path fill="#fff" opacity=".16" d="M0 97h356v1H0z"/>';
    b += band(116, 340, 'url(#f)');
    [[34], [146], [258]].forEach(function(l){ b += '<ellipse cx="' + (l[0] + 34) + '" cy="168" rx="58" ry="12" fill="#fff" opacity=".1"/>'; });
    return svg(grad('s', [[0, '#23262c'], [.3, '#4a4f58'], [.55, '#363a42']]) + glow('g', '#eaf3ff', .55) + grad('f', [[0, '#747a84'], [.2, '#5a606a'], [1, '#30343b']]), b + band(115.6, 116.8, '#15171b'));
  }
  function msport(){
    var b = '<rect width="356" height="206" fill="url(#s)"/><ellipse cx="150" cy="60" rx="220" ry="90" fill="url(#g)"/>', i;
    // Le tre fasce inclinate, solo i colori: niente logo.
    [['#6ec4f0', 196], ['#1c4f9c', 228], ['#e4232f', 260]].forEach(function(l){ b += '<path fill="' + l[0] + '" d="M' + (l[1] + 46) + ' 0h28L' + (l[1] - 18) + ' 130h-28z"/><path fill="#fff" opacity=".12" d="M' + (l[1] + 46) + ' 0h5L' + (l[1] - 41) + ' 130h-5z"/>'; });
    for (i = 0; i < 9; i++) b += '<path fill="#fff" opacity=".025" d="M' + (i * 22 - 40) + ' 0h8l-46 130h-8z"/>';
    b += band(116, 340, 'url(#f)');
    // Il riflesso delle fasce sul pavimento lucido.
    [['#6ec4f0', 196], ['#1c4f9c', 228], ['#e4232f', 260]].forEach(function(l){ b += '<path fill="' + l[0] + '" opacity=".16" d="M' + (l[1] - 40) + ' 117h28l-24 89h-28z"/>'; });
    return svg(grad('s', [[0, '#16181d'], [.5, '#262a33'], [1, '#1a1d24']]) + glow('g', '#6d7c96', .5) + grad('f', [[0, '#2b2f39'], [.25, '#1b1e25'], [1, '#0e1014']]), b + band(115.6, 116.6, '#fff" opacity=".22'));
  }
  var draw = {msport: msport, blue: blue, sunset: sunset, city: city, mountain: mountain, garage: garage, townday: function(w){ return town('day', w); }, towndusk: function(w){ return town('dusk', w); }, townnight: function(w){ return town('night', w); }}, made = {};
  /** Lo sfondo come immagine: il telefono la disegna una volta sola e l'animazione resta fluida. Il nome può avere il meteo: "city/rain". */
  function url(name){
    var n = name.split('/');
    if (!draw[n[0]]) return '';
    if (!made[name]) made[name] = 'url("data:image/svg+xml,' + encodeURIComponent(draw[n[0]](n[1])).replace(/'/g, '%27') + '")';
    return made[name];
  }
  // Un riquadro di pioggia o neve che si ripete: si sposta tutto insieme, il lavoro lo fa la scheda grafica.
  function tile(kind, seed){
    var r = rnd(seed), s = '', i, x, y, o;
    if (kind === 'snow'){
      for (i = 0; i < 20; i++) s += '<circle cx="' + (4 + r() * 112).toFixed(1) + '" cy="' + (4 + r() * 192).toFixed(1) + '" r="' + (.9 + r() * 1.5).toFixed(1) + '" opacity="' + (.5 + r() * .5).toFixed(2) + '"/>';
      return 'url("data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="120" height="200" fill="#fff">' + s + '</svg>') + '")';
    }
    for (i = 0; i < 15; i++){ x = 8 + r() * 50; y = r() * 215; o = 12 + r() * 12; s += '<path opacity="' + (.25 + r() * .45).toFixed(2) + '" d="M' + x.toFixed(1) + ' ' + y.toFixed(1) + 'l' + (-o / 4).toFixed(1) + ' ' + o.toFixed(1) + '"/>'; }
    return 'url("data:image/svg+xml,' + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="60" height="240" stroke="#dbe8f5" stroke-width="1" stroke-linecap="round">' + s + '</svg>') + '")';
  }
  /** Pioggia o neve in movimento, un piano dietro l'auto e uno davanti; niente negli altri casi. */
  function falling(name){
    var w = name.split('/')[1], k = w === 'storm' ? 'rain' : w;
    return k !== 'rain' && k !== 'snow' ? ['', ''] : [17, 41].map(function(seed, i){ return '<div class="wx ' + k + (i ? ' near' : '') + '"><i style="background-image:' + tile(k, seed).replace(/"/g, '&quot;') + '"></i></div>' + (w === 'storm' && !i ? '<div class="wx flash"></div>' : ''); });
  }
  /** Altezza del sole sull'orizzonte in gradi, circa: basta per alba e tramonto. */
  function sun(date, lat, lon){
    var rad = Math.PI / 180, d = date / 86400000 - 10957.5, g = (357.529 + .98560028 * d) * rad, L = (280.459 + .98564736 * d + 1.915 * Math.sin(g) + .02 * Math.sin(2 * g)) * rad, e = 23.439 * rad,
      dec = Math.asin(Math.sin(e) * Math.sin(L)), ra = Math.atan2(Math.cos(e) * Math.sin(L), Math.cos(L)), h = (18.697374558 + 24.06570982441908 * d) * 15 * rad + lon * rad - ra;
    return Math.asin(Math.sin(lat * rad) * Math.sin(dec) + Math.cos(lat * rad) * Math.cos(dec) * Math.cos(h)) / rad;
  }
  /** "auto": montagna di giorno, tramonto all'alba e al tramonto, città di notte; "autocity": la stessa via di città nelle tre ore. Con il meteo, se si conosce. */
  function now(name, lat, lon, weather){
    if (name !== 'auto' && name !== 'autocity') return draw[name] ? name : '';
    var s = sun(Date.now(), lat === undefined ? 43 : lat, lon === undefined ? 12 : lon);
    return (name === 'auto' ? ['mountain', 'sunset', 'city'] : ['townday', 'towndusk', 'townnight'])[s > 6 ? 0 : s > -6 ? 1 : 2] + (weather && weather !== 'clear' ? '/' + weather : '');
  }
  return {names: ['none', 'auto', 'autocity', 'blue', 'msport', 'sunset', 'city', 'mountain', 'garage'], url: url, falling: falling, now: now, sun: sun};
})();
