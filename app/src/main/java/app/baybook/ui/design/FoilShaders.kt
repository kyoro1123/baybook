package app.baybook.ui.design

import app.baybook.domain.model.Star

/*
 * The foils themselves, ported layer by layer from pokemon-cards-css by Simon Goellner
 * (@simeydotme), GPL-3.0, https://github.com/simeydotme/pokemon-cards-css. What makes a
 * card there look like one is not its pattern but the stack: several layers that move at
 * different rates, each blended and graded in its own way. So the numbers here are that
 * project's, in CSS's own terms, and the blends below are CSS's blends. Its textures are
 * not used; glitter and engraving are worked out here.
 */

/**
 * The shader for a cover. Most books carry no star, so theirs is the quietest foil, a soft
 * lustre without a pattern; the loud ones are for the books a reader has picked out.
 */
internal fun foilShader(star: Star?): String = CSS + when (star) {
    null -> VEIL + TRAINER_GALLERY
    Star.RED -> SLASHES + FULL_ART
    Star.GOLD -> SECRET_RARE
    Star.GREEN -> AMAZING_RARE
    Star.BLUE -> HOLO_RARE
    Star.PURPLE -> SPECTRUM + VEIL + RAINBOW_ALT
    Star.PINK -> SLASHES + TRAINER_HOLO
    Star.RAINBOW -> SPECTRUM + RAINBOW_RARE
} + MAIN

/** What the foils are written in. `at` counts as if every card were 300 wide, like the original's. */
private const val CSS = """
uniform shader card;
uniform float2 size;
uniform float2 light;
uniform float strength;

float2 whole() { return float2(300.0, 300.0 * size.y / size.x); }
// Large backgrounds move by less than the light does.
float2 drift() { return float2(0.37, 0.33) + float2(0.26, 0.34) * light; }
float offCentre() { return min(1.0, 2.0 * distance(light, float2(0.5))); }

float lum(float3 c) { return dot(c, float3(0.3, 0.59, 0.11)); }
float3 overlay(float3 b, float3 s) { return mix(2.0 * b * s, 1.0 - 2.0 * (1.0 - b) * (1.0 - s), step(0.5, b)); }
float3 hardLight(float3 b, float3 s) { return overlay(s, b); }
float3 softLight(float3 b, float3 s) {
    float3 d = mix(((16.0 * b - 12.0) * b + 4.0) * b, sqrt(b), step(0.25, b));
    return mix(b - (1.0 - 2.0 * s) * b * (1.0 - b), b + (2.0 * s - 1.0) * (d - b), step(0.5, s));
}
float3 screen(float3 b, float3 s) { return b + s - b * s; }
float3 exclusion(float3 b, float3 s) { return b + s - 2.0 * b * s; }
float3 dodge(float3 b, float3 s) { return min(b / max(1.0 - s, 0.001), 1.0); }
float3 withLum(float3 c, float l) {
    c += l - lum(c);
    float low = min(c.r, min(c.g, c.b));
    float high = max(c.r, max(c.g, c.b));
    if (low < 0.0) c = l + (c - l) * l / max(l - low, 0.001);
    if (high > 1.0) c = l + (c - l) * (1.0 - l) / max(high - l, 0.001);
    return c;
}
float3 grade(float3 c, float brightness, float contrast, float saturation) {
    c = clamp(c * brightness, 0.0, 1.0);
    c = clamp((c - 0.5) * contrast + 0.5, 0.0, 1.0);
    return clamp(mix(float3(dot(c, float3(0.213, 0.715, 0.072))), c, saturation), 0.0, 1.0);
}
float3 hsl(float h, float s, float l) {
    float3 k = clamp(abs(mod(h / 60.0 + float3(0.0, 4.0, 2.0), 6.0) - 3.0) - 1.0, 0.0, 1.0);
    return l + s * (k - 0.5) * (1.0 - abs(2.0 * l - 1.0));
}

// How far along a linear gradient a point is, for a background `scale` times the card.
float along(float2 at, float degrees, float2 scale, float2 position) {
    float2 box = whole() * scale;
    float a = radians(degrees);
    float2 d = float2(sin(a), -cos(a));
    float2 q = at - position * (whole() - box) - 0.5 * box;
    return 0.5 + dot(q, d) / (abs(box.x * d.x) + abs(box.y * d.y));
}
// How far from the light, 1 at the farthest corner.
float away(float2 at) { return distance(at, light * whole()) / length(max(light, 1.0 - light) * whole()); }
float ramp(float from, float to, float x) { return clamp((x - from) / (to - from), 0.0, 1.0); }

float3 pillarAt(float i) {
    i = mod(i, 6.0);
    if (i < 0.5) return hsl(2.0, 1.0, 0.73);
    if (i < 1.5) return hsl(53.0, 1.0, 0.69);
    if (i < 2.5) return hsl(93.0, 1.0, 0.69);
    if (i < 3.5) return hsl(176.0, 1.0, 0.76);
    if (i < 4.5) return hsl(228.0, 1.0, 0.74);
    return hsl(283.0, 1.0, 0.73);
}
// The six colours of light on foil, one after another.
float3 pillar(float t) { return mix(pillarAt(floor(t)), pillarAt(floor(t) + 1.0), fract(t)); }

float rand(float2 p) {
    float3 q = fract(float3(p.x, p.y, p.x) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
// Dust: mostly faint, a few grains bright and larger.
float glitter(float2 at) {
    float fine = pow(rand(floor(at * 1.25)), 5.0);
    float2 cell = floor(at / 3.2);
    float2 spot = float2(rand(cell + 11.0), rand(cell + 37.0)) * 0.6 + 0.2;
    float big = step(0.86, rand(cell)) * (1.0 - smoothstep(0.14, 0.34, distance(fract(at / 3.2), spot)));
    return max(0.8 * fine, big);
}

// Fine contours, as pressed into a full-art card.
float engraving(float2 at) {
    float2 q = at / 40.0;
    float f = length(q + float2(1.7 * sin(0.55 * q.y), 1.4 * sin(0.45 * q.x + 1.0)) - float2(3.0, 5.0));
    return smoothstep(0.35, 0.65, abs(2.0 * fract(9.0 * f) - 1.0));
}

// A foil on a cover: it burns in, so darks stay dark and the picture still reads. A pale
// cover has no room to get brighter; there it is dyed instead, or its title goes white.
float3 burnIn(float3 c, float3 shine) {
    float pale = smoothstep(0.45, 0.95, lum(c));
    float3 lit = dodge(c, shine * (1.0 - 0.65 * pale));
    float most = max(shine.r, max(shine.g, shine.b));
    return lit * mix(float3(1.0), 1.0 - 0.75 * (most - shine), pale);
}
float3 glossy(float3 c, float2 at, float amount) {
    float r = away(at);
    float3 s = float3(1.0 - smoothstep(0.35, 0.8, r));
    return mix(c, overlay(c, s), amount * mix(0.8, 0.5, ramp(0.1, 0.9, r)));
}
"""

/** [strength] is how far the card is picked up: none of this shows on one lying still. */
private const val MAIN = """
half4 main(float2 at) {
    half4 cover = card.eval(at);
    float3 c = float3(cover.rgb);
    float3 lit = foil(c, at * 300.0 / size.x);
    return half4(half3(mix(c, clamp(lit, 0.0, 1.0), strength)), cover.a);
}
"""

/** Metal slashes under bands of coloured light, and the engraving they are seen through. */
private const val SLASHES = """
float3 slashes(float t) {
    t = 12.0 * fract(t / 0.12);
    float3 dark = float3(0.055, 0.082, 0.18);
    return mix(dark, float3(0.60, 0.66, 0.68), pow(ramp(0.0, 4.2, t) * (1.0 - ramp(5.0, 10.0, t)), 1.7));
}
float3 sheen(float2 at, float2 scale, float2 position, float tall, float turn) {
    float3 metal = slashes(along(at, 133.0, scale, position));
    float3 colour = pillar(along(at, 0.0, float2(2.0, tall), float2(0.0, drift().y)) / 0.05 + turn);
    return withLum(mix(float3(lum(colour)), colour, 0.75), lum(metal));
}
"""

/** Pokemon V, full art: two sets of slashes running against each other. */
private const val FULL_ART = """
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float2 p = float2(g.x + 0.2 * g.y, g.y);
    float line = engraving(at);
    float3 one = exclusion(sheen(at, float2(3.0, 1.0), p, 7.0, 0.0), float3(0.26 * line));
    float3 two = exclusion(sheen(at, float2(1.95, 1.0), -p, 4.0, 5.0), float3(0.16 * line));
    two = grade(two, 0.8 + 0.5 * offCentre(), 1.6, 0.9);
    // They cross without cancelling each other out.
    float3 shine = grade(max(one, 0.85 * two) * (1.0 - 0.5 * lum(min(one, two))), 0.80, 2.0, 0.75);
    shine *= 0.95 - 0.55 * ramp(0.15, 0.95, away(at));
    return glossy(burnIn(c, shine), at, 0.8);
}
"""

/** Trainer, full art: the same slashes, paler and brighter, with the light pooled on them. */
private const val TRAINER_HOLO = """
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float2 p = float2(g.x + 0.2 * g.y, g.y);
    float line = engraving(at);
    float r = away(at);
    float3 one = sheen(at, float2(3.0, 1.0), p, 7.0, 0.0) * (1.0 - 0.45 * line);
    one = mix(one, screen(one, float3(1.0 - ramp(0.0, 0.8, r))), 0.5);
    float3 two = sheen(at, float2(1.95, 1.0), -p, 4.0, 5.0) * (1.0 - 0.3 * line);
    two = grade(two, 0.85 + 0.4 * offCentre(), 2.0, 0.5);
    float3 shine = grade(exclusion(one, two), 0.7 + 0.05 * offCentre(), 1.6, 0.6);
    float3 lit = burnIn(c, shine);
    return mix(lit, lit * mix(1.0, 0.35, ramp(0.2, 0.9, r)), 0.75);
}
"""

/** Seven deep colours in turn, for the two rainbow foils. */
private const val SPECTRUM = """
float3 hueAt(float i) {
    i = mod(i, 7.0);
    if (i < 0.5) return hsl(0.0, 0.57, 0.37);
    if (i < 1.5) return hsl(40.0, 0.53, 0.39);
    if (i < 2.5) return hsl(90.0, 0.60, 0.35);
    if (i < 4.5) return hsl(180.0, 0.60, 0.35);
    if (i < 5.5) return hsl(210.0, 0.57, 0.39);
    return hsl(280.0, 0.55, 0.31);
}
float3 spectrum(float2 at, float degrees, float2 position) {
    float t = 21.0 * along(at, degrees, float2(4.0), position);
    return mix(hueAt(floor(t)), hueAt(floor(t) + 1.0), fract(t));
}
float3 dusty(float2 at) { return float3(clamp(0.38 + 0.9 * glitter(at), 0.0, 1.0)); }
"""

/** Rainbow Rare: glittering colours crossing, the engraving dark in them. */
private const val RAINBOW_RARE = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float2 slow = 0.25 + 0.5 * light;
    float r = away(at);
    float3 dust = dusty(at);
    float sweep = lum(mix(hueAt(0.0), hueAt(4.0), clamp(along(at, -45.0, float2(2.0), slow), 0.0, 1.0)));
    float3 shine = withLum(softLight(spectrum(at, -30.0, slow), dust), sweep);
    shine = mix(shine, min(shine, float3(engraving(at))), 0.6 * (middle + 0.4));
    shine = dodge(shine, grade(softLight(spectrum(at, -60.0, light), dust), 0.55 + 0.3 * middle, 2.0, 1.0));
    float3 lit = burnIn(c, grade(shine, 0.6 + 0.25 * middle, 2.2, 0.75));
    float3 glare = mix(float3(0.89), float3(0.10), ramp(0.0, 1.0, r));
    return mix(lit, hardLight(lit, glare), 0.55 * middle);
}
"""

/** Six light colours in turn, in even bands. */
private const val VEIL = """
float3 veilAt(float i) {
    i = mod(i, 6.0);
    if (i < 0.5) return hsl(283.0, 0.49, 0.60);
    if (i < 1.5) return hsl(2.0, 0.74, 0.59);
    if (i < 2.5) return hsl(53.0, 0.67, 0.53);
    if (i < 3.5) return hsl(93.0, 0.56, 0.52);
    if (i < 4.5) return hsl(176.0, 0.38, 0.50);
    return hsl(228.0, 1.0, 0.77);
}
float3 veil(float t) { return mix(veilAt(floor(t)), veilAt(floor(t) + 1.0), fract(t)); }
"""

/** VMax, alternate art: the same colours in hard slanting bands. */
private const val RAINBOW_ALT = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float2 g = drift();
    float r = away(at);
    float3 dust = dusty(at);
    float3 bands = veil(along(at, 133.0, float2(2.0, 4.0), float2(0.0, g.y)) / 0.05);
    float3 shine = overlay(spectrum(at, -30.0, 1.5 * g), dust);
    shine = mix(shine, withLum(shine, lum(bands)), 0.75);
    float3 across = grade(overlay(spectrum(at, -60.0, -1.5 * g), dust), 0.6 + 0.5 * middle, 3.0, 1.0);
    shine = mix(shine, dodge(shine, across), min(1.2 - 0.5 * middle, 1.0));
    float3 lit = burnIn(c, 0.75 * grade(shine, 0.4 + 0.3 * middle, 2.4, 0.8));
    float3 glare = mix(float3(0.80), float3(0.05), ramp(0.0, 1.0, r));
    return mix(lit, overlay(lit, glare), 0.55);
}
"""

/** Secret Rare: gold leaf with glitter pressed into it. */
private const val SECRET_RARE = """
// Stripes turning corners, like a maze pressed into leaf.
float pressed(float2 at) {
    float2 q = float2(at.x + at.y, at.x - at.y) / 26.0;
    float2 cell = floor(q);
    float2 f = fract(q);
    float s = step(0.5, rand(cell)) > 0.5 ? f.x : f.y;
    return smoothstep(0.25, 0.6, abs(2.0 * fract(4.0 * s) - 1.0));
}
float3 foil(float3 c, float2 at) {
    float r = away(at);
    float2 g = drift();
    float3 leaf = mix(hsl(38.0, 0.95, 0.46), hsl(50.0, 1.0, 0.69), 0.5 + 0.5 * sin(9.0 * along(at, 45.0, float2(2.0), g)));
    // The dust catches light where two copies of it, a hair apart, cross.
    float2 slip = 5.0 * (light - 0.5);
    float dust = glitter(at + slip) * (0.35 + 0.65 * rand(floor((at - slip) / 7.0) + floor(9.0 * light.x + 7.0 * light.y)));
    float3 shine = leaf * (0.62 - 0.45 * ramp(0.1, 0.9, r)) * (0.65 + 0.35 * pressed(at));
    shine += mix(leaf, float3(1.0, 0.95, 0.75), 0.6) * dust * (0.95 - 0.5 * r);
    return glossy(burnIn(c, grade(shine, 1.0, 1.25, 1.1)), at, 0.8);
}
"""

/** Amazing Rare: star dust, in whatever colour the light has there. */
private const val AMAZING_RARE = """
float3 foil(float3 c, float2 at) {
    float r = away(at);
    float3 base = mix(float3(0.08, 0.12, 0.10), hsl(150.0, 0.45, 0.80), ramp(0.1, 0.9, r));
    float dust = glitter(at + 3.0 * (light - 0.5));
    float other = glitter(at * 0.93 + 71.0 - 4.0 * (light - 0.5));
    // Burnt into the dust, so only its grains are left to shine.
    float3 shine = 1.0 - min((1.0 - base) / max(float3(dust), 0.02), 1.0);
    shine = softLight(max(shine, 0.55 * base * other), float3(other));
    float t = along(at, 133.0, float2(4.0, 8.0), 0.5 + (0.5 - drift()) * 3.0) / 0.05;
    shine = withLum(pillar(t), lum(shine));
    float3 glow = pillar(t) * 0.8 * (0.16 * (1.0 - ramp(0.1, 0.6, r)) + 0.09);
    return glossy(burnIn(c, grade(max(shine, glow), 1.25, 1.1, 1.3)), at, 0.7);
}
"""

/** Trainer Gallery: a soft pearly lustre with no figure in it. */
private const val TRAINER_GALLERY = """
float3 foil(float3 c, float2 at) {
    float3 shine = veil(along(at, -22.0, float2(3.0, 4.0), float2(0.0, drift().y)) / 0.05);
    float r = away(at);
    float3 pool = float3(mix(0.62, 0.36, ramp(0.0, 0.9, r)));
    shine = grade(hardLight(shine, pool), 0.62 + 0.3 * offCentre(), 1.9, 1.15);
    float3 lit = burnIn(c, 0.6 * grade(shine, 1.0, 1.0, 0.7));
    float3 glare = mix(float3(1.0), float3(0.31, 0.39, 0.39), ramp(0.1, 0.65, r));
    return mix(lit, softLight(lit, glare), 0.8);
}
"""

/** Holofoil Rare: upright pillars of light. */
private const val HOLO_RARE = """
float3 hue(float i) {
    i = mod(i, 5.0);
    if (i < 0.5) return float3(0.79, 0.16, 0.95);
    if (i < 1.5) return float3(0.05, 0.74, 0.91);
    if (i < 2.5) return float3(0.13, 0.91, 0.52);
    if (i < 3.5) return float3(0.93, 0.87, 0.06);
    return float3(0.97, 0.05, 0.21);
}
// Two bright lines and a wide gap; `every` in the same percent of a background twice as wide.
float beams(float2 at, float position, float every) {
    float t = mod(100.0 * along(at, 90.0, float2(2.0), float2(position, 0.5)), every) / 3.0;
    float first = ramp(2.0, 3.0, t) * (1.0 - ramp(3.0, 3.5, t));
    float second = ramp(3.5, 4.0, t) * (1.0 - ramp(4.0, 5.0, t));
    return 0.7 * (first + second);
}
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float t = 14.0 * along(at, 110.0, float2(4.0), (0.5 - g) * float2(2.6, 3.5) + 0.5);
    float3 rainbow = mix(hue(floor(t)), hue(floor(t) + 1.0), fract(t));
    float3 lines = float3(0.4 * step(0.5, fract(at.x / 4.0)));
    float3 shine = overlay(lines, rainbow);
    float a = beams(at, (0.5 - g.x) * 1.65 + 0.5 + 0.5 * g.y, 42.0);
    float b = beams(at, (0.5 - g.x) * -0.9 + 0.5 - 0.75 * g.y, 30.0);
    float beam = clamp(1.27 * (a + b - a * b) - 0.05, 0.0, 1.0);
    shine = hardLight(mix(shine, rainbow * 0.75, 0.45), float3(beam));
    float r = away(at);
    shine = withLum(shine, clamp(lum(shine) * (1.55 - 1.5 * r), 0.0, 1.0));
    return glossy(burnIn(c, grade(shine, 1.1, 1.15, 1.25)), at, 0.8);
}
"""
