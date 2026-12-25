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
package net.runelite.client.plugins.gpu.particles;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public class ParticleTracker718Test
{
	@Test
	public void spotAnimModelId()
	{
		// opcode 1 model 0x1234, 2 sequence, 4/5 scale, 40 one recolour, end
		byte[] def = {1, 0x12, 0x34, 2, 0, 5, 4, 0, (byte) 128, 5, 0, (byte) 128, 40, 1, 0, 1, 0, 2, 0};
		assertEquals(0x1234, ParticleTracker718.spotAnimModelId(def));
		// opcode 3: a large model id
		assertEquals(70000, ParticleTracker718.spotAnimModelId(new byte[]{2, 0, 1, 3, 0, 1, 0x11, 0x70, 0}));
		// a debug name (opcode 9) before the model
		assertEquals(7, ParticleTracker718.spotAnimModelId(new byte[]{9, 'a', 'b', 0, 1, 0, 7, 0}));
		assertEquals(-1, ParticleTracker718.spotAnimModelId(null));
		assertEquals(-1, ParticleTracker718.spotAnimModelId(new byte[]{0}));
	}

	@Test
	public void ridersAreNotMatchedOnTheirMounts()
	{
		assertEquals(false, ParticleTracker718.isRiding(-1));
		assertEquals(false, ParticleTracker718.isRiding(808)); // standing
		assertEquals(true, ParticleTracker718.isRiding(49900)); // the unicorn
		assertEquals(true, ParticleTracker718.isRiding(49906)); // the Celestial Dragon
		assertEquals(false, ParticleTracker718.isRiding(50006)); // a mount's own loop
	}
}
