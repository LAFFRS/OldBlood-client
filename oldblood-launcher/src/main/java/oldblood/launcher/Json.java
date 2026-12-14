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
package oldblood.launcher;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Just enough JSON to read bootstrap.json, so the launcher needs no libraries: Map, List, String, Double, Boolean, null. */
final class Json
{
	private final String s;
	private int i;

	private Json(String s)
	{
		this.s = s;
	}

	static Object parse(String text)
	{
		Json p = new Json(text);
		Object value = p.value();
		p.space();
		if (p.i != p.s.length())
		{
			throw p.error("trailing text");
		}
		return value;
	}

	private Object value()
	{
		space();
		if (i >= s.length())
		{
			throw error("unexpected end");
		}
		char c = s.charAt(i);
		switch (c)
		{
			case '{':
				return object();
			case '[':
				return array();
			case '"':
				return string();
			case 't':
				return word("true", Boolean.TRUE);
			case 'f':
				return word("false", Boolean.FALSE);
			case 'n':
				return word("null", null);
			default:
				return number();
		}
	}

	private Map<String, Object> object()
	{
		Map<String, Object> map = new LinkedHashMap<>();
		i++;
		space();
		if (peek('}'))
		{
			i++;
			return map;
		}
		while (true)
		{
			space();
			String key = string();
			space();
			expect(':');
			map.put(key, value());
			space();
			if (peek(','))
			{
				i++;
				continue;
			}
			expect('}');
			return map;
		}
	}

	private List<Object> array()
	{
		List<Object> list = new ArrayList<>();
		i++;
		space();
		if (peek(']'))
		{
			i++;
			return list;
		}
		while (true)
		{
			list.add(value());
			space();
			if (peek(','))
			{
				i++;
				continue;
			}
			expect(']');
			return list;
		}
	}

	private String string()
	{
		expect('"');
		StringBuilder b = new StringBuilder();
		while (i < s.length())
		{
			char c = s.charAt(i++);
			if (c == '"')
			{
				return b.toString();
			}
			if (c != '\\')
			{
				b.append(c);
				continue;
			}
			char e = s.charAt(i++);
			switch (e)
			{
				case 'n':
					b.append('\n');
					break;
				case 't':
					b.append('\t');
					break;
				case 'r':
					b.append('\r');
					break;
				case 'b':
					b.append('\b');
					break;
				case 'f':
					b.append('\f');
					break;
				case 'u':
					b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
					i += 4;
					break;
				default:
					b.append(e);
			}
		}
		throw error("unterminated string");
	}

	private Double number()
	{
		int start = i;
		while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0)
		{
			i++;
		}
		if (start == i)
		{
			throw error("unexpected character");
		}
		return Double.valueOf(s.substring(start, i));
	}

	private Object word(String w, Object value)
	{
		if (!s.startsWith(w, i))
		{
			throw error("unexpected word");
		}
		i += w.length();
		return value;
	}

	private void space()
	{
		while (i < s.length() && Character.isWhitespace(s.charAt(i)))
		{
			i++;
		}
	}

	private boolean peek(char c)
	{
		return i < s.length() && s.charAt(i) == c;
	}

	private void expect(char c)
	{
		if (!peek(c))
		{
			throw error("expected '" + c + "'");
		}
		i++;
	}

	private IllegalArgumentException error(String what)
	{
		return new IllegalArgumentException("bad JSON at " + i + ": " + what);
	}
}
