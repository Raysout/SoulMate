(() => {
  const canvas = document.getElementById("rig-canvas");
  const ctx = canvas.getContext("2d");

  let clip = {
    duration: 1.2,
    looping: true,
    layer: "UPPER_BODY",
    blendIn: 0.15,
    blendOut: 0.20,
    bones: {
      right_arm: [
        { time: 0.0, rot: [-2.35, 0, 0.15], pos: [0, 0, 0], easing: "ease_in_out" },
        { time: 0.6, rot: [-2.55, 0, 0.55], pos: [0, 0, 0], easing: "ease_in_out" },
        { time: 1.2, rot: [-2.35, 0, 0.15], pos: [0, 0, 0], easing: "ease_in_out" }
      ],
      head: [
        { time: 0.0, rot: [0, 0, 0.08], pos: [0, 0, 0], easing: "ease_in_out" },
        { time: 0.6, rot: [-0.05, 0, -0.06], pos: [0, 0, 0], easing: "ease_in_out" },
        { time: 1.2, rot: [0, 0, 0.08], pos: [0, 0, 0], easing: "ease_in_out" }
      ]
    }
  };

  let curTime = 0, playing = true, lastMs = performance.now();
  let opts = { slim: false, armor: false, female: false, camYaw: 0.45, camPitch: -0.18, selectedBone: "right_arm" };
  let dragging = false, dragX = 0, dragY = 0;

  const $ = id => document.getElementById(id);

  function sampleBone(frames, t) {
    if (!frames || !frames.length) return { rot:[0,0,0], pos:[0,0,0] };
    if (frames.length === 1 || t <= frames[0].time) return { rot:[...frames[0].rot], pos:[...(frames[0].pos||[0,0,0])] };
    const last = frames[frames.length - 1];
    if (t >= last.time) return { rot:[...last.rot], pos:[...(last.pos||[0,0,0])] };
    for (let i = 0; i < frames.length - 1; i++) {
      const a = frames[i], b = frames[i + 1];
      if (t >= a.time && t <= b.time) {
        const u = Math.max(0, Math.min(1, (t - a.time) / Math.max(0.0001, b.time - a.time)));
        const e = u * u * (3 - 2 * u);
        const pa = a.pos || [0,0,0], pb = b.pos || [0,0,0];
        return {
          rot: [0,1,2].map(k => a.rot[k] + (b.rot[k] - a.rot[k]) * e),
          pos: [0,1,2].map(k => pa[k] + (pb[k] - pa[k]) * e)
        };
      }
    }
    return { rot:[...last.rot], pos:[...(last.pos||[0,0,0])] };
  }

  function samplePose(t) {
    const pose = {};
    for (const b of ["head","body","right_arm","left_arm","right_leg","left_leg"]) {
      pose[b] = sampleBone(clip.bones[b], t);
    }
    return pose;
  }

  function refreshValidator() {
    const warns = window.SoulMateValidator.validateClip(clip);
    const box = $("validation-box");
    if (!warns.length) {
      box.className = "";
      box.textContent = "✓ All bones within PoseBuffer.clampSafeBounds()";
    } else {
      box.className = "warn";
      box.textContent = "⚠ " + warns.slice(0, 3).join(" | ");
    }
  }

  function syncSlidersFromPose() {
    const tr = sampleBone(clip.bones[opts.selectedBone], curTime);
    $("rx").value = tr.rot[0]; $("rx-v").textContent = tr.rot[0].toFixed(2);
    $("ry").value = tr.rot[1]; $("ry-v").textContent = tr.rot[1].toFixed(2);
    $("rz").value = tr.rot[2]; $("rz-v").textContent = tr.rot[2].toFixed(2);
    $("py").value = tr.pos[1]; $("py-v").textContent = tr.pos[1].toFixed(2);
  }

  function upsertKeyframe() {
    const b = opts.selectedBone;
    if (!clip.bones[b]) clip.bones[b] = [];
    const rot = [+$("rx").value, +$("ry").value, +$("rz").value].map(v => +v.toFixed(3));
    const pos = [0, +$("py").value, 0].map(v => +v.toFixed(3));
    const t = +curTime.toFixed(2);
    const existing = clip.bones[b].find(k => Math.abs(k.time - t) < 0.03);
    if (existing) { existing.rot = rot; existing.pos = pos; }
    else {
      clip.bones[b].push({ time: t, rot, pos, easing: "ease_in_out" });
      clip.bones[b].sort((a, c) => a.time - c.time);
    }
    refreshValidator();
  }

  // Controls
  ["rx","ry","rz","py"].forEach(id => $(id).addEventListener("input", () => {
    $(id + "-v").textContent = (+$(id).value).toFixed(2);
    upsertKeyframe();
  }));
  $("bone-select").addEventListener("change", e => { opts.selectedBone = e.target.value; syncSlidersFromPose(); });
  $("time-slider").addEventListener("input", e => { curTime = +e.target.value; playing = false; $("btn-play").textContent = "▶ Play"; syncSlidersFromPose(); });
  $("btn-play").addEventListener("click", () => { playing = !playing; $("btn-play").textContent = playing ? "⏸ Pause" : "▶ Play"; });
  $("btn-add-kf").addEventListener("click", upsertKeyframe);
  $("btn-del-kf").addEventListener("click", () => {
    const arr = clip.bones[opts.selectedBone];
    if (arr && arr.length > 1) {
      const idx = arr.findIndex(k => Math.abs(k.time - curTime) < 0.05);
      if (idx >= 0) arr.splice(idx, 1);
      refreshValidator();
    }
  });
  $("btn-slim").addEventListener("click", () => { opts.slim = !opts.slim; $("btn-slim").textContent = "Model: " + (opts.slim ? "Slim" : "Wide"); });
  $("btn-armor").addEventListener("click", () => { opts.armor = !opts.armor; $("btn-armor").textContent = "Armor: " + (opts.armor ? "ON" : "OFF"); });
  $("btn-female").addEventListener("click", () => { opts.female = !opts.female; $("btn-female").textContent = "Female Chest: " + (opts.female ? "ON" : "OFF"); });
  $("btn-lock-y").addEventListener("click", () => {
    const bodyFrames = clip.bones.body || [];
    for (const kf of bodyFrames) {
      const py = (kf.pos && kf.pos[1]) || 0;
      for (const b of ["head","right_arm","left_arm"]) {
        if (!clip.bones[b]) clip.bones[b] = [{ time: kf.time, rot:[0,0,0], pos:[0,py,0], easing:"ease_in_out" }];
        const match = clip.bones[b].find(k => Math.abs(k.time - kf.time) < 0.03);
        if (match) { match.pos = [0, py, 0]; }
      }
    }
    refreshValidator();
  });
  $("clip-layer").addEventListener("change", e => clip.layer = e.target.value);
  $("clip-dur").addEventListener("change", e => { clip.duration = Math.max(0.1, +e.target.value); $("time-slider").max = clip.duration; });
  $("clip-bi").addEventListener("change", e => clip.blendIn = Math.max(0, +e.target.value));
  $("clip-bo").addEventListener("change", e => clip.blendOut = Math.max(0, +e.target.value));
  $("clip-loop").addEventListener("change", e => clip.looping = e.target.checked);
  $("btn-export").addEventListener("click", () => { $("json-io").value = JSON.stringify(clip, null, 2); });
  $("btn-import").addEventListener("click", () => {
    try {
      clip = JSON.parse($("json-io").value);
      $("clip-dur").value = clip.duration || 1.2;
      $("time-slider").max = clip.duration || 1.2;
      $("clip-layer").value = clip.layer || "UPPER_BODY";
      refreshValidator(); syncSlidersFromPose();
    } catch (err) { alert("Invalid JSON: " + err.message); }
  });
  $("btn-download").addEventListener("click", () => {
    const blob = new Blob([JSON.stringify(clip, null, 2)], { type: "application/json" });
    const a = document.createElement("a");
    a.href = URL.createObjectURL(blob); a.download = "custom_clip.json"; a.click();
  });

  canvas.addEventListener("mousedown", e => { dragging = true; dragX = e.clientX; dragY = e.clientY; });
  window.addEventListener("mouseup", () => dragging = false);
  window.addEventListener("mousemove", e => {
    if (!dragging) return;
    opts.camYaw += (e.clientX - dragX) * 0.01;
    opts.camPitch = Math.max(-1.2, Math.min(1.2, opts.camPitch + (e.clientY - dragY) * 0.01));
    dragX = e.clientX; dragY = e.clientY;
  });

  function loop(now) {
    const dt = Math.min(0.1, (now - lastMs) / 1000);
    lastMs = now;
    if (playing) {
      curTime += dt;
      if (curTime > clip.duration) curTime = clip.looping ? curTime % clip.duration : clip.duration;
      $("time-slider").value = curTime;
    }
    $("time-val").textContent = curTime.toFixed(2) + "s";
    window.SoulMateRig3D.render(ctx, canvas.width, canvas.height, samplePose(curTime), opts);
    requestAnimationFrame(loop);
  }

  $("json-io").value = JSON.stringify(clip, null, 2);
  refreshValidator();
  syncSlidersFromPose();
  requestAnimationFrame(loop);
})();
