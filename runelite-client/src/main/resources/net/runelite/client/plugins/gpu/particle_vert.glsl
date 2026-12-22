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

// 718 particles (ParticlePass718): one camera-facing quad per particle, instanced.
// posSize: scene position (local units, y down) and the quad's half size; view and proj split the GPU
// plugin's world projection so the quad can be offset in view space, as the browser client does.

layout(location = 0) in vec2 corner;
layout(location = 1) in vec4 posSize;
layout(location = 2) in vec4 color;
layout(location = 3) in float layer;

uniform mat4 particleView;
uniform mat4 particleProj;

out vec4 fColor;
out vec3 fUv;

void main() {
  vec4 view = particleView * vec4(posSize.xyz, 1.0);
  view.xy += corner * posSize.w;
  gl_Position = particleProj * view;
  fColor = color;
  // the 718 client puts texture row 0 at the quad's bottom (Class134's (0,0) corner is -right-up)
  fUv = vec3(corner * 0.5 + 0.5, layer);
}
