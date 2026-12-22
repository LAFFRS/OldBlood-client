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
package net.runelite.client.plugins.realweather;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the world's weather falls as what: the browser client's WeatherClimate (the same map bounds,
 * generated from it) and its WeatherForecast.serverWeatherFor, which turns the server's front into what
 * shows on this ground. Rain falls as snow in the snowy north, the desert stays dry. Keep the two in step:
 * WeatherClimateTest and the browser's real-weather-server.test.ts hold the same table.
 */
public final class WeatherClimate
{
	public enum Climate
	{
		TEMPERATE(false), MARSH(false), COASTAL(false), COLD(true), DESERT(false), TROPICAL(false);

		final boolean cold;

		Climate(boolean cold)
		{
			this.cold = cold;
		}
	}

	/** The options that change which kinds may show (the browser's WeatherOptions of the same names). */
	public static final class Patterns
	{
		public final boolean sunShowers;
		public final boolean hailstorms;
		public final boolean fantasyWeather;
		public final boolean extremeWeather;
		public final boolean regionalLogic;

		public Patterns(boolean sunShowers, boolean hailstorms, boolean fantasyWeather, boolean extremeWeather, boolean regionalLogic)
		{
			this.sunShowers = sunShowers;
			this.hailstorms = hailstorms;
			this.fantasyWeather = fantasyWeather;
			this.extremeWeather = extremeWeather;
			this.regionalLogic = regionalLogic;
		}

		/** The browser's defaults. */
		public static final Patterns DEFAULTS = new Patterns(true, true, false, true, true);
	}

	private static final class Bounds
	{
		final int minX, minY, maxX, maxY;
		final Climate climate;

		Bounds(int[] b, Climate climate)
		{
			this.minX = b[0];
			this.minY = b[1];
			this.maxX = b[2];
			this.maxY = b[3];
			this.climate = climate;
		}
	}

	private static final List<Bounds> BOUNDS = new ArrayList<>();

	private static void add(Climate climate, int[][] areas)
	{
		for (int[] area : areas)
		{
			BOUNDS.add(new Bounds(area, climate));
		}
	}

	static
	{
		// Generated from client/game/plugins/realweather/WeatherClimate.ts (addClimate, in its order).
		add(Climate.COASTAL, new int[][]{
			{2752, 3379, 2848, 3445},
			{2944, 3095, 3080, 3231},
			{2624, 3112, 2708, 3182},
			{2528, 2816, 2623, 2903},
			{1769, 3648, 1855, 3720},
			{1438, 3367, 1536, 3440},
			{2103, 3080, 2180, 3158},
			{1703, 3090, 1785, 3178},
			{1416, 2925, 1497, 3015},
			{1825, 3270, 1920, 3350},
			{1902, 2719, 1987, 2801},
		});
		add(Climate.MARSH, new int[][]{
			{3150, 3120, 3246, 3194},
			{3494, 3145, 3762, 3166},
			{3432, 3167, 3775, 3486},
			{3422, 3204, 3431, 3274},
			{3414, 3275, 3431, 3294},
			{3417, 3295, 3431, 3327},
			{3400, 3321, 3416, 3327},
			{3400, 3328, 3431, 3452},
			{3413, 3453, 3431, 3466},
			{3424, 3467, 3431, 3470},
			{3425, 3477, 3427, 3481},
			{3419, 3482, 3433, 3486},
			{3420, 3486, 3431, 3495},
			{3432, 3487, 3716, 3550},
			{3416, 3496, 3431, 3500},
			{3413, 3501, 3431, 3508},
			{3403, 3509, 3431, 3583},
			{3432, 3551, 3616, 3598},
			{3648, 3664, 3775, 3775},
		});
		add(Climate.COASTAL, new int[][]{
			{3670, 3467, 3750, 3545},
		});
		add(Climate.COLD, new int[][]{
			{2496, 3600, 2739, 3757},
			{2740, 3600, 2815, 3710},
			{2734, 3711, 2942, 3899},
			{2807, 3900, 2942, 3965},
			{2943, 3866, 3002, 3952},
			{2699, 3802, 2738, 3887},
			{2304, 3776, 2431, 3903},
			{2439, 3988, 2487, 4032},
			{2617, 3970, 2688, 4103},
			{2816, 3584, 2950, 3710},
			{1397, 3875, 1862, 3965},
			{1522, 3846, 1626, 3874},
			{1498, 3966, 1823, 4015},
			{1554, 4016, 1704, 4059},
			{1409, 3116, 1468, 3273},
			{1461, 3268, 1579, 3311},
			{1515, 3233, 1543, 3267},
			{1535, 3199, 1601, 3283},
			{1602, 3223, 1638, 3277},
			{2863, 3441, 2868, 3442},
			{2861, 3443, 2869, 3444},
			{2858, 3445, 2868, 3446},
			{2856, 3447, 2868, 3449},
			{2853, 3450, 2868, 3462},
			{2869, 3450, 2870, 3458},
			{2851, 3463, 2865, 3465},
			{2849, 3466, 2865, 3467},
			{2843, 3468, 2866, 3470},
			{2842, 3471, 2866, 3482},
			{2841, 3483, 2866, 3485},
			{2837, 3486, 2866, 3488},
			{2835, 3489, 2867, 3492},
			{2833, 3493, 2868, 3496},
			{2830, 3497, 2869, 3498},
			{2829, 3499, 2870, 3504},
			{2799, 3500, 2811, 3507},
			{2812, 3503, 2815, 3507},
			{2871, 3503, 2873, 3510},
			{2816, 3505, 2819, 3507},
			{2820, 3505, 2828, 3507},
			{2829, 3505, 2870, 3518},
			{2801, 3508, 2802, 3510},
			{2803, 3508, 2828, 3514},
			{2810, 3515, 2828, 3518},
			{2824, 3519, 2862, 3520},
			{2863, 3519, 2868, 3520},
			{2839, 3521, 2862, 3521},
		});
		add(Climate.TROPICAL, new int[][]{
			{2688, 2816, 3011, 3071},
			{2704, 3072, 2967, 3199},
			{2736, 3200, 2869, 3247},
			{2800, 3230, 2872, 3263},
			{2640, 2664, 2875, 2838},
			{2876, 2700, 2911, 2743},
			{3648, 2880, 3839, 3071},
			{1087, 3365, 1237, 3462},
			{1087, 3323, 1206, 3364},
			{1087, 3263, 1196, 3322},
		});
		add(Climate.DESERT, new int[][]{
			{3188, 2668, 3201, 2696},
			{3202, 2668, 3221, 2673},
			{3202, 2674, 3231, 2694},
			{3335, 2675, 3399, 2684},
			{3324, 2685, 3400, 2694},
			{3202, 2695, 3323, 2804},
			{3324, 2695, 3369, 2750},
			{3370, 2695, 3400, 2723},
			{3142, 2697, 3201, 2751},
			{3370, 2724, 3373, 2745},
			{3374, 2724, 3378, 2738},
			{3379, 2724, 3383, 2734},
			{3384, 2724, 3386, 2730},
			{3387, 2724, 3390, 2727},
			{3324, 2751, 3399, 2804},
			{3137, 2752, 3201, 2804},
			{3400, 2754, 3405, 2804},
			{3406, 2757, 3418, 2804},
			{3419, 2761, 3426, 2804},
			{3324, 2778, 3352, 2811},
			{3353, 2793, 3365, 2811},
			{3427, 2794, 3433, 2801},
			{3427, 2802, 3441, 2804},
			{3141, 2805, 3416, 2824},
			{3417, 2805, 3441, 2824},
			{3442, 2805, 3446, 2824},
			{3323, 2812, 3396, 2928},
			{3203, 2817, 3209, 2871},
			{3210, 2817, 3322, 2970},
			{3397, 2821, 3439, 2859},
			{3136, 2825, 3470, 3009},
			{3131, 2827, 3133, 2828},
			{3130, 2829, 3134, 2831},
			{3129, 2832, 3135, 2847},
			{3134, 2877, 3135, 2879},
			{3135, 2877, 3196, 2989},
			{3397, 2904, 3481, 2928},
			{3471, 2914, 3486, 3009},
			{3487, 2926, 3519, 2950},
			{3323, 2929, 3539, 2989},
			{3487, 2951, 3537, 3009},
			{3135, 2990, 3524, 3009},
			{3136, 3010, 3435, 3063},
			{3146, 3010, 3519, 3069},
			{3201, 3070, 3518, 3134},
			{3331, 3135, 3333, 3140},
			{3334, 3135, 3336, 3152},
			{3337, 3135, 3343, 3156},
			{3344, 3135, 3352, 3156},
			{3353, 3135, 3357, 3144},
			{3358, 3135, 3360, 3141},
			{3386, 3135, 3390, 3139},
			{3391, 3135, 3392, 3144},
			{3393, 3135, 3481, 3148},
			{3394, 3149, 3455, 3162},
			{3413, 3163, 3436, 3170},
			{3008, 4672, 3071, 4735},
			{3264, 3135, 3330, 3165},
			{3260, 3166, 3387, 3187},
			{3265, 3188, 3393, 3214},
			{3268, 3215, 3407, 3233},
			{3271, 3234, 3404, 3248},
			{3274, 3249, 3400, 3266},
			{3274, 3267, 3390, 3283},
			{3278, 3284, 3379, 3300},
			{3282, 3301, 3328, 3318},
			{3285, 3319, 3318, 3322},
		});
	}

	private WeatherClimate()
	{
	}

	/** The climate at a world tile: the last area added that holds it wins, as in the browser; else temperate. */
	public static Climate climateAt(int x, int y)
	{
		for (int i = BOUNDS.size() - 1; i >= 0; i--)
		{
			Bounds b = BOUNDS.get(i);
			if (x >= b.minX && x <= b.maxX && y >= b.minY && y <= b.maxY)
			{
				return b.climate;
			}
		}
		return Climate.TEMPERATE;
	}

	public static boolean regionAllows(Climate climate, WeatherKind kind)
	{
		switch (kind)
		{
			case SANDSTORM:
			case DUST_DEVILS:
				return climate == Climate.DESERT;
			case HURRICANE:
				return climate == Climate.TROPICAL || climate == Climate.COASTAL;
			case HEATWAVE:
				return climate != Climate.COLD;
			case POLLEN_DRIFT:
				return climate != Climate.DESERT && climate != Climate.COLD;
			case FEY_LIGHTS:
				return climate == Climate.MARSH || climate == Climate.TROPICAL;
			case FREEZING_RAIN:
			case DIAMOND_DUST:
			case THUNDERSNOW:
			case LIGHT_SNOW:
			case SNOW:
			case HEAVY_SNOW:
			case BLIZZARD:
			case HAIL:
			case ARCANE_AURORA:
				return climate != Climate.DESERT && climate != Climate.TROPICAL;
			default:
				return true;
		}
	}

	static boolean presetEnabled(WeatherKind kind, Patterns p)
	{
		switch (kind)
		{
			case SUN_SHOWER:
				return p.sunShowers;
			case HAIL:
				return p.hailstorms;
			case ARCANE_AURORA:
			case FEY_LIGHTS:
				return p.fantasyWeather;
			case GALE:
			case HURRICANE:
			case BLIZZARD:
			case THUNDERSNOW:
			case EXTREME_FOG:
				return p.extremeWeather;
			default:
				return true;
		}
	}

	private static boolean eligible(WeatherKind kind, Climate climate, Patterns p)
	{
		return presetEnabled(kind, p) && (!p.regionalLogic || regionAllows(climate, kind));
	}

	/** The browser's WeatherForecast forClimate, for the "Logical random" forecast mode. */
	static WeatherKind forClimate(WeatherKind weather, Climate climate, Patterns p)
	{
		if (!eligible(weather, climate, p))
		{
			switch (weather)
			{
				case BLIZZARD:
				case THUNDERSNOW:
					weather = p.regionalLogic && !regionAllows(climate, weather) ? WeatherKind.OVERCAST : WeatherKind.HEAVY_SNOW;
					break;
				case HURRICANE:
					weather = WeatherKind.THUNDERSTORM;
					break;
				case GALE:
					weather = WeatherKind.WINDY;
					break;
				case HAIL:
					weather = WeatherKind.RAIN;
					break;
				case SUN_SHOWER:
				case FREEZING_RAIN:
					weather = WeatherKind.DRIZZLE;
					break;
				case LIGHT_SNOW:
				case SNOW:
				case HEAVY_SNOW:
					weather = WeatherKind.OVERCAST;
					break;
				default:
					weather = WeatherKind.CLEAR;
					break;
			}
		}
		if (!p.regionalLogic)
		{
			return weather;
		}
		if (climate == Climate.DESERT)
		{
			switch (weather)
			{
				case CLEAR:
				case WINDY:
				case GALE:
				case SANDSTORM:
				case DUST_DEVILS:
				case HEATWAVE:
					return weather;
				default:
					return WeatherKind.OVERCAST;
			}
		}
		boolean cold = climate.cold;
		if ((weather == WeatherKind.ARCANE_AURORA || weather == WeatherKind.DIAMOND_DUST) && !cold)
		{
			return WeatherKind.CLEAR;
		}
		if (weather == WeatherKind.FREEZING_RAIN && !cold)
		{
			return WeatherKind.DRIZZLE;
		}
		if (weather == WeatherKind.HAIL && cold)
		{
			weather = WeatherKind.RAIN;
		}
		if (weather == WeatherKind.SUN_SHOWER && cold)
		{
			weather = WeatherKind.DRIZZLE;
		}
		if (cold)
		{
			switch (weather)
			{
				case DRIZZLE:
					return WeatherKind.LIGHT_SNOW;
				case RAIN:
					return WeatherKind.SNOW;
				case STORM:
					return WeatherKind.HEAVY_SNOW;
				case THUNDERSTORM:
					return p.extremeWeather ? WeatherKind.BLIZZARD : WeatherKind.HEAVY_SNOW;
				default:
					return weather;
			}
		}
		return weather.isSnow() ? WeatherKind.OVERCAST : weather;
	}

	/**
	 * The server's world weather as it shows on this ground (the browser's serverWeatherFor). Staff-forced
	 * snow falls as itself wherever snow can lie.
	 */
	public static WeatherKind forServer(WeatherKind kind, Climate climate, Patterns p, boolean forced)
	{
		if (kind == WeatherKind.EXTREME_FOG)
		{
			if (p.regionalLogic && climate == Climate.DESERT)
			{
				return WeatherKind.OVERCAST;
			}
			return p.extremeWeather ? kind : WeatherKind.FOG;
		}
		if (forced && kind.isSnow() && eligible(kind, climate, p))
		{
			return kind;
		}
		return forClimate(kind, climate, p);
	}
}
