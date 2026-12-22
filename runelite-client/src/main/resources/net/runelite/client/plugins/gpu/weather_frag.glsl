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

// Real Weather (WeatherPass): the browser's WEATHER_PARTICLE_FRAGMENT for rain, snow, splashes and hail;
// mode 1 is the scene's weather light (multiplied in), mode 2 a lightning flash (added).

in vec2 fUv;
in float fAlpha;
flat in float fShape;

uniform vec3 light;
uniform vec4 fill;
uniform int mode;

out vec4 FragColor;

void main() {
  if (mode != 0) {
    FragColor = fill;
    return;
  }
  float strength;
  vec3 color;
  if (fShape > 3.0) {
    float edge = max(max(abs(fUv.x) * 1.04, abs(fUv.y) * 1.12), abs(fUv.x) * 0.72 + abs(fUv.y + fUv.x * 0.17) * 0.84);
    strength = 1.0 - smoothstep(0.65, 0.99, edge);
    float facet = smoothstep(-0.36, -0.05, fUv.x + fUv.y * 0.65);
    color = mix(vec3(0.96, 0.99, 1.0), vec3(0.65, 0.82, 0.97), facet);
  } else if (fShape >= 2.0) {
    float age = fShape - 2.0;
    float r = length(fUv);
    float ring = 1.0 - smoothstep(0.15, 0.35, abs(r - (0.35 + age * 0.55)));
    strength = ring * (1.0 - age);
    color = vec3(0.83, 0.91, 0.98);
  } else if (fShape >= 1.0) {
    strength = 1.0 - smoothstep(0.14, 0.92, length(fUv));
    color = mix(vec3(0.81, 0.90, 1.0), vec3(0.98, 0.99, 1.0), fract((fShape - 1.0) * 38.74));
  } else {
    strength = (1.0 - smoothstep(0.03, 1.0, abs(fUv.x))) * smoothstep(-1.0, 0.32, fUv.y);
    color = vec3(0.65, 0.77, 0.91);
  }
  if (strength * fAlpha <= 0.003)
    discard;
  FragColor = vec4(color * light, strength * fAlpha);
}
