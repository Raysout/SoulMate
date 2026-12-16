// Zero-dependency 3D wireframe/shaded Minecraft 64x64 humanoid rig renderer
window.SoulMateRig3D = (() => {
  function rotateVec(v, rx, ry, rz) {
    let [x, y, z] = v;
    // X
    let cy = Math.cos(rx), sy = Math.sin(rx);
    [y, z] = [y * cy - z * sy, y * sy + z * cy];
    // Y
    cy = Math.cos(ry); sy = Math.sin(ry);
    [x, z] = [x * cy + z * sy, -x * sy + z * cy];
    // Z
    cy = Math.cos(rz); sy = Math.sin(rz);
    [x, y] = [x * cy - y * sy, x * sy + y * cy];
    return [x, y, z];
  }

  function boxVerts(w, h, d, ox, oy, oz) {
    const x0 = ox, x1 = ox + w, y0 = oy, y1 = oy + h, z0 = oz, z1 = oz + d;
    return [
      [x0,y0,z0],[x1,y0,z0],[x1,y1,z0],[x0,y1,z0],
      [x0,y0,z1],[x1,y0,z1],[x1,y1,z1],[x0,y1,z1]
    ];
  }

  const FACES = [[0,1,2,3],[4,5,6,7],[0,1,5,4],[2,3,7,6],[0,3,7,4],[1,2,6,5]];

  function render(ctx, width, height, pose, opts) {
    ctx.clearRect(0, 0, width, height);
    const yaw = opts.camYaw || 0.45;
    const pitch = opts.camPitch || -0.18;
    const scale = 11.5;
    const armW = opts.slim ? 3 : 4;

    const parts = [
      { name: "left_leg",  pivot:[ 2, 12, 0], box:[-2,  0, -2, 4, 12, 4], color:"#3c5170" },
      { name: "right_leg", pivot:[-2, 12, 0], box:[-2,  0, -2, 4, 12, 4], color:"#3c5170" },
      { name: "body",      pivot:[ 0,  0, 0], box:[-4,  0, -2, 8, 12, 4], color: opts.armor ? "#7e8a99" : "#4a6fa5" },
      { name: "left_arm",  pivot:[ 4 + armW/2, 2, 0], box:[-armW/2, -2, -2, armW, 12, 4], color:"#c99b7b" },
      { name: "right_arm", pivot:[-(4 + armW/2), 2, 0], box:[-armW/2, -2, -2, armW, 12, 4], color:"#c99b7b" },
      { name: "head",      pivot:[ 0,  0, 0], box:[-4, -8, -4, 8,  8, 8], color:"#dfb190" }
    ];
    if (opts.female) {
      parts.push({ name: "body", pivot:[0, 0, 0], box:[-3.5, 2.0, -3.4, 7, 3.5, 1.8], color: opts.armor ? "#8d99a8" : "#567eb8" });
    }

    const polys = [];
    for (const part of parts) {
      const tr = pose[part.name] || { rot:[0,0,0], pos:[0,0,0] };
      const [bx, by, bz, bw, bh, bd] = part.box;
      const verts = boxVerts(bw, bh, bd, bx, by, bz).map(v => {
        const rv = rotateVec(v, tr.rot[0], tr.rot[1], tr.rot[2]);
        const wx = rv[0] + part.pivot[0] + tr.pos[0];
        const wy = rv[1] + part.pivot[1] + tr.pos[1] - 10;
        const wz = rv[2] + part.pivot[2] + tr.pos[2];
        return rotateVec([wx, wy, wz], pitch, yaw, 0);
      });
      for (const f of FACES) {
        const pts = f.map(i => verts[i]);
        const avgZ = pts.reduce((s, p) => s + p[2], 0) / 4;
        polys.push({ pts, avgZ, color: part.color, selected: part.name === opts.selectedBone });
      }
    }
    polys.sort((a, b) => a.avgZ - b.avgZ);

    for (const poly of polys) {
      ctx.beginPath();
      poly.pts.forEach((p, idx) => {
        const sx = width / 2 + p[0] * scale;
        const sy = height / 2 + p[1] * scale;
        if (idx === 0) ctx.moveTo(sx, sy); else ctx.lineTo(sx, sy);
      });
      ctx.closePath();
      ctx.fillStyle = poly.color;
      ctx.fill();
      ctx.strokeStyle = poly.selected ? "#e6b84c" : "#151a22";
      ctx.lineWidth = poly.selected ? 1.5 : 0.8;
      ctx.stroke();
    }
  }

  return { render };
})();
