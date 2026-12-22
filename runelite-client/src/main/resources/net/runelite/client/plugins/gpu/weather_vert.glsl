/*
 * Copyright (c) 2026, OldBlood
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
#version 330

// Real Weather (WeatherPass): rain streaks, snowflakes, splashes and hail, one instanced quad each, as the
// browser client's WEATHER_PARTICLE_VERTEX (realweather/webgl/WeatherShaders.ts). Positions are scene
// positions in local units (128 a tile, y down); the browser's pixel sizes are per tile of depth, so depth
// is turned into tiles first. mode 1 and 2 draw one quad over the whole viewport instead (the scene's
// weather light, and a lightning flash).

layout(location = 0) in vec2 corner;
layout(location = 1) in vec4 center; // position, alpha
layout(location = 2) in vec4 fall;   // motion (local units a second), shape

uniform mat4 weatherView;
uniform mat4 weatherProj;
uniform vec2 targetSize;
uniform int mode;

out vec2 fUv;
out float fAlpha;
flat out float fShape;

vec4 stroke(vec4 start, vec4 end, vec2 c, float width) {
  vec2 delta = (end.xy / max(end.w, 1.0) - start.xy / max(start.w, 1.0)) * targetSize;
  vec2 normal = vec2(-delta.y, delta.x) / max(length(delta), 0.001);
  vec4 position = c.y < 0.0 ? start : end;
  position.xy += normal * (c.x * width) * position.w / targetSize;
  return position;
}

void main() {
  fUv = corner;
  fAlpha = center.w;
  fShape = fall.w;
  if (mode != 0) {
    gl_Position = vec4(corner, 0.0, 1.0);
    return;
  }
  mat4 viewProj = weatherProj * weatherView;
  vec4 c = viewProj * vec4(center.xyz, 1.0);
  float depth = c.w / 128.0; // tiles
  if (depth <= 0.08) {
    gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
    return;
  }
  vec4 position = c;
  if (fall.w > 3.0) {
    // hail: a tumbling pellet
    float seed = (fall.w - 3.1) / 0.8;
    float angle = seed * 6.283185;
    vec2 axis = vec2(cos(angle), sin(angle));
    float size = clamp(39.0 / depth, 1.25, 3.6) * mix(0.76, 1.18, fract(seed * 23.79));
    vec2 pixels = (axis * corner.x + vec2(-axis.y, axis.x) * corner.y) * size;
    position.xy += pixels * c.w * (2.0 / targetSize);
    fAlpha *= smoothstep(0.9, 2.8, depth);
  } else if (fall.w >= 2.0) {
    // splash: a small crown where the drop landed
    float age = fall.w - 2.0;
    float size = clamp(30.0 / depth, 1.0, 4.0) * (0.6 + age * 0.9);
    position.xy += corner * vec2(size, size * 0.6) * c.w * (2.0 / targetSize);
    fAlpha *= smoothstep(0.6, 2.0, depth);
  } else if (fall.w >= 1.0) {
    // snowflake: stretched along its fall when the snow is blowing
    float seed = (fall.w - 1.0) * 2.0;
    float size = clamp(41.0 / depth, 1.2, 3.45) * (0.72 + fract(seed * 23.79) * 0.24);
    vec4 projectedFall = viewProj * vec4(fall.xyz, 0.0);
    vec2 f = (projectedFall.xy - c.xy / c.w * projectedFall.w) * targetSize;
    vec2 axis = length(f) > 0.001 ? normalize(f) : vec2(0.0, 1.0);
    vec2 perpendicular = vec2(-axis.y, axis.x);
    vec2 pixels = (perpendicular * corner.x + axis * corner.y) * size;
    position.xy += pixels * c.w * (2.0 / targetSize);
    fAlpha *= smoothstep(0.6, 2.4, depth);
  } else {
    // rain: a thin streak along the drop's motion
    vec4 tail = viewProj * vec4(center.xyz - fall.xyz * 0.038, 1.0);
    if (tail.w <= 1.0) {
      gl_Position = vec4(0.0, 0.0, -2.0, 1.0);
      return;
    }
    position = stroke(tail, c, corner, 1.4);
  }
  gl_Position = position;
}
