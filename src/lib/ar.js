// Geometry and drawing for AR measuring. Positions are { x, y, z } in metres in
// the AR session's own space, so distances are real and need no calibration.

export function distanceMm(a, b) {
  return Math.hypot(b.x - a.x, b.y - a.y, b.z - a.z) * 1000;
}

// Column-major 4x4 multiply, as WebXR and WebGL use.
export function multiply(a, b) {
  const out = new Float32Array(16);
  for (let col = 0; col < 4; col += 1) {
    for (let row = 0; row < 4; row += 1) {
      let sum = 0;
      for (let k = 0; k < 4; k += 1) sum += a[k * 4 + row] * b[col * 4 + k];
      out[col * 4 + row] = sum;
    }
  }
  return out;
}

export function toClip(m, p) {
  return {
    x: m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
    y: m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
    w: m[3] * p.x + m[7] * p.y + m[11] * p.z + m[15],
  };
}

const NEAR_W = 0.01;

// Projects a line, cutting off any part behind the camera. Null if all of it is.
export function projectLine(m, a, b) {
  let from = toClip(m, a);
  let to = toClip(m, b);
  if (from.w < NEAR_W && to.w < NEAR_W) return null;
  const cut = (inside, outside) => {
    const t = (inside.w - NEAR_W) / (inside.w - outside.w);
    return {
      x: inside.x + (outside.x - inside.x) * t,
      y: inside.y + (outside.y - inside.y) * t,
      w: NEAR_W,
    };
  };
  if (from.w < NEAR_W) from = cut(to, from);
  if (to.w < NEAR_W) to = cut(from, to);
  return [
    { x: from.x / from.w, y: from.y / from.w },
    { x: to.x / to.w, y: to.y / to.w },
  ];
}

export function projectPoint(m, p) {
  const clip = toClip(m, p);
  return clip.w < NEAR_W ? null : { x: clip.x / clip.w, y: clip.y / clip.w };
}

const VERTEX = "attribute vec2 p; void main() { gl_Position = vec4(p, 0.0, 1.0); }";
const FRAGMENT = "precision mediump float; uniform vec4 c; void main() { gl_FragColor = c; }";

// Flat shapes in screen space, drawn in the same frame as the camera image so
// they do not lag behind it.
export function createRenderer(gl) {
  const program = gl.createProgram();
  for (const [type, source] of [
    [gl.VERTEX_SHADER, VERTEX],
    [gl.FRAGMENT_SHADER, FRAGMENT],
  ]) {
    const shader = gl.createShader(type);
    gl.shaderSource(shader, source);
    gl.compileShader(shader);
    gl.attachShader(program, shader);
  }
  gl.linkProgram(program);
  const position = gl.getAttribLocation(program, "p");
  const color = gl.getUniformLocation(program, "c");
  const buffer = gl.createBuffer();
  let width = 1;
  let height = 1;

  const fill = (vertices, rgba) => {
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array(vertices), gl.DYNAMIC_DRAW);
    gl.uniform4fv(color, rgba);
    gl.drawArrays(gl.TRIANGLE_STRIP, 0, vertices.length / 2);
  };

  return {
    begin(viewport) {
      width = viewport.width;
      height = viewport.height;
      gl.viewport(viewport.x, viewport.y, width, height);
      gl.useProgram(program);
      gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
      gl.enableVertexAttribArray(position);
      gl.vertexAttribPointer(position, 2, gl.FLOAT, false, 0, 0);
    },
    line(a, b, thickness, rgba) {
      const dx = (b.x - a.x) * width;
      const dy = (b.y - a.y) * height;
      const length = Math.hypot(dx, dy);
      if (length < 1e-3) return;
      const nx = ((-dy / length) * thickness) / width;
      const ny = ((dx / length) * thickness) / height;
      fill([a.x + nx, a.y + ny, a.x - nx, a.y - ny, b.x + nx, b.y + ny, b.x - nx, b.y - ny], rgba);
    },
    // A disc when inner is 0. Radii are in pixels.
    ring(center, inner, outer, rgba) {
      const vertices = [];
      for (let i = 0; i <= 32; i += 1) {
        const angle = (i / 32) * Math.PI * 2;
        for (const radius of [outer, inner]) {
          vertices.push(
            center.x + (Math.cos(angle) * radius * 2) / width,
            center.y + (Math.sin(angle) * radius * 2) / height
          );
        }
      }
      fill(vertices, rgba);
    },
  };
}
