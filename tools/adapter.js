(function(){
  if (window.__WALLPAPER_ADAPTER__) return;
  window.__WALLPAPER_ADAPTER__ = true;

  var search = '';
  try { search = String(location.search || ''); } catch (e) {}
  function qparam(name, def){
    try {
      var v = new URLSearchParams(search).get(name);
      if (v === null || v === '') return def;
      var n = parseFloat(v);
      return isFinite(n) ? n : def;
    } catch (e) { return def; }
  }
  var isWall = search.indexOf('wall=1') >= 0;

  // ================= rAF: pause / fps cap / frame counting =================
  var origRAF = window.requestAnimationFrame ? window.requestAnimationFrame.bind(window)
      : function(cb){ return setTimeout(function(){ cb(performance.now()); }, 16); };
  var paused = false, capMs = 0, lastRun = 0, queue = [];
  var frames = 0, fpsStart = performance.now(), fpsNow = 0;
  window.requestAnimationFrame = function(cb){
    if (paused) { queue.push(cb); return 0; }
    var now = performance.now();
    if (capMs > 0) {
      var wait = capMs - (now - lastRun);
      if (wait > 6) {
        return setTimeout(function(){ lastRun = performance.now(); frames++; cb(lastRun); }, wait);
      }
    }
    lastRun = now;
    frames++;
    return origRAF(cb);
  };
  setInterval(function(){
    var now = performance.now();
    var dt = (now - fpsStart) / 1000;
    if (dt > 0.25) { fpsNow = frames / dt; frames = 0; fpsStart = now; }
  }, 1000);
  window.__setPaused = function(p){
    p = !!p;
    if (p) { paused = true; return; }
    if (!paused) return;
    paused = false;
    var q = queue; queue = [];
    for (var i = 0; i < q.length; i++) origRAF(q[i]);
  };
  window.__setFpsCap = function(fps){ fps = +fps || 0; capMs = fps > 0 ? Math.round(1000 / fps) : 0; };

  // ================= settings =================
  var cfg = { yaw: 0.35, pitch: 0.30, invYaw: false, invPitch: false, autoRecenter: true };
  window.__setGyroCfg = function(y, p, iy, ip, ar){
    if (isFinite(+y)) cfg.yaw = Math.max(0, Math.min(2, +y));
    if (isFinite(+p)) cfg.pitch = Math.max(0, Math.min(2, +p));
    if (iy !== undefined) cfg.invYaw = !!iy;
    if (ip !== undefined) cfg.invPitch = !!ip;
    if (ar !== undefined) cfg.autoRecenter = !!ar;
  };
  var quality = { target: Math.max(0.4, Math.min(2, qparam('pr', 1))), cur: 0, auto: true };
  window.__setQuality = function(pr){
    pr = +pr;
    if (!isFinite(pr)) return;
    quality.target = Math.max(0.4, Math.min(2, pr));
    quality.cur = quality.target;
    applyPixelRatio();
  };
  window.__setAutoQuality = function(on){ quality.auto = !!on; };
  var parallax = 0;
  window.__setOffset = function(x){ x = +x || 0; if (x < 0) x = 0; if (x > 1) x = 1; parallax = x - 0.5; };

  // ================= saved camera pose / adjust mode =================
  var camPose = null;      // [px,py,pz, tx,ty,tz]
  var adjust = { on: false, backup: null };
  var lastCam = null;
  window.__setCameraPose = function(px, py, pz, tx, ty, tz){
    var a = [+px, +py, +pz, +tx, +ty, +tz];
    for (var i = 0; i < 6; i++) { if (!isFinite(a[i])) { camPose = null; return; } }
    camPose = a;
    if (mode === 'fallback' && fallback) {
      fallback.yaw = a[0] || 0; fallback.pitch = a[1] || 0;
      fallback.panX = a[2] || 0; fallback.panY = a[3] || 0;
      fallback.zoom = Math.max(1, a[4] || 1);
      applyFallbackTransform();
    } else if (mode === 'webgl') {
      glHook.poseYaw = a[0] || 0;
      glHook.posePitch = a[1] || 0;
      glHook.poseZoom = Math.max(0.5, a[4] || 1);
    }
  };
  window.__clearCameraPose = function(){
    camPose = null;
    if (mode === 'fallback' && fallback) {
      fallback.yaw = 0; fallback.pitch = 0; fallback.panX = 0; fallback.panY = 0; fallback.zoom = 1;
      applyFallbackTransform();
    } else if (mode === 'webgl') {
      glHook.poseYaw = 0; glHook.posePitch = 0; glHook.poseZoom = 1;
    }
  };
  window.__getCameraPose = function(){ return camPose ? camPose.slice() : null; };
  function poseFromCamera(){
    var cam = lastCam;
    if (!cam) return null;
    var t = orbitTarget(cam);
    return [cam.position.x, cam.position.y, cam.position.z, t[0], t[1], t[2]];
  }
  window.__enterAdjust = function(){
    var pose = null;
    if (mode === 'fallback' && fallback) {
      pose = camPose ? camPose.slice() : [fallback.yaw, fallback.pitch, fallback.panX, fallback.panY, fallback.zoom, 0];
    } else if (mode === 'webgl') {
      pose = camPose ? camPose.slice() : [glHook.poseYaw, glHook.posePitch, 0, 0, glHook.poseZoom, 0];
    } else if (mode === 'hoshi' || mode === 'generic') {
      pose = camPose ? camPose.slice() : poseFromCamera();
    }
    if (!pose) return false;
    camPose = pose;
    adjust.backup = pose.slice();
    adjust.on = true;
    document.addEventListener('touchstart', onTS, {passive: false, capture: true});
    document.addEventListener('touchmove', onTM, {passive: false, capture: true});
    document.addEventListener('touchend', onTE, {passive: false, capture: true});
    return true;
  };
  window.__exitAdjust = function(){
    adjust.on = false;
    document.removeEventListener('touchstart', onTS, true);
    document.removeEventListener('touchmove', onTM, true);
    document.removeEventListener('touchend', onTE, true);
  };
  window.__cancelAdjust = function(){
    camPose = adjust.backup ? adjust.backup.slice() : null;
    if (mode === 'fallback' && fallback && camPose) {
      fallback.yaw = camPose[0] || 0; fallback.pitch = camPose[1] || 0;
      fallback.panX = camPose[2] || 0; fallback.panY = camPose[3] || 0;
      fallback.zoom = Math.max(1, camPose[4] || 1);
      applyFallbackTransform();
    } else if (mode === 'webgl' && camPose) {
      glHook.poseYaw = camPose[0] || 0;
      glHook.posePitch = camPose[1] || 0;
      glHook.poseZoom = Math.max(0.5, camPose[4] || 1);
    }
    window.__exitAdjust();
  };
  var touchState = { x: 0, y: 0, d: 0, mx: 0, my: 0 };
  function touchDist(t){
    var dx = t[0].clientX - t[1].clientX, dy = t[0].clientY - t[1].clientY;
    return Math.hypot(dx, dy) || 1;
  }
  function touchMid(t){
    return [(t[0].clientX + t[1].clientX) / 2, (t[0].clientY + t[1].clientY) / 2];
  }
  function onTS(e){
    e.preventDefault(); e.stopPropagation();
    if (e.touches.length === 1) {
      touchState.x = e.touches[0].clientX;
      touchState.y = e.touches[0].clientY;
    } else if (e.touches.length === 2) {
      touchState.d = touchDist(e.touches);
      var m = touchMid(e.touches);
      touchState.mx = m[0]; touchState.my = m[1];
    }
  }
  function onTM(e){
    e.preventDefault(); e.stopPropagation();
    if (mode === 'fallback') {
      if (!fallback) return;
      if (e.touches.length === 1) {
        var fdx = e.touches[0].clientX - touchState.x;
        var fdy = e.touches[0].clientY - touchState.y;
        touchState.x = e.touches[0].clientX;
        touchState.y = e.touches[0].clientY;
        fallback.yaw -= fdx * 0.004;
        fallback.pitch = clamp(fallback.pitch + fdy * 0.004, -0.5, 0.5);
        applyFallbackTransform();
      } else if (e.touches.length === 2) {
        var fd = touchDist(e.touches);
        var fm = touchMid(e.touches);
        if (touchState.d > 0) {
          fallback.zoom = clamp(fallback.zoom * (fd / touchState.d), 1, 4);
        }
        fallback.panX += fm[0] - touchState.mx;
        fallback.panY += fm[1] - touchState.my;
        touchState.d = fd;
        touchState.mx = fm[0]; touchState.my = fm[1];
        applyFallbackTransform();
      }
      return;
    }
    if (mode === 'webgl') {
      if (e.touches.length === 1) {
        var gdx = e.touches[0].clientX - touchState.x;
        var gdy = e.touches[0].clientY - touchState.y;
        touchState.x = e.touches[0].clientX;
        touchState.y = e.touches[0].clientY;
        glHook.poseYaw -= gdx * 0.004;
        glHook.posePitch = clamp(glHook.posePitch + gdy * 0.004, -0.9, 0.9);
        camPose = [glHook.poseYaw, glHook.posePitch, 0, 0, glHook.poseZoom, 0];
      } else if (e.touches.length === 2) {
        var gd = touchDist(e.touches);
        if (touchState.d > 0) {
          glHook.poseZoom = clamp(glHook.poseZoom * (gd / touchState.d), 0.5, 3);
        }
        touchState.d = gd;
        camPose = [glHook.poseYaw, glHook.posePitch, 0, 0, glHook.poseZoom, 0];
      }
      return;
    }
    if (!camPose) return;
    if (e.touches.length === 1) {
      var dx = e.touches[0].clientX - touchState.x;
      var dy = e.touches[0].clientY - touchState.y;
      touchState.x = e.touches[0].clientX; touchState.y = e.touches[0].clientY;
      orbitPose(dx, dy);
    } else if (e.touches.length === 2) {
      var d = touchDist(e.touches);
      var m = touchMid(e.touches);
      if (touchState.d > 0) zoomPose(touchState.d / d);
      panPose(m[0] - touchState.mx, m[1] - touchState.my);
      touchState.d = d;
      touchState.mx = m[0]; touchState.my = m[1];
    }
  }
  function onTE(e){
    e.preventDefault(); e.stopPropagation();
    if (e.touches.length === 0) touchState.d = 0;
  }
  function orbitPose(dx, dy){
    var t = [camPose[3], camPose[4], camPose[5]];
    var off = [camPose[0] - t[0], camPose[1] - t[1], camPose[2] - t[2]];
    var r = Math.hypot(off[0], off[1], off[2]) || 1;
    var yaw = Math.atan2(off[0], off[2]);
    var pitch = Math.asin(clamp(off[1] / r, -1, 1));
    yaw -= dx * 0.006;
    pitch = clamp(pitch + dy * 0.006, -1.35, 1.35);
    camPose[0] = t[0] + r * Math.cos(pitch) * Math.sin(yaw);
    camPose[1] = t[1] + r * Math.sin(pitch);
    camPose[2] = t[2] + r * Math.cos(pitch) * Math.cos(yaw);
  }
  function panPose(dx, dy){
    if (!camPose) return;
    var t = [camPose[3], camPose[4], camPose[5]];
    var pos = [camPose[0], camPose[1], camPose[2]];
    var fwd = norm3([t[0] - pos[0], t[1] - pos[1], t[2] - pos[2]]);
    var right = norm3(cross(fwd, [0, 1, 0]));
    if (!isFinite(right[0]) || (right[0] === 0 && right[1] === 0 && right[2] === 0)) right = [1, 0, 0];
    var upv = norm3(cross(right, fwd));
    var dist = Math.hypot(t[0] - pos[0], t[1] - pos[1], t[2] - pos[2]) || 1;
    var k = dist * 0.0016;
    var mx = right[0] * dx * k + upv[0] * (-dy * k);
    var my = right[1] * dx * k + upv[1] * (-dy * k);
    var mz = right[2] * dx * k + upv[2] * (-dy * k);
    camPose[3] += mx; camPose[4] += my; camPose[5] += mz;
    camPose[0] += mx; camPose[1] += my; camPose[2] += mz;
  }
  function zoomPose(scale){
    var t = [camPose[3], camPose[4], camPose[5]];
    var off = [camPose[0] - t[0], camPose[1] - t[1], camPose[2] - t[2]];
    var r = Math.hypot(off[0], off[1], off[2]) || 1;
    var nr = clamp(r * scale, 0.5, 500);
    var k = nr / r;
    camPose[0] = t[0] + off[0] * k;
    camPose[1] = t[1] + off[1] * k;
    camPose[2] = t[2] + off[2] * k;
  }
  function orbitTarget(cam){
    var A = window.__APP_DEBUG__;
    if (A && A.controls && A.controls.target) {
      return [A.controls.target.x, A.controls.target.y, A.controls.target.z];
    }
    return genericTarget(cam);
  }

  // ================= CSS-3D fallback (any page surface) =================
  var fallback = null;
  var fbStarted = false;

  function collectSurfaces(){
    var out = [];
    function push(root) {
      if (!root || !root.querySelectorAll) return;
      var list;
      try { list = root.querySelectorAll('canvas,iframe,video,spline-viewer,model-viewer'); } catch (e) { return; }
      for (var i = 0; i < list.length; i++) out.push(list[i]);
    }
    try {
      push(document);
      var all = document.querySelectorAll('*');
      var n = Math.min(all.length, 2000);
      for (var i = 0; i < n; i++) {
        var el = all[i];
        try { if (el && el.shadowRoot) push(el.shadowRoot); } catch (e) {}
      }
    } catch (e) {}
    return out;
  }

  function setupFallback(){
    var list = collectSurfaces();
    var best = null, area = 0, tag = '';
    for (var i = 0; i < list.length; i++) {
      var el = list[i];
      var a = (el.clientWidth || 0) * (el.clientHeight || 0);
      if (a > area) { area = a; best = el; tag = String(el.tagName || '').toLowerCase(); }
    }
    if (!best || area < 40000) return false;
    fallback = { el: best, tag: tag, yaw: 0, pitch: 0, panX: 0, panY: 0, zoom: 1 };
    if (camPose && isFinite(camPose[0])) {
      fallback.yaw = camPose[0] || 0;
      fallback.pitch = camPose[1] || 0;
      fallback.panX = camPose[2] || 0;
      fallback.panY = camPose[3] || 0;
      fallback.zoom = Math.max(1, camPose[4] || 1);
    }
    return true;
  }
  function startFallbackLoop(){
    if (fbStarted) return;
    fbStarted = true;
    var last = performance.now();
    (function tick(){
      if (mode !== 'fallback') return;
      var now = performance.now();
      var dt = Math.min(0.12, (now - last) / 1000) || 0.016;
      last = now;
      if (!adjust.on) stepOffsets(dt);
      applyFallbackTransform();
      origRAF(tick);
    })();
  }
  function clearFallback(){
    if (fallback && fallback.el) {
      try {
        fallback.el.style.transform = '';
        fallback.el.style.transformOrigin = '';
        fallback.el.style.willChange = '';
      } catch (e) {}
    }
    fallback = null;
  }
  function applyFallbackTransform(){
    if (!fallback || !fallback.el) return;
    var W = window.innerWidth || 1080, H = window.innerHeight || 1920;
    var yaw = fallback.yaw, pitch = fallback.pitch;
    var px = fallback.panX, py = fallback.panY;
    if (!adjust.on) {
      yaw += sy * 0.40;
      pitch += sp * 0.32;
      px -= sy * W * 0.05;
      py += sp * H * 0.04;
    }
    var z = Math.max(1, fallback.zoom) * 1.05;
    var st = fallback.el.style;
    st.transformOrigin = '50% 50%';
    st.transform = 'translate3d(' + px.toFixed(1) + 'px,' + py.toFixed(1) + 'px,0) scale(' + z.toFixed(3) +
                   ') perspective(1100px) rotateY(' + (-yaw).toFixed(4) + 'rad) rotateX(' + pitch.toFixed(4) + 'rad)';
    st.willChange = 'transform';
    camPose = [fallback.yaw, fallback.pitch, fallback.panX, fallback.panY, fallback.zoom, 0];
  }

  // ================= generic WebGL hook (works for bundled engines) =================
  var glHook = {
    names: (typeof WeakMap !== 'undefined') ? new WeakMap() : null,
    seen: false, hits: 0, poseYaw: 0, posePitch: 0, poseZoom: 1
  };
  var glLoop = false;
  var mRot = new Float32Array(16);
  var mTmp = new Float32Array(16);

  function classifyMatrix(name){
    var s = String(name).toLowerCase().replace(/[^a-z]/g, '');
    if (!s) return '';
    var proj = s.indexOf('projection') >= 0 || s.indexOf('proj') >= 0;
    var view = s.indexOf('view') >= 0 || s.indexOf('camera') >= 0;
    if (s.indexOf('mvp') >= 0) return '';
    if (proj && view) return '';
    if (proj) return 'proj';
    if (view) return 'view';
    return '';
  }

  function buildRot(yaw, pitch){
    var cy = Math.cos(-yaw), sy2 = Math.sin(-yaw);
    var cp = Math.cos(pitch), sp2 = Math.sin(pitch);
    // R = Ry(-yaw) * Rx(pitch), column-major
    mRot[0] = cy;        mRot[1] = 0;    mRot[2] = -sy2;    mRot[3] = 0;
    mRot[4] = sy2 * sp2; mRot[5] = cp;   mRot[6] = cy * sp2; mRot[7] = 0;
    mRot[8] = sy2 * cp;  mRot[9] = -sp2; mRot[10] = cy * cp; mRot[11] = 0;
    mRot[12] = 0; mRot[13] = 0; mRot[14] = 0; mRot[15] = 1;
  }
  function mulInto(out, a, b){
    for (var c = 0; c < 4; c++) {
      var b0 = b[c * 4], b1 = b[c * 4 + 1], b2 = b[c * 4 + 2], b3 = b[c * 4 + 3];
      for (var r = 0; r < 4; r++) {
        out[c * 4 + r] = a[r] * b0 + a[4 + r] * b1 + a[8 + r] * b2 + a[12 + r] * b3;
      }
    }
  }
  function liveYaw(){ return glHook.poseYaw + (adjust.on ? 0 : sy); }
  function livePitch(){ return glHook.posePitch + (adjust.on ? 0 : sp); }

  function installGLHooks(){
    var protos = [];
    try { if (window.WebGLRenderingContext && window.WebGLRenderingContext.prototype) protos.push(window.WebGLRenderingContext.prototype); } catch (e) {}
    try { if (window.WebGL2RenderingContext && window.WebGL2RenderingContext.prototype) protos.push(window.WebGL2RenderingContext.prototype); } catch (e) {}
    for (var i = 0; i < protos.length; i++) {
      (function (proto) {
        var gul = proto.getUniformLocation;
        if (gul && !gul.__mowu) {
          var wrappedGul = function (program, name) {
            var loc = gul.call(this, program, name);
            try { if (loc && glHook.names) glHook.names.set(loc, name); } catch (e) {}
            return loc;
          };
          wrappedGul.__mowu = true;
          proto.getUniformLocation = wrappedGul;
        }
        var um4 = proto.uniformMatrix4fv;
        if (um4 && !um4.__mowu) {
          var wrappedUm4 = function (loc, transpose, value) {
            try {
              var name = glHook.names ? glHook.names.get(loc) : null;
              if (name && value && value.length >= 16 && transpose === false) {
                var kind = classifyMatrix(name);
                if (kind) {
                  glHook.seen = true;
                  glHook.hits++;
                  if (mode === 'webgl') {
                    if (kind === 'proj') {
                      var z = glHook.poseZoom;
                      if (z && Math.abs(z - 1) > 1e-3) {
                        for (var i = 0; i < 16; i++) mTmp[i] = value[i];
                        mTmp[0] *= z; mTmp[5] *= z;
                        return um4.call(this, loc, transpose, mTmp);
                      }
                    } else {
                      var y = liveYaw(), p = livePitch();
                      if (Math.abs(y) > 1e-4 || Math.abs(p) > 1e-4) {
                        buildRot(y, p);
                        mulInto(mTmp, mRot, value);
                        return um4.call(this, loc, transpose, mTmp);
                      }
                    }
                  }
                }
              }
            } catch (e) {}
            return um4.apply(this, arguments);
          };
          wrappedUm4.__mowu = true;
          proto.uniformMatrix4fv = wrappedUm4;
        }
      })(protos[i]);
    }
  }

  // install as early as possible so the page's own getUniformLocation calls are recorded
  try { installGLHooks(); } catch (e) {}

  function startWebGLLoop(){
    if (glLoop) return;
    glLoop = true;
    var last = performance.now();
    (function tick(){
      if (mode !== 'webgl') return;
      var now = performance.now();
      var dt = Math.min(0.12, (now - last) / 1000) || 0.016;
      last = now;
      if (!adjust.on) stepOffsets(dt);
      camPose = [glHook.poseYaw, glHook.posePitch, 0, 0, glHook.poseZoom, 0];
      origRAF(tick);
    })();
  }

  // ================= small quaternion / vector math =================
  function clamp(v, a, b){ return v < a ? a : (v > b ? b : v); }
  function qAxis(ax, ay, az, ang){
    var s = Math.sin(ang / 2), n = Math.hypot(ax, ay, az) || 1;
    return [ax / n * s, ay / n * s, az / n * s, Math.cos(ang / 2)];
  }
  function qMul(a, b){
    return [
      a[3]*b[0] + a[0]*b[3] + a[1]*b[2] - a[2]*b[1],
      a[3]*b[1] - a[0]*b[2] + a[1]*b[3] + a[2]*b[0],
      a[3]*b[2] + a[0]*b[1] - a[1]*b[0] + a[2]*b[3],
      a[3]*b[3] - a[0]*b[0] - a[1]*b[1] - a[2]*b[2]
    ];
  }
  function qConj(a){ return [-a[0], -a[1], -a[2], a[3]]; }
  function qNorm(a){
    var l = Math.hypot(a[0], a[1], a[2], a[3]) || 1;
    return [a[0]/l, a[1]/l, a[2]/l, a[3]/l];
  }
  function qSlerp(a, b, t){
    var d = a[0]*b[0] + a[1]*b[1] + a[2]*b[2] + a[3]*b[3];
    var bb = b;
    if (d < 0) { bb = [-b[0], -b[1], -b[2], -b[3]]; d = -d; }
    if (d > 0.9995) {
      return qNorm([a[0] + (bb[0]-a[0])*t, a[1] + (bb[1]-a[1])*t,
                    a[2] + (bb[2]-a[2])*t, a[3] + (bb[3]-a[3])*t]);
    }
    var th = Math.acos(clamp(d, -1, 1)), s = Math.sin(th);
    var w1 = Math.sin((1-t)*th)/s, w2 = Math.sin(t*th)/s;
    return [a[0]*w1 + bb[0]*w2, a[1]*w1 + bb[1]*w2, a[2]*w1 + bb[2]*w2, a[3]*w1 + bb[3]*w2];
  }
  function rotVec(q, v){
    var p = qMul(qMul(q, [v[0], v[1], v[2], 0]), qConj(q));
    return [p[0], p[1], p[2]];
  }
  function cross(a, b){
    return [a[1]*b[2] - a[2]*b[1], a[2]*b[0] - a[0]*b[2], a[0]*b[1] - a[1]*b[0]];
  }
  function norm3(v){
    var l = Math.hypot(v[0], v[1], v[2]) || 1;
    return [v[0]/l, v[1]/l, v[2]/l];
  }

  // ================= gyro input =================
  var gyroState = { ok: false, yaw: 0, pitch: 0 };
  var resetReq = false;
  window.__resetGyroBase = function(){ resetReq = true; };
  var doQ = null;
  window.addEventListener('deviceorientation', function(e){
    if (e.alpha == null) return;
    var a = (e.alpha || 0) * Math.PI / 180;
    var b = (e.beta || 0) * Math.PI / 180;
    var g = (e.gamma || 0) * Math.PI / 180;
    doQ = qMul(qMul(qAxis(0, 0, 1, a), qAxis(1, 0, 0, b)), qAxis(0, 1, 0, g));
  }, true);
  var lastRead = 0, lastG = null;
  function readQuat(now){
    if (now - lastRead < 8) return lastG;
    lastRead = now;
    try {
      var n = window.Native;
      if (n && n.getGyro) {
        var s = String(n.getGyro() || '');
        if (s) {
          var p = s.split(',');
          var q = [+p[0], +p[1], +p[2], +p[3]];
          if (isFinite(q[0]) && isFinite(q[1]) && isFinite(q[2]) && isFinite(q[3])) { lastG = qNorm(q); return lastG; }
        }
      }
    } catch (e) {}
    lastG = doQ;
    return lastG;
  }

  // ================= gyro -> camera offsets =================
  var q0 = null, sy = 0, sp = 0, bigT = 0, pitchAxis = [1, 0, 0];
  function stepOffsets(dt){
    var now = performance.now();
    if (resetReq) { resetReq = false; q0 = null; sy = 0; sp = 0; bigT = 0; }
    var g = readQuat(now);
    if (!g) return false;
    var cur = g;
    if (!q0) {
      q0 = cur.slice();
      var n0 = rotVec(cur, [0, 0, 1]);
      var ax = cross([0, 0, 1], n0);
      pitchAxis = Math.hypot(ax[0], ax[1], ax[2]) > 0.12 ? norm3(ax) : [1, 0, 0];
    }
    var dq = qMul(cur, qConj(q0));
    if (dq[3] < 0) dq = [-dq[0], -dq[1], -dq[2], -dq[3]];
    var w = clamp(dq[3], -1, 1);
    var ang = 2 * Math.acos(w);
    var sh = Math.sqrt(Math.max(0, 1 - w * w));
    var rx = 0, ry = 0, rz = 0;
    if (sh > 1e-6) { rx = dq[0]/sh*ang; ry = dq[1]/sh*ang; rz = dq[2]/sh*ang; }

    if (cfg.autoRecenter && ang > 1.10) {
      bigT += dt;
      if (bigT > 1.2) {
        q0 = qSlerp(q0, cur, Math.min(0.5, dt * 2.2));
        if (ang < 0.30) bigT = 0;
      }
    } else {
      bigT = Math.max(0, bigT - dt * 0.5);
    }

    var yawRaw = rz;
    var pitchRaw = rx * pitchAxis[0] + ry * pitchAxis[1] + rz * pitchAxis[2];
    var yT = clamp(yawRaw, -0.75, 0.75) * cfg.yaw * 0.9;
    var pT = clamp(pitchRaw, -0.75, 0.75) * cfg.pitch * 0.7;
    if (cfg.invYaw) yT = -yT;
    if (cfg.invPitch) pT = -pT;
    if (Math.abs(yT) < 0.003) yT = 0;
    if (Math.abs(pT) < 0.003) pT = 0;

    var k = clamp(dt * 10, 0.05, 0.55);
    var ny = sy + (yT - sy) * k;
    var np = sp + (pT - sp) * k;
    var maxStep = dt * 3.0 + 0.004;
    sy = clamp(ny, sy - maxStep, sy + maxStep);
    sp = clamp(np, sp - maxStep, sp + maxStep);
    gyroState.ok = true; gyroState.yaw = sy; gyroState.pitch = sp;
    return true;
  }

  function beginFrame(cam, tgt){
    var now = performance.now();
    var dt = lastFrameT ? Math.min(0.12, (now - lastFrameT) / 1000) : 0.016;
    lastFrameT = now;
    lastCam = cam;
    if (camPose) {
      cam.position.set(camPose[0], camPose[1], camPose[2]);
      cam.lookAt(camPose[3], camPose[4], camPose[5]);
      tgt = [camPose[3], camPose[4], camPose[5]];
    } else if (!tgt) {
      tgt = genericTarget(cam);
    }
    if (!tgt) return null;
    var saved = {
      p: [cam.position.x, cam.position.y, cam.position.z],
      q: [cam.quaternion.x, cam.quaternion.y, cam.quaternion.z, cam.quaternion.w]
    };
    if (adjust.on) return saved;
    if (!stepOffsets(dt)) return saved;
    var off = [cam.position.x - tgt[0], cam.position.y - tgt[1], cam.position.z - tgt[2]];
    off = rotVec(qAxis(0, 1, 0, -(sy + parallax * 0.12)), off);
    off = rotVec(qAxis(1, 0, 0, sp), off);
    cam.position.set(tgt[0] + off[0], tgt[1] + off[1], tgt[2] + off[2]);
    cam.lookAt(tgt[0], tgt[1], tgt[2]);
    return saved;
  }
  function endFrame(cam, saved){
    if (!saved) return;
    cam.position.set(saved.p[0], saved.p[1], saved.p[2]);
    cam.quaternion.set(saved.q[0], saved.q[1], saved.q[2], saved.q[3]);
  }
  var lastFrameT = 0;
  function genericTarget(cam){
    var d = [0, 0, -1];
    try {
      var V = cam.position.constructor;
      var v = new V();
      cam.getWorldDirection(v);
      d = [v.x, v.y, v.z];
    } catch (e) {}
    var radius = Math.hypot(cam.position.x, cam.position.y, cam.position.z);
    var dist = clamp(radius * 0.45, 4, 60);
    return [cam.position.x + d[0]*dist, cam.position.y + d[1]*dist, cam.position.z + d[2]*dist];
  }

  // ================= renderer / mode detection =================
  var R = null, mode = 'none';
  function findRenderer(){
    try {
      for (var k in window) {
        var v;
        try { v = window[k]; } catch (e) { continue; }
        if (v && v.isWebGLRenderer) return v;
      }
    } catch (e) {}
    var seen = [];
    function scan(obj, depth){
      if (!obj || (typeof obj !== 'object' && typeof obj !== 'function')) return null;
      if (depth > 2 || seen.length > 500) return null;
      for (var s0 = 0; s0 < seen.length; s0++) if (seen[s0] === obj) return null;
      seen.push(obj);
      var keys;
      try { keys = Object.keys(obj); } catch (e) { return null; }
      for (var i = 0; i < keys.length && i < 80; i++) {
        var w;
        try { w = obj[keys[i]]; } catch (e) { continue; }
        if (!w || (typeof w !== 'object' && typeof w !== 'function')) continue;
        if (w.isWebGLRenderer) return w;
        if (depth < 2) {
          var r = scan(w, depth + 1);
          if (r) return r;
        }
      }
      return null;
    }
    var names = ['THREE', 'app', 'APP', 'App', 'scene', 'world', 'viewer', 'view', 'engine', 'game',
                 'main', 'demo', 'renderer', 'three', 'gl', 'stage', 'viz', 'model', 'art', 'experience'];
    for (var i = 0; i < names.length; i++) {
      try {
        var rr = scan(window[names[i]], 0);
        if (rr) return rr;
      } catch (e) {}
    }
    return null;
  }
  function applyPixelRatio(){
    if (!R || !R.setPixelRatio) return;
    try {
      R.setPixelRatio(quality.cur);
      R.setSize(window.innerWidth, window.innerHeight, false);
    } catch (e) {}
  }
  var genericPatched = false;
  function patchProto(proto){
    if (!proto || typeof proto.render !== 'function' || proto.render.__mowu) return genericPatched;
    var orig = proto.render;
    var wrapped = function(scene, camera){
      if (this && this.isWebGLRenderer) R = this;
      if (mode !== 'generic' && mode !== 'hoshi') {
        mode = 'generic';
        clearFallback();
        try { quality.cur = quality.target; applyPixelRatio(); } catch (e) {}
      }
      if (camera && camera.isCamera && camera.position && camera.quaternion) {
        var saved = beginFrame(camera, null);
        var ret = orig.apply(this, arguments);
        endFrame(camera, saved);
        return ret;
      }
      return orig.apply(this, arguments);
    };
    wrapped.__mowu = true;
    proto.render = wrapped;
    genericPatched = true;
    return true;
  }
  function patchThreeGlobal(){
    var T = window.THREE;
    if (T && T.WebGLRenderer && T.WebGLRenderer.prototype) return patchProto(T.WebGLRenderer.prototype);
    return false;
  }
  function installHoshi(){
    var A = window.__APP_DEBUG__;
    var cam = A.camera, ctr = A.controls, rend = A.renderer;
    if (ctr) {
      try {
        ctr.autoRotate = false;
        var origUpdate = ctr.update.bind(ctr);
        ctr.update = function(){ ctr.autoRotate = false; origUpdate(); };
      } catch (e) {}
    }
    var orig = rend.render.bind(rend);
    rend.render = function(scene, camera){
      var tgt = ctr ? [ctr.target.x, ctr.target.y, ctr.target.z] : null;
      var saved = beginFrame(cam, tgt);
      orig(scene, camera);
      endFrame(cam, saved);
    };
    R = rend;
  }
  function tryHook(){
    if (mode === 'hoshi' || mode === 'generic') return true;
    var A = window.__APP_DEBUG__;
    if (A && A.ready && A.renderer && A.camera) {
      mode = 'hoshi';
      installHoshi();
      quality.cur = quality.target;
      applyPixelRatio();
      return true;
    }
    var r = findRenderer();
    if (r) {
      mode = 'generic';
      clearFallback();
      R = r;
      patchProto(Object.getPrototypeOf(r));
      quality.cur = quality.target;
      applyPixelRatio();
      return true;
    }
    patchThreeGlobal();
    return false;
  }

  // ================= adaptive quality =================
  setInterval(function(){
    if (mode === 'none' || !R || !quality.auto) return;
    if (fpsNow <= 0) return;
    var next = quality.cur;
    var floor = Math.max(0.6, quality.target * 0.45);
    if (fpsNow < 50 && quality.cur > floor) next = Math.max(floor, quality.cur * 0.92);
    else if (fpsNow > 57 && quality.cur < quality.target) next = Math.min(quality.target, quality.cur * 1.03);
    if (Math.abs(next - quality.cur) > 0.001) {
      quality.cur = next;
      applyPixelRatio();
    }
  }, 1500);

  // ================= stats overlay =================
  var statsEl = null, statsTimer = 0;
  function updateStats(){
    if (!statsEl) return;
    var info = null, calls = 0, tris = 0, pr = 0;
    try {
      if (R) {
        info = R.info && R.info.render ? R.info.render : null;
        calls = info ? info.calls : 0;
        tris = info ? info.triangles : 0;
        pr = R.getPixelRatio ? R.getPixelRatio() : 0;
      }
    } catch (e) {}
    var t = 'fps=' + Math.round(fpsNow) + ' calls=' + calls + ' tris=' + tris + '\n' +
            'pr=' + (Math.round(pr * 100) / 100) + ' buf=' +
            (R && R.domElement ? (R.domElement.width + 'x' + R.domElement.height) : '?') +
            ' mode=' + mode + (fallback ? (' fb=' + fallback.tag) : '') +
            (glHook.seen ? (' gl=' + glHook.hits) : '') + '\n' +
            'gyro=' + (gyroState.ok
              ? (gyroState.yaw * 57.3).toFixed(1) + ',' + (gyroState.pitch * 57.3).toFixed(1) + '°'
              : 'none');
    statsEl.textContent = t;
  }
  function setStats(on){
    if (on) {
      if (statsEl) return;
      statsEl = document.createElement('div');
      statsEl.style.cssText = 'position:fixed;left:0;top:0;z-index:2147483647;background:rgba(0,0,0,.55);color:#7CFC00;font:11px/1.27 monospace;padding:3px 5px;white-space:pre;pointer-events:none';
      (document.body || document.documentElement).appendChild(statsEl);
      statsTimer = setInterval(updateStats, 500);
    } else {
      if (statsTimer) { clearInterval(statsTimer); statsTimer = 0; }
      if (statsEl && statsEl.parentNode) statsEl.parentNode.removeChild(statsEl);
      statsEl = null;
    }
  }
  window.__setStats = setStats;
  window.__toggleStats = function(){ setStats(!statsEl); };
  if (search.indexOf('stats=1') >= 0) setStats(true);

  // ================= boot =================
  var bootStart = performance.now();
  function boot(){
    try { installGLHooks(); } catch (e) {}
    if (mode !== 'none') {
      if (isWall) window.__setFpsCap(60);
      return;
    }
    if (tryHook()) {
      if (isWall) window.__setFpsCap(60);
      return;
    }
    var waited = performance.now() - bootStart;
    if (glHook.seen) {
      mode = 'webgl';
      startWebGLLoop();
      if (isWall) window.__setFpsCap(60);
      return;
    }
    if (waited > 2500 && !fallback) {
      if (setupFallback()) {
        mode = 'fallback';
        applyFallbackTransform();
        startFallbackLoop();
        if (isWall) window.__setFpsCap(60);
        return;
      }
    }
    if (waited > 60000) return;
    setTimeout(boot, 150);
  }
  if (document.readyState === 'complete') boot(); else window.addEventListener('load', boot);
})();
