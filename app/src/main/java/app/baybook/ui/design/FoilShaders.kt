package app.baybook.ui.design

import app.baybook.domain.model.Star

/*
 * The foils themselves, ported layer by layer from pokemon-cards-css by Simon Goellner
 * (@simeydotme), GPL-3.0, https://github.com/simeydotme/pokemon-cards-css. The numbers are
 * that project's, in CSS's own terms, and the layers are put together by CSS's rules, so a
 * foil may well swallow a title, as it does there. Its images are not used: glitter is worked
 * out here, and so is the engraving, which there is drawn by hand for every card.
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
float3 burn(float3 b, float3 s) { return 1.0 - min((1.0 - b) / max(s, 0.001), 1.0); }
float3 withLum(float3 c, float l) {
    c += l - lum(c);
    float low = min(c.r, min(c.g, c.b));
    float high = max(c.r, max(c.g, c.b));
    if (low < 0.0) c = l + (c - l) * l / max(l - low, 0.001);
    if (high > 1.0) c = l + (c - l) * (1.0 - l) / max(high - l, 0.001);
    return c;
}
float sat(float3 c) { return max(c.r, max(c.g, c.b)) - min(c.r, min(c.g, c.b)); }
float3 withSat(float3 c, float s) { return (c - min(c.r, min(c.g, c.b))) * s / max(sat(c), 0.001); }
float3 hue(float3 b, float3 s) { return withLum(withSat(s, sat(b)), lum(b)); }
float3 saturation(float3 b, float3 s) { return withLum(withSat(b, sat(s)), lum(b)); }

// A layer on what is below it, `blended` where both are solid.
float4 lay(float4 b, float4 s, float3 blended) {
    float a = s.a + b.a * (1.0 - s.a);
    float3 c = s.a * mix(s.rgb, blended, b.a) + (1.0 - s.a) * b.a * b.rgb;
    return float4(c / max(a, 0.001), a);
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
// How far from the light, 1 at the farthest corner of a background `scale` times the card.
float away(float2 at, float2 scale, float2 position) {
    float2 box = whole() * scale;
    return distance(at, position * (whole() - box) + light * box) / length(max(light, 1.0 - light) * box);
}
float ramp(float from, float to, float x) { return clamp((x - from) / (to - from), 0.0, 1.0); }
// A gradient through three colours, some of them see-through.
float4 pool(float r, float3 stops, float4 a, float4 b, float4 c) {
    float4 p = mix(float4(a.rgb * a.a, a.a), float4(b.rgb * b.a, b.a), ramp(stops.x, stops.y, r));
    p = mix(p, float4(c.rgb * c.a, c.a), ramp(stops.y, stops.z, r));
    return float4(p.rgb / max(p.a, 0.001), p.a);
}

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
float3 glitter(float2 at) {
    float fine = pow(rand(floor(at * 1.25)), 5.0);
    float2 cell = floor(at / 3.2);
    float2 spot = float2(rand(cell + 11.0), rand(cell + 37.0)) * 0.6 + 0.2;
    float big = step(0.86, rand(cell)) * (1.0 - smoothstep(0.14, 0.34, distance(fract(at / 3.2), spot)));
    return float3(max(0.8 * fine, big));
}

float tone(float2 at) { return lum(float3(card.eval(clamp(at, float2(1.0), whole() - 1.0) * size.x / 300.0).rgb)); }
// Fine lines pressed into the card that bend with the picture and stop at its outlines, so
// that the light seems to lie on the things in it.
float engraving(float2 at) {
    float n = tone(at - float2(0.0, 5.0));
    float s = tone(at + float2(0.0, 5.0));
    float w = tone(at - float2(5.0, 0.0));
    float e = tone(at + float2(5.0, 0.0));
    float far = tone(at - float2(9.0)) + tone(at + float2(9.0)) + tone(at + float2(9.0, -9.0)) + tone(at + float2(-9.0, 9.0));
    float relief = (n + s + w + e + far) / 8.0;
    float outline = length(float2(e - w, s - n));
    float turn = at.y / 2.6 + 5.0 * relief + 0.5 * sin(at.x / 23.0) + 0.35 * sin(at.x / 9.0 + at.y / 31.0);
    float line = 0.5 + 0.5 * cos(6.2832 * turn);
    return line * (1.0 - 0.85 * smoothstep(0.25, 0.7, outline));
}
// How bright the pressed foil is there, and how much of the shine it lets out.
float leaf(float line) { return 0.55 * line * line * line; }
float hold(float line) { return min(1.0, 1.3 * line); }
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

/** Metal slashes under bands of coloured light, seen through the engraving. */
private const val SLASHES = """
float3 slashes(float t) {
    t = 12.0 * fract(t / 0.12);
    float3 dark = float3(0.055, 0.082, 0.18);
    float3 edge = hsl(180.0, 0.10, 0.60);
    float3 c = mix(dark, edge, ramp(0.0, 3.8, t));
    c = mix(c, hsl(180.0, 0.29, 0.66), ramp(3.8, 4.5, t));
    c = mix(c, edge, ramp(4.5, 5.2, t));
    return mix(c, dark, ramp(5.2, 10.0, t));
}
float3 sheen(float2 at, float line, float2 scale, float2 position, float tall, float turn) {
    float2 g = drift();
    float4 shade = pool(away(at, float2(2.0, 1.0), g), float3(0.12, 0.20, 1.20),
        float4(0.0, 0.0, 0.0, 0.10), float4(0.0, 0.0, 0.0, 0.15), float4(0.0, 0.0, 0.0, 0.25));
    float3 metal = slashes(along(at, 133.0, scale, position));
    metal = lay(shade, float4(metal, 1.0), hardLight(shade.rgb, metal)).rgb;
    float3 colour = pillar(along(at, 0.0, float2(2.0, tall), float2(0.0, g.y)) / 0.05 - 1.0 + turn);
    return softLight(hue(metal, colour), float3(leaf(line)));
}
"""

/** Pokemon V, full art: two sets of slashes running against each other. */
private const val FULL_ART = """
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float2 p = float2(g.x + 0.2 * g.y, g.y);
    float line = engraving(at);
    float middle = offCentre();
    float3 shine = sheen(at, line, float2(3.0, 1.0), p, 7.0, 0.0);
    float3 across = grade(sheen(at, line, float2(1.95, 1.0), -p, 4.0, 5.0), 0.8 + 0.4 * middle, 1.5, 1.25);
    shine = mix(shine, exclusion(shine, across), hold(line));
    shine = mix(shine, overlay(shine, float3(1.0)), 0.75 * (1.0 - ramp(0.0, 0.4, away(at, float2(1.0), float2(0.0)))));
    c = mix(c, dodge(c, grade(shine, 0.4 + 0.4 * middle, 1.4, 2.25)), hold(line));
    float4 glare = pool(away(at, float2(1.2, 1.5), float2(0.5)), float3(0.05, 0.60, 1.50),
        float4(float3(0.75), 1.0), float4(hsl(200.0, 0.05, 0.35), 1.0), float4(hsl(320.0, 0.40, 0.10), 1.0));
    return mix(c, hardLight(c, grade(glare.rgb, 1.0, 1.2, 1.0)), 0.75);
}
"""

/** Trainer, full art: the same slashes, paler, with the light pooled on them. */
private const val TRAINER_HOLO = """
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float2 p = float2(g.x + 0.2 * g.y, g.y);
    float line = engraving(at);
    float middle = offCentre();
    float3 shine = sheen(at, line, float2(3.0, 1.0), p, 7.0, 0.0);
    float3 across = grade(sheen(at, line, float2(1.95, 1.0), -p, 4.0, 5.0), 0.85 + 0.4 * middle, 2.0, 0.5);
    shine = mix(shine, exclusion(shine, across), hold(line));
    shine = mix(shine, float3(1.0), 0.5 * (1.0 - ramp(0.0, 0.8, away(at, float2(1.0), float2(0.0)))));
    c = mix(c, dodge(c, grade(shine, 0.8 + 0.05 * middle, 1.75, 1.2)), hold(line));
    float4 glare = pool(away(at, float2(1.7), float2(0.5)), float3(0.05, 0.60, 1.50),
        float4(float3(0.75), 1.0), float4(hsl(200.0, 0.05, 0.35), 1.0), float4(hsl(320.0, 0.40, 0.10), 1.0));
    return mix(c, c * grade(glare.rgb, 1.5, 1.4, 1.0), 0.75);
}
"""

/**
 * Secret Rare: gold leaf, engraved, with glitter pressed into it. The cards there are printed
 * in gold to begin with, so the cover is too.
 */
private const val SECRET_RARE = """
float3 foil(float3 c, float2 at) {
    float r = away(at, float2(1.0), float2(0.0));
    float middle = offCentre();
    float line = engraving(at);
    float2 q = at - 0.5 * whole();
    float turn = 4.0 * fract(atan(q.x, -q.y) / 6.2832);
    float3 wheel = turn < 3.0 ? pillar(3.0 + turn) : mix(pillarAt(0.0), pillarAt(3.0), turn - 3.0);
    float4 night = pool(r, float3(0.10, 0.90, 2.0), float4(0.0, 0.0, 0.0, 0.98), float4(float3(0.95), 0.15), float4(float3(0.95), 0.15));
    float3 shine = lay(night, float4(wheel, 1.0), overlay(night.rgb, wheel)).rgb;
    shine = softLight(hardLight(shine, glitter(at + 7.0)), glitter(at));
    float3 gold = mix(hsl(46.0, 0.95, 0.50), hsl(52.0, 1.0, 0.69), along(at, 45.0, float2(1.0), float2(0.0)));
    gold *= mix(hsl(10.0, 0.20, 0.90), float3(0.0), ramp(0.10, 0.70, r));
    gold = grade(hardLight(gold, float3(leaf(line))), 1.25, 1.25, 0.35);
    shine = mix(shine, max(shine, gold), 0.8);
    shine = overlay(shine, grade(glitter(at + 19.0 + 2.0 * light), 0.6 + 0.6 * middle, 1.5, 1.0));
    float ink = lum(c);
    float3 print = mix(float3(0.13, 0.08, 0.02), float3(0.80, 0.60, 0.20), ramp(0.0, 0.6, ink));
    c = mix(c, mix(print, float3(1.0, 0.94, 0.70), ramp(0.6, 1.0, ink)), 0.8);
    c = mix(c, dodge(c, grade(shine, 0.4 + 0.2 * middle, 1.0, 2.7)), hold(line));
    float4 glare = pool(r, float3(0.0, 1.8, 3.0), float4(hsl(45.0, 0.08, 0.80), 0.3), float4(hsl(22.0, 0.15, 0.12), 1.0), float4(0.0));
    return mix(c, hardLight(c, grade(glare.rgb, 1.3, 1.5, 1.0)), glare.a);
}
"""

/** Amazing Rare: star dust, in whatever colour the light has there. */
private const val AMAZING_RARE = """
float3 foil(float3 c, float2 at) {
    float r = away(at, float2(1.0), float2(0.0));
    float line = engraving(at);
    float4 mist = pool(r, float3(0.10, 0.50, 0.90),
        float4(hsl(150.0, 0.20, 0.10), 1.0), float4(hsl(177.0, 0.22, 0.80), 0.1), float4(float3(0.95), 0.98));
    float3 dust = glitter(at + 7.0);
    float3 shine = lay(mist, float4(dust, 1.0), burn(mist.rgb, dust)).rgb;
    shine = grade(softLight(shine, glitter(at)), 1.0, 1.0, 1.0);
    float4 warm = pool(r, float3(0.10, 0.50, 0.60),
        float4(hsl(50.0, 0.20, 0.90), 0.95), float4(0.71, 0.545, 0.643, 0.5), float4(0.0, 0.0, 0.0, 1.0));
    float3 pressed = lay(warm, float4(float3(leaf(line)), 1.0), burn(warm.rgb, float3(leaf(line)))).rgb;
    shine = mix(shine, max(shine, pressed), 0.5);
    float3 colour = pillar(along(at, 133.0, float2(4.0, 8.0), 0.5 + (0.5 - drift()) * 3.0) / 0.05 + 4.0);
    shine = saturation(shine, grade(colour, 0.75 - 0.5 * offCentre(), 1.0, 1.0));
    c = mix(c, dodge(c, grade(shine, 1.0, 1.0, 0.9)), hold(line));
    float4 glare = pool(r, float3(0.0, 0.45, 1.20),
        float4(hsl(50.0, 0.20, 0.90), 0.45), float4(hsl(150.0, 0.20, 0.30), 0.45), float4(0.0, 0.0, 0.0, 0.9));
    float4 more = pool(r, float3(0.0, 0.45, 0.90),
        float4(hsl(50.0, 0.20, 0.90), 0.75), float4(hsl(150.0, 0.20, 0.30), 0.65), float4(0.0, 0.0, 0.0, 1.0));
    more = float4(grade(more.rgb, 1.0, 1.5, 1.0), more.a * hold(line));
    glare = lay(glare, more, overlay(glare.rgb, more.rgb));
    return mix(c, overlay(c, grade(glare.rgb, 0.9, 2.0, 1.0)), glare.a);
}
"""

/** Holofoil Rare: upright pillars of light. */
private const val HOLO_RARE = """
float3 bright(float i) {
    i = mod(i, 5.0);
    if (i < 0.5) return float3(0.788, 0.161, 0.945);
    if (i < 1.5) return float3(0.051, 0.741, 0.914);
    if (i < 2.5) return float3(0.129, 0.914, 0.522);
    if (i < 3.5) return float3(0.933, 0.875, 0.063);
    return float3(0.973, 0.055, 0.208);
}
float3 bars(float t, float every) {
    t = 2.0 + mod(t / 0.03 - 2.0, every);
    float one = ramp(2.0, 3.0, t) * (1.0 - ramp(3.0, 3.5, t));
    float two = ramp(3.5, 4.0, t) * (1.0 - ramp(4.0, 5.0, t));
    return float3(0.7 * (one + two));
}
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float r = away(at, float2(1.0), float2(0.0));
    float t = 14.0 * along(at, 110.0, float2(4.0), (0.5 - g) * float2(2.6, 3.5) + 0.5);
    float3 shine = overlay(float3(0.4 * step(0.5, fract(at.x / 4.0))), mix(bright(floor(t)), bright(floor(t) + 1.0), fract(t)));
    float3 one = bars(along(at, 90.0, float2(2.0), float2((0.5 - g.x) * 1.65 + 0.5 + 0.5 * g.y, 0.0)), 12.0);
    float3 two = bars(along(at, 90.0, float2(2.0), float2((g.x - 0.5) * 0.9 + 0.5 - 0.75 * g.y, 0.0)), 8.0);
    shine = hardLight(shine, grade(screen(two, one), 1.15, 1.1, 1.0));
    float4 lamp = pool(r, float3(0.0, 0.25, 0.90), float4(float3(0.90), 0.8), float4(float3(0.78), 0.1), float4(0.0, 0.0, 0.0, 1.0));
    shine = mix(shine, withLum(shine, lum(grade(lamp.rgb, 0.6, 4.0, 1.0))), lamp.a);
    c = dodge(c, grade(shine, 1.1, 1.1, 1.2));
    float4 glare = pool(r, float3(0.10, 0.20, 0.90), float4(float3(1.0), 0.8), float4(float3(1.0), 0.65), float4(0.0, 0.0, 0.0, 0.5));
    float4 more = pool(r, float3(0.05, 0.55, 1.10), float4(hsl(180.0, 1.0, 0.95), 1.0), float4(float3(0.39), 0.25), float4(0.0, 0.0, 0.0, 0.36));
    more.rgb = grade(more.rgb, 0.6, 3.0, 1.0);
    glare = lay(glare, more, overlay(glare.rgb, more.rgb));
    return mix(c, overlay(c, grade(glare.rgb, 0.8, 1.5, 1.0)), 0.8 * glare.a);
}
"""

/** Seven deep colours in turn, for the two rainbow foils. */
private const val SPECTRUM = """
float3 deep(float i) {
    i = mod(i, 7.0);
    if (i < 0.5) return hsl(0.0, 0.57, 0.37);
    if (i < 1.5) return hsl(40.0, 0.53, 0.39);
    if (i < 2.5) return hsl(90.0, 0.60, 0.35);
    if (i < 4.5) return hsl(180.0, 0.60, 0.35);
    if (i < 5.5) return hsl(210.0, 0.57, 0.39);
    return hsl(280.0, 0.55, 0.31);
}
float3 spectrum(float2 at, float degrees, float2 position) {
    float t = 21.0 * clamp(along(at, degrees, float2(4.0), position), 0.0, 1.0);
    return mix(deep(floor(t)), deep(floor(t) + 1.0), fract(t));
}
"""

/**
 * Rainbow Rare: glittering colours crossing, the engraving dark in them. The cards there are
 * printed in pale rainbow colours to begin with, so the cover is too.
 */
private const val RAINBOW_RARE = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float2 slow = 0.25 + 0.5 * light;
    float3 dust = glitter(at);
    float line = engraving(at);
    float3 sweep = mix(deep(0.0), deep(4.0), clamp(along(at, -45.0, float2(2.0), slow), 0.0, 1.0));
    float3 shine = withLum(softLight(spectrum(at, -30.0, slow), dust), lum(sweep));
    shine = mix(shine, min(shine, float3(min(2.5 * leaf(line), 1.0))), 0.6 * (middle + 0.4) * hold(line));
    shine = dodge(shine, grade(softLight(spectrum(at, -60.0, light), dust), 0.55 + 0.3 * middle, 2.0, 1.0));
    float ink = lum(c);
    float3 print = pillar(5.0 * along(at, 150.0, float2(1.0), float2(0.0)) + 2.0 * ink);
    c = mix(c, mix(print * (0.25 + 1.1 * ink), float3(1.0), 0.6 * ramp(0.55, 1.0, ink)), 0.75);
    c = mix(c, dodge(c, grade(shine, 0.6 + 0.25 * middle, 2.2, 0.75)), hold(line));
    float4 glare = pool(away(at, float2(1.0), float2(0.0)), float3(0.0, 0.30, 1.20),
        float4(float3(0.80), 1.0), float4(hsl(187.0, 0.10, 0.85), 0.25), float4(hsl(197.0, 0.06, 0.25), 1.0));
    return mix(c, hardLight(c, grade(glare.rgb, 0.9, 1.75, 1.0)), 0.9 * middle * glare.a);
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
float3 veil(float t) { t = t / 0.05 - 1.0; return mix(veilAt(floor(t)), veilAt(floor(t) + 1.0), fract(t)); }
"""

/** VMax, alternate art: the same colours, deeper and full of glitter. */
private const val RAINBOW_ALT = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float2 g = drift();
    float3 dust = glitter(at);
    float line = engraving(at);
    float3 bands = veil(along(at, 133.0, float2(2.0, 4.0), float2(0.0, g.y)));
    float3 shine = overlay(spectrum(at, -30.0, 1.5 * g), dust);
    shine = mix(shine, withLum(shine, lum(bands)), 0.75);
    shine = mix(shine, dodge(shine, grade(float3(leaf(line)), 1.5, 1.5, 1.0)), 0.4 * (middle + 0.6) * hold(line));
    float3 across = grade(overlay(spectrum(at, -60.0, -1.5 * g), dust), 0.6 + 0.5 * middle, 3.0, 1.0);
    shine = mix(shine, dodge(shine, across), min(1.2 - 0.5 * middle, 1.0));
    c = mix(c, dodge(c, grade(shine, 0.3 + 0.3 * middle, 3.0, 1.8)), hold(line));
    float4 glare = pool(away(at, float2(1.0), float2(0.0)), float3(0.0, 0.45, 1.0),
        float4(hsl(50.0, 0.20, 0.90), 0.75), float4(hsl(150.0, 0.20, 0.30), 0.65), float4(0.0, 0.0, 0.0, 1.0));
    return mix(c, overlay(c, grade(glare.rgb, 0.9, 2.0, 1.0)), 0.75 * glare.a);
}
"""

/** Trainer Gallery: a soft pearly lustre with no figure in it. */
private const val TRAINER_GALLERY = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float4 shine = float4(veil(along(at, -22.0, float2(3.0, 4.0), float2(0.0, drift().y))), 0.75);
    float2 lamp = 0.25 + 0.5 * light;
    float2 box = whole() * float2(4.0, 5.0);
    float2 q = (at - 0.5 * (whole() - box) - lamp * box) / (max(lamp, 1.0 - lamp) * box);
    float4 glow = pool(length(q) / 1.4142, float3(0.05, 0.40, 1.20),
        float4(1.0), float4(hsl(300.0, 1.0, 0.11), 0.6), float4(float3(0.22), 1.0));
    glow.rgb = grade(glow.rgb, 0.4 + 0.2 * middle, 0.85, 1.1);
    shine = lay(shine, glow, hardLight(shine.rgb, glow.rgb));
    c = mix(c, dodge(c, grade(shine.rgb, 0.5 + 0.3 * middle, 2.3, 1.0)), shine.a);
    float4 glare = pool(away(at, float2(1.0), float2(0.0)), float3(0.10, 0.35, 0.60),
        float4(1.0), float4(float3(1.0), 0.6), float4(hsl(180.0, 0.11, 0.35), 1.0));
    return mix(c, softLight(c, glare.rgb), glare.a);
}
"""
