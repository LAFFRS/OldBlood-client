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
package net.runelite.client.plugins.gpu;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.plugins.gpu.particles.ParticleScene718;
import net.runelite.client.plugins.gpu.particles.ParticleTextures718;
import net.runelite.client.plugins.gpu.template.Template;
import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws the 718-era particle effects (particles.ParticleScene718): every live particle as a camera-facing
 * quad in one instanced draw, after the scene's transparent geometry. Each samples its 718 texture (a layer
 * of ParticleTextures718, on texture unit 2) times its colour, alpha blended, depth tested without writing
 * depth, as the 718 GL client and the browser client's ParticleRenderer718 / ParticlePass718 draw them.
 * Nothing is made until the "718 particles" option is first on and there is something to draw.
 */
@Slf4j
class ParticlePass718
{
	static final Shader PROGRAM = new Shader()
		.add(GL_VERTEX_SHADER, "particle_vert.glsl")
		.add(GL_FRAGMENT_SHADER, "particle_frag.glsl");

	private static final int STRIDE = ParticleScene718.FLOATS_PER_PARTICLE * Float.BYTES;
	/** The GPU plugin uses units 0 and 1 (TextureManager); the particle textures sit on 2. */
	private static final int TEXTURE_UNIT = GL_TEXTURE2;

	private int program;
	private int uniView;
	private int uniProj;
	private int uniTextures;
	private int textureArray;
	private int textureVersion;
	private int vao;
	private int cornerVbo;
	private int instanceVbo;
	private FloatBuffer instances;
	private boolean failed;

	private boolean init()
	{
		if (program != 0)
		{
			return true;
		}
		if (failed)
		{
			return false;
		}
		try
		{
			vao = glGenVertexArrays();
			glBindVertexArray(vao);

			cornerVbo = glGenBuffers();
			glBindBuffer(GL_ARRAY_BUFFER, cornerVbo);
			FloatBuffer corners = GpuFloatBuffer.allocateDirect(8);
			corners.put(new float[]{-1, -1, 1, -1, -1, 1, 1, 1}).flip();
			glBufferData(GL_ARRAY_BUFFER, corners, GL_STATIC_DRAW);
			glVertexAttribPointer(0, 2, GL_FLOAT, false, 2 * Float.BYTES, 0);
			glEnableVertexAttribArray(0);

			instanceVbo = glGenBuffers();
			glBindBuffer(GL_ARRAY_BUFFER, instanceVbo);
			glBufferData(GL_ARRAY_BUFFER, (long) ParticleScene718.MAX_PARTICLES * STRIDE, GL_STREAM_DRAW);
			glVertexAttribPointer(1, 4, GL_FLOAT, false, STRIDE, 0);
			glEnableVertexAttribArray(1);
			glVertexAttribDivisor(1, 1);
			glVertexAttribPointer(2, 4, GL_FLOAT, false, STRIDE, 4 * Float.BYTES);
			glEnableVertexAttribArray(2);
			glVertexAttribDivisor(2, 1);
			glVertexAttribPointer(3, 1, GL_FLOAT, false, STRIDE, 8 * Float.BYTES);
			glEnableVertexAttribArray(3);
			glVertexAttribDivisor(3, 1);

			instances = GpuFloatBuffer.allocateDirect(ParticleScene718.MAX_PARTICLES * ParticleScene718.FLOATS_PER_PARTICLE);

			// the VAO stays bound while compiling: macOS core profile will not validate a program without one
			Template template = new Template().addInclude(GpuPlugin.class);
			program = PROGRAM.compile(template);
			uniView = glGetUniformLocation(program, "particleView");
			uniProj = glGetUniformLocation(program, "particleProj");
			uniTextures = glGetUniformLocation(program, "particleTextures");

			textureArray = glGenTextures();
			glActiveTexture(TEXTURE_UNIT);
			glBindTexture(GL_TEXTURE_2D_ARRAY, textureArray);
			glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, ParticleTextures718.SIZE, ParticleTextures718.SIZE, ParticleTextures718.MAX_LAYERS,
				0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
			glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
			glActiveTexture(GL_TEXTURE0);
			textureVersion = 0;
			return true;
		}
		catch (RuntimeException e) // ShaderException is one
		{
			log.warn("718 particles: could not set up the particle shader, particles stay off", e);
			failed = true;
			free();
			return false;
		}
		finally
		{
			glBindVertexArray(0);
			glBindBuffer(GL_ARRAY_BUFFER, 0);
		}
	}

	/**
	 * Draws {@code count} particles from {@code data} into the bound scene framebuffer. Called with the GPU
	 * plugin's scene state (its program, blending on, depth test on); leaves that state as it found it.
	 *
	 * @param view the camera's view (rotations and translation of the world projection)
	 * @param proj the rest of the world projection (scale and perspective)
	 * @param restoreProgram the program to put back afterwards
	 */
	void draw(float[] data, int count, ParticleTextures718 textures, float[] view, float[] proj, int restoreProgram)
	{
		if (count <= 0 || !init())
		{
			return;
		}
		instances.clear();
		instances.put(data, 0, count * ParticleScene718.FLOATS_PER_PARTICLE).flip();

		glUseProgram(program);
		glUniformMatrix4fv(uniView, false, view);
		glUniformMatrix4fv(uniProj, false, proj);
		glUniform1i(uniTextures, TEXTURE_UNIT - GL_TEXTURE0);

		glActiveTexture(TEXTURE_UNIT);
		glBindTexture(GL_TEXTURE_2D_ARRAY, textureArray);
		if (textureVersion != textures.version())
		{
			byte[] pixels = textures.pixels();
			ByteBuffer buf = ByteBuffer.allocateDirect(pixels.length);
			buf.put(pixels).flip();
			glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, 0, ParticleTextures718.SIZE, ParticleTextures718.SIZE, ParticleTextures718.MAX_LAYERS,
				GL_RGBA, GL_UNSIGNED_BYTE, buf);
			textureVersion = textures.version();
		}
		glActiveTexture(GL_TEXTURE0);

		glBindVertexArray(vao);
		glBindBuffer(GL_ARRAY_BUFFER, instanceVbo);
		// orphan, then fill: the previous frame's draw may still be reading the old storage
		glBufferData(GL_ARRAY_BUFFER, (long) ParticleScene718.MAX_PARTICLES * STRIDE, GL_STREAM_DRAW);
		glBufferSubData(GL_ARRAY_BUFFER, 0, instances);
		glBindBuffer(GL_ARRAY_BUFFER, 0);

		glDisable(GL_CULL_FACE);
		glDepthMask(false);
		glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
		glDepthMask(true);
		glEnable(GL_CULL_FACE);

		glBindVertexArray(0);
		glUseProgram(restoreProgram);
	}

	void free()
	{
		if (textureArray != 0)
		{
			glDeleteTextures(textureArray);
			textureArray = 0;
		}
		if (program != 0)
		{
			glDeleteProgram(program);
			program = 0;
		}
		if (instanceVbo != 0)
		{
			glDeleteBuffers(instanceVbo);
			instanceVbo = 0;
		}
		if (cornerVbo != 0)
		{
			glDeleteBuffers(cornerVbo);
			cornerVbo = 0;
		}
		if (vao != 0)
		{
			glDeleteVertexArrays(vao);
			vao = 0;
		}
		instances = null;
	}
}
