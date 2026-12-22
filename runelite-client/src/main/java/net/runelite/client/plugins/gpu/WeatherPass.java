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

import java.nio.FloatBuffer;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.plugins.gpu.template.Template;
import net.runelite.client.plugins.realweather.WeatherFrame;
import net.runelite.client.plugins.realweather.WeatherParticles;
import static org.lwjgl.opengl.GL33C.*;

/**
 * Draws Real Weather in the GPU plugin's scene (realweather.WeatherParticles and WeatherFrame): rain
 * streaks, snow, splashes and hail as instanced quads after the 718 particles, depth tested without writing
 * depth; then the weather's light over the whole viewport (night, dusk, cloud and storm shade, the wet look,
 * multiplied in) and a lightning flash (added). Follows ParticlePass718. Nothing is made until there is
 * weather to draw.
 */
@Slf4j
class WeatherPass
{
	static final Shader PROGRAM = new Shader()
		.add(GL_VERTEX_SHADER, "weather_vert.glsl")
		.add(GL_FRAGMENT_SHADER, "weather_frag.glsl");

	private static final int STRIDE = WeatherParticles.FLOATS * Float.BYTES;

	private int program;
	private int uniView;
	private int uniProj;
	private int uniTargetSize;
	private int uniMode;
	private int uniLight;
	private int uniFill;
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
			glBufferData(GL_ARRAY_BUFFER, (long) WeatherParticles.MAX_PARTICLES * STRIDE, GL_STREAM_DRAW);
			glVertexAttribPointer(1, 4, GL_FLOAT, false, STRIDE, 0);
			glEnableVertexAttribArray(1);
			glVertexAttribDivisor(1, 1);
			glVertexAttribPointer(2, 4, GL_FLOAT, false, STRIDE, 4 * Float.BYTES);
			glEnableVertexAttribArray(2);
			glVertexAttribDivisor(2, 1);

			instances = GpuFloatBuffer.allocateDirect(WeatherParticles.MAX_PARTICLES * WeatherParticles.FLOATS);

			Template template = new Template().addInclude(GpuPlugin.class);
			program = PROGRAM.compile(template);
			uniView = glGetUniformLocation(program, "weatherView");
			uniProj = glGetUniformLocation(program, "weatherProj");
			uniTargetSize = glGetUniformLocation(program, "targetSize");
			uniMode = glGetUniformLocation(program, "mode");
			uniLight = glGetUniformLocation(program, "light");
			uniFill = glGetUniformLocation(program, "fill");
			return true;
		}
		catch (RuntimeException e) // ShaderException is one
		{
			log.warn("Real Weather: could not set up the weather shader, weather stays off in the GPU plugin", e);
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
	 * Draws into the bound scene framebuffer, with the GPU plugin's scene state (its program, blending on
	 * with its blend function, depth test on); leaves that state as it found it.
	 */
	void draw(WeatherFrame frame, float[] data, int count, float[] view, float[] proj, int width, int height, int restoreProgram)
	{
		if (!init())
		{
			return;
		}
		glUseProgram(program);
		glBindVertexArray(vao);
		glDisable(GL_CULL_FACE);
		glDepthMask(false);

		if (count > 0)
		{
			instances.clear();
			instances.put(data, 0, count * WeatherParticles.FLOATS).flip();
			glBindBuffer(GL_ARRAY_BUFFER, instanceVbo);
			// orphan, then fill: the previous frame's draw may still be reading the old storage
			glBufferData(GL_ARRAY_BUFFER, (long) WeatherParticles.MAX_PARTICLES * STRIDE, GL_STREAM_DRAW);
			glBufferSubData(GL_ARRAY_BUFFER, 0, instances);
			glBindBuffer(GL_ARRAY_BUFFER, 0);

			glUniformMatrix4fv(uniView, false, view);
			glUniformMatrix4fv(uniProj, false, proj);
			glUniform2f(uniTargetSize, Math.max(1, width), Math.max(1, height));
			glUniform1i(uniMode, 0);
			// drops catch the scene's light: darker at night and under storm cloud, never quite black
			glUniform3f(uniLight, Math.max(0.35f, frame.shadeR), Math.max(0.35f, frame.shadeG), Math.max(0.35f, frame.shadeB));
			glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
		}

		if (frame.shaded())
		{
			glDisable(GL_DEPTH_TEST);
			glUniform1i(uniMode, 1);
			// the weather's light, multiplied into the scene (alpha untouched)
			glBlendFuncSeparate(GL_DST_COLOR, GL_ZERO, GL_ZERO, GL_ONE);
			glUniform4f(uniFill, frame.shadeR, frame.shadeG, frame.shadeB, 1f);
			glVertexAttribDivisor(1, 0);
			glVertexAttribDivisor(2, 0);
			glDisableVertexAttribArray(1);
			glDisableVertexAttribArray(2);
			glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
			if (frame.flash > 0.001)
			{
				glUniform1i(uniMode, 2);
				glBlendFuncSeparate(GL_ONE, GL_ONE, GL_ZERO, GL_ONE);
				float f = (float) Math.min(0.5, frame.flash * 0.35);
				glUniform4f(uniFill, f * 0.92f, f * 0.95f, f, 1f);
				glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
			}
			glEnableVertexAttribArray(1);
			glEnableVertexAttribArray(2);
			glVertexAttribDivisor(1, 1);
			glVertexAttribDivisor(2, 1);
			glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE);
			glEnable(GL_DEPTH_TEST);
		}

		glDepthMask(true);
		glEnable(GL_CULL_FACE);
		glBindVertexArray(0);
		glUseProgram(restoreProgram);
	}

	void free()
	{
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
