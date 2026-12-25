package com.designsbyvaibhav.camera

// The viewfinder's version of Develop.kt, in steps: the camera picture, smaller and smaller copies of
// it for the soft lens and the glow, then everything together with the film look.
object Shaders {
    const val VERTEX = """
attribute vec2 at;
varying vec2 uv;
void main() { uv = at * .5 + .5; gl_Position = vec4(at, 0., 1.); }
"""

    // crop: the part of the upright picture to show. turn: for screens that aren't in their natural position
    const val CAMERA = """
#extension GL_OES_EGL_image_external : require
precision highp float;
varying vec2 uv;
uniform samplerExternalOES tex;
uniform mat4 st;
uniform vec4 crop;
uniform vec2 turn;
void main() {
  vec2 p = crop.xy + uv * crop.zw - .5;
  p = vec2(p.x * turn.x + p.y * turn.y, p.y * turn.x - p.x * turn.y) + .5;
  gl_FragColor = vec4(texture2D(tex, (st * vec4(p, 0., 1.)).xy).rgb, 1.);
}
"""

    // four samples, so that nothing is skipped when making it up to four times smaller
    const val SHRINK = """
precision highp float;
varying vec2 uv;
uniform sampler2D tex;
uniform vec2 px;
uniform float squared;
void main() {
  vec2 q = px * .25;
  vec3 c = (texture2D(tex, uv + q).rgb + texture2D(tex, uv - q).rgb + texture2D(tex, uv + vec2(q.x, -q.y)).rgb + texture2D(tex, uv + vec2(-q.x, q.y)).rgb) * .25;
  gl_FragColor = vec4(mix(c, c * c, squared), 1.);
}
"""

    // box: the photo square in the viewfinder (x, y from the top, and its size), as parts of its size
    // split: between these two, from left to right, the second film shows
    const val FILM = """
precision highp float;
varying vec2 uv;
uniform sampler2D scene, low, glow, noise;
uniform vec4 box;
uniform vec2 split, shift;
uniform vec3 blacks[2], whites[2], leaks[2];
uniform vec3 look[2];
uniform vec4 lens;
uniform vec2 grain;
vec3 film(vec3 c, vec2 q, vec3 black, vec3 white, vec3 leak, vec3 k) {
  vec2 d = q - .5; float r = min(dot(d, d), .6);
  float l = dot(c, vec3(.3, .59, .11));
  c = clamp((l + (c - l) * k.x) * (1. - k.y * (r * r * 4. + r * .5)), 0., 1.);
  c = mix(c, c * c * (3. - 2. * c), lens.z);
  c = black + (white - black) * c;
  float m = dot(c, vec3(.3, .59, .11));
  float n = (texture2D(noise, q * grain.y + shift).r - .5) * 3.;
  c = clamp(c + n * grain.x * (.45 + 2.2 * m * (1. - m)), 0., 1.);
  float far = min(1., length(q - vec2(.08, 0.)) / .75);
  return mix(c, mix(leak, vec3(1.), far), k.z * (1. - far));
}
void main() {
  vec2 q = (vec2(uv.x, 1. - uv.y) - box.xy) / box.zw;
  vec3 c = mix(texture2D(scene, uv).rgb, texture2D(low, uv).rgb, lens.x);
  c += lens.y * texture2D(glow, uv).rgb * (1. - c);
  if (uv.x >= split.x && uv.x < split.y) c = film(c, q, blacks[1], whites[1], leaks[1], look[1]);
  else c = film(c, q, blacks[0], whites[0], leaks[0], look[0]);
  gl_FragColor = vec4(c, 1.);
}
"""
}
