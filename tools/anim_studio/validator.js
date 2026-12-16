// Exact mirror of com.soulmate.core.anim.PoseBuffer.clampSafeBounds()
window.SoulMateValidator = (() => {
  const MAX_ROT = 3.15;
  const MAX_POS = 3.0;

  function validateClip(clip) {
    const warnings = [];
    if (!clip || typeof clip !== "object") {
      return ["Invalid clip object"];
    }
    if (!(clip.duration > 0.05 && clip.duration <= 30)) {
      warnings.push("Duration should be within 0.05..30s");
    }
    const bones = clip.bones || {};
    for (const [bone, frames] of Object.entries(bones)) {
      if (!Array.isArray(frames)) continue;
      for (const kf of frames) {
        const rot = kf.rot || [0, 0, 0];
        const pos = kf.pos || [0, 0, 0];
        for (let i = 0; i < 3; i++) {
          if (Math.abs(rot[i] || 0) > MAX_ROT) {
            warnings.push(`${bone}@${kf.time}s: rot[${i}] exceeds ±${MAX_ROT}`);
          }
          if (Math.abs(pos[i] || 0) > MAX_POS) {
            warnings.push(`${bone}@${kf.time}s: pos[${i}] exceeds ±${MAX_POS}px`);
          }
        }
      }
    }
    return warnings;
  }

  return { validateClip };
})();
