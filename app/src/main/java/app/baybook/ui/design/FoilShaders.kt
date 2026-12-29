package app.baybook.ui.design

import app.baybook.domain.model.Star

/*
 * The foils themselves, ported layer by layer from pokemon-cards-css by Simon Goellner
 * (@simeydotme), GPL-3.0, https://github.com/simeydotme/pokemon-cards-css. The numbers are
 * that project's, in CSS's own terms, and the layers are put together by CSS's rules, so a
 * foil may well swallow a title, as it does there. Its images are not used: the glitter and the
 * figures pressed into the foils are drawn here by formula.
 *
 * A foil only ever adds light: the cover keeps its own colours, but for the two whose cards
 * are printed in gold or in rainbow colours to begin with. Dyeing the rest was tried, and ugly.
 */

/**
 * The shader for a cover. Most books carry no star, so theirs is the quietest foil, a soft
 * lustre without a pattern; the loud ones are for the books a reader has picked out.
 */
internal fun foilShader(star: Star?): String = CSS + when (star) {
    null -> VEIL + TRAINER_GALLERY
    Star.RED -> SLASHES + V_REGULAR
    Star.GOLD -> GLITTER + MAZE + SECRET_RARE
    Star.GREEN -> GLITTER + AMAZING_RARE
    Star.BLUE -> HOLO_RARE
    Star.PURPLE -> RADIANT
    Star.PINK -> COSMOS
    Star.RAINBOW -> GLITTER + RINGS + SPECTRUM + RAINBOW_RARE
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
float3 dodge(float3 b, float3 s) { return min(b / max(1.0 - s, 0.001), 1.0); }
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
// One pressed line for every whole number, its edges soft over a pixel whatever the size.
float pressed(float turn) { return 0.5 + 0.5 * cos(6.2832 * turn); }
// How bright the pressed foil is there, and how much of the shine it lets out.
float leaf(float line) { return 0.55 * line * line * line; }
float hold(float line) { return 0.3 + 0.7 * line; }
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

/**
 * Loose flakes, each round, of its own size and facing its own way, so that one flashes as the
 * card turns while its neighbour goes out. `grain` is the room a flake has.
 */
private const val GLITTER = """
float3 flakes(float2 at, float grain, float share, float seed) {
    float2 cell = floor(at / grain);
    float big = rand(cell + seed + 5.0);
    float radius = grain * mix(0.13, 0.30, big * big * big);
    float2 spot = cell * grain + mix(float2(radius), float2(grain - radius), float2(rand(cell + seed + 11.0), rand(cell + seed + 37.0)));
    float soft = 0.7 * 300.0 / size.x;
    float shape = 1.0 - smoothstep(radius - soft, radius + soft, distance(at, spot));
    float facing = rand(cell + seed + 71.0);
    float turned = dot(light - 0.5, float2(cos(6.2832 * facing), sin(6.2832 * facing)));
    float flash = pow(0.5 + 0.5 * cos(6.2832 * (rand(cell + seed + 97.0) + 1.6 * turned)), 5.0);
    float3 colour = mix(pillar(1.0 + 2.0 * fract(facing + turned)), float3(1.0), 0.75 * flash * flash);
    return step(rand(cell + seed), share) * shape * flash * colour;
}
float3 glitter(float2 at) {
    float2 turned = float2(0.8 * at.x - 0.6 * at.y, 0.6 * at.x + 0.8 * at.y);
    return max(flakes(at, 6.0, 0.6, 0.0), max(flakes(turned, 3.9, 0.7, 130.0), 0.8 * flakes(at + 3.0, 2.8, 0.7, 260.0)));
}
"""

/** Lines turning square corners into one another, slantwise, like a maze. */
private const val MAZE = """
float figure(float2 at) {
    float2 q = float2(at.x + at.y, at.y - at.x) * 0.7071 / 42.0;
    float2 cell = floor(q);
    q = fract(q);
    float way = floor(4.0 * rand(cell + 3.0));
    if (mod(way, 2.0) > 0.5) q.x = 1.0 - q.x;
    if (way > 1.5) q.y = 1.0 - q.y;
    return pressed(6.0 * max(q.x, q.y) + 0.5);
}
"""

/** Rings round the middle of the card, drawn out toward two corners. */
private const val RINGS = """
float figure(float2 at) {
    float2 q = at - 0.5 * whole();
    float2 turned = float2(q.x + q.y, 0.55 * (q.y - q.x)) * 0.7071;
    return pressed((length(turned) + 9.0 * sin(3.0 * atan(turned.y, turned.x))) / 8.0);
}
"""

/** Metal slashes under bands of coloured light, with a fine grain in them. */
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
float3 sheen(float2 at, float grain, float2 scale, float2 position, float tall, float turn) {
    float2 g = drift();
    float4 shade = pool(away(at, float2(2.0, 1.0), g), float3(0.12, 0.20, 1.20),
        float4(0.0, 0.0, 0.0, 0.10), float4(0.0, 0.0, 0.0, 0.15), float4(0.0, 0.0, 0.0, 0.25));
    float3 metal = slashes(along(at, 133.0, scale, position));
    metal = lay(shade, float4(metal, 1.0), hardLight(shade.rgb, metal)).rgb;
    float3 colour = pillar(along(at, 0.0, float2(2.0, tall), float2(0.0, g.y)) / 0.05 - 1.0 + turn);
    return screen(hue(metal, colour), float3(grain));
}
// Smooth between its points, or it is squares.
float speckle(float2 at) {
    float2 cell = floor(at);
    float2 f = smoothstep(0.0, 1.0, at - cell);
    float n = mix(mix(rand(cell), rand(cell + float2(1.0, 0.0)), f.x), mix(rand(cell + float2(0.0, 1.0)), rand(cell + 1.0), f.x), f.y);
    return n * n * n;
}
"""

/** Pokemon V: broad slanting bars of light, a sparkle in them. */
private const val V_REGULAR = """
float3 foil(float3 c, float2 at) {
    float2 g = drift();
    float grain = 0.32 * speckle(at * 0.9);
    float3 shine = sheen(at, grain, float2(3.0, 1.0), g, 7.0, 0.0);
    float3 across = grade(sheen(at, grain, float2(1.95, 1.0), -g, 4.0, 5.0), 1.0, 2.5, 1.75);
    shine = grade(softLight(shine, across), 0.7, 2.0, 0.5);
    c = dodge(c, shine);
    float4 glare = pool(away(at, float2(1.0), float2(0.0)), float3(0.0, 0.45, 1.30),
        float4(1.0), float4(hsl(210.0, 0.03, 0.54), 0.33), float4(float3(0.2), 0.9));
    return mix(c, hardLight(c, grade(glare.rgb, 0.9, 1.75, 1.0)), 0.5 * glare.a);
}
"""

/** Cosmos: planets, swirls and star dust at three depths, each moving at its own speed. */
private const val COSMOS = """
float3 band(float i) {
    i = mod(i, 12.0);
    i = i > 5.5 ? 11.0 - i : i;
    if (i < 0.5) return hsl(53.0, 0.65, 0.60);
    if (i < 1.5) return hsl(93.0, 0.56, 0.50);
    if (i < 2.5) return hsl(176.0, 0.54, 0.49);
    if (i < 3.5) return hsl(228.0, 0.59, 0.55);
    if (i < 4.5) return hsl(283.0, 0.60, 0.55);
    return hsl(326.0, 0.59, 0.51);
}
float3 bands(float2 at, float from) {
    float t = along(at, 82.0, float2(4.0, 9.0), from + (1.0 - 2.0 * from) * light) / 0.04 + 2.2;
    return mix(band(floor(t)), band(floor(t) + 1.0), fract(t));
}
// Discs up to `most` across the middle, few of them that big; `many` is the share of cells with one.
float discs(float2 at, float room, float most, float many, float seed) {
    float2 q = at / room;
    float2 cell = floor(q) + seed;
    float big = mix(0.35, 1.0, pow(rand(cell + 61.0), 2.0)) * most / room;
    float2 spot = mix(float2(big), float2(1.0 - big), float2(rand(cell + 5.0), rand(cell + 23.0)));
    float soft = 0.8 * 300.0 / size.x / room;
    // Ruled across, as they are printed.
    float ruled = 0.8 + 0.2 * pressed(at.y / 2.6);
    return step(1.0 - many, rand(cell)) * ruled * (1.0 - smoothstep(big - soft, big + soft, distance(fract(q), spot)));
}
// A few spirals, two arms each.
float swirl(float2 at) {
    float2 q = at / 150.0 + 0.2;
    float2 cell = floor(q);
    float2 d = fract(q) - 0.5;
    float r = length(d);
    float arm = pow(0.5 + 0.5 * sin(2.0 * atan(d.y, d.x) + 30.0 * r + 6.0 * rand(cell)), 3.0);
    return step(0.45, rand(cell + 3.0)) * arm * smoothstep(0.02, 0.06, r) * (1.0 - smoothstep(0.10, 0.34, r));
}
float3 foil(float3 c, float2 at) {
    float r = away(at, float2(1.0), float2(0.0));
    float2 tip = light - 0.5;
    float4 night = pool(r, float3(0.05, 0.60, 1.30), float4(hsl(204.0, 1.0, 0.95), 0.8), float4(hsl(230.0, 0.40, 0.45), 0.9), float4(hsl(250.0, 0.30, 0.15), 1.0));
    c = mix(c, overlay(c, night.rgb), 0.75 * night.a);
    // The fine dust gathers in the spirals and is thin elsewhere.
    float dust = max(discs(at, 3.4, 0.75, 0.9, 3.0), discs(at + 1.0, 2.5, 0.6, 0.9, 53.0));
    float arm = swirl(at);
    float far = max(dust * (0.06 + arm) + 0.22 * arm, max(discs(at, 9.0, 0.9, 0.5, 83.0), discs(at, 21.0, 2.8, 0.6, 3.0)));
    float3 shine = bands(at, 0.10) * far * (1.3 - 0.6 * r);
    shine = screen(shine, grade(bands(at, 0.20), 1.25, 1.75, 1.0) * discs(at + 40.0 - 5.0 * tip, 37.0, 4.6, 0.6, 13.0));
    shine = screen(shine, grade(bands(at, 0.35), 1.35, 1.75, 1.0) * discs(at + 90.0 - 12.0 * tip, 66.0, 7.0, 0.6, 29.0));
    shine = screen(shine, 0.22 * bands(at, 0.10) * (1.0 - ramp(0.0, 0.8, r)));
    return screen(dodge(c, 0.75 * shine), 0.45 * shine);
}
"""

/**
 * Secret Rare: gold leaf with a maze and a little glitter pressed into it. The cards there are printed
 * in gold to begin with, so the cover is too.
 */
private const val SECRET_RARE = """
float3 foil(float3 c, float2 at) {
    float r = away(at, float2(1.0), float2(0.0));
    float middle = offCentre();
    float line = mix(0.6, figure(at), 0.6);
    float2 q = at - 0.5 * whole();
    float turn = 4.0 * fract(atan(q.x, -q.y) / 6.2832);
    float3 wheel = turn < 3.0 ? pillar(3.0 + turn) : mix(pillarAt(0.0), pillarAt(3.0), turn - 3.0);
    float4 night = pool(r, float3(0.10, 0.90, 2.0), float4(0.0, 0.0, 0.0, 0.98), float4(float3(0.95), 0.15), float4(float3(0.95), 0.15));
    float3 shine = lay(night, float4(wheel, 1.0), overlay(night.rgb, wheel)).rgb;
    float3 dust = float3(lum(glitter(at)));
    shine = mix(float3(lum(shine)), shine, 0.35);
    shine = softLight(hardLight(shine, 0.3 + 0.7 * dust), 0.35 + 0.65 * dust);
    float3 gold = mix(hsl(46.0, 0.95, 0.50), hsl(52.0, 1.0, 0.69), along(at, 45.0, float2(1.0), float2(0.0)));
    gold *= mix(hsl(10.0, 0.20, 0.90), float3(0.0), ramp(0.10, 0.70, r));
    gold = grade(hardLight(gold, float3(leaf(line))), 1.25, 1.25, 0.35);
    shine = mix(shine, max(shine, gold), 0.8);
    shine = overlay(shine, 0.4 + 0.6 * dust);
    float ink = lum(c);
    float3 print = mix(float3(0.13, 0.08, 0.02), float3(0.80, 0.60, 0.20), ramp(0.0, 0.6, ink));
    c = mix(c, mix(print, float3(1.0, 0.97, 0.84), ramp(0.6, 1.0, ink)), 0.8);
    c = mix(c, dodge(c, grade(shine, 0.4 + 0.2 * middle, 1.0, 2.7)), hold(line));
    float4 glare = pool(r, float3(0.0, 1.8, 3.0), float4(hsl(45.0, 0.08, 0.80), 0.3), float4(hsl(22.0, 0.15, 0.12), 1.0), float4(0.0));
    return mix(c, hardLight(c, grade(glare.rgb, 1.3, 1.5, 1.0)), glare.a);
}
"""

/** Amazing Rare: loose dust in greens and gold. */
private const val AMAZING_RARE = """
float3 foil(float3 c, float2 at) {
    float r = away(at, float2(1.0), float2(0.0));
    float4 glare = pool(r, float3(0.0, 0.45, 1.20),
        float4(hsl(50.0, 0.20, 0.90), 0.45), float4(hsl(150.0, 0.20, 0.30), 0.45), float4(0.0, 0.0, 0.0, 0.9));
    c = mix(c, overlay(c, grade(glare.rgb, 0.9, 2.0, 1.0)), glare.a);
    return screen(c, glitter(at));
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
    float3 shine = overlay(float3(0.4 * pressed(at.x / 4.0)), mix(bright(floor(t)), bright(floor(t) + 1.0), fract(t)));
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
    return mix(c, overlay(c, grade(glare.rgb, 0.98, 1.5, 1.0)), 0.88 * glare.a);
}
"""

/** Seven deep colours in turn. */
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
 * Rainbow Rare: glittering colours crossing, faint rings in them. The cards there are
 * printed in pale rainbow colours to begin with, so the cover is too.
 */
private const val RAINBOW_RARE = """
float3 foil(float3 c, float2 at) {
    float middle = offCentre();
    float2 slow = 0.25 + 0.5 * light;
    // Barely there: what is seen on the real card is the colours, soft and matt.
    float line = mix(0.6, figure(at), 0.3);
    float3 dust = float3(0.38 + 0.62 * lum(glitter(at)));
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

/** Radiant: beams crossing in a lattice, violet away from the light. */
private const val RADIANT = """
// Up in steps to a ridge and down again. The steps are the facets seen in the beams.
float ridge(float t) {
    float at = 10.0 * fract(t / 0.12);
    float i = floor(at);
    float k = i > 4.5 ? 8.0 - i : i;
    return i > 8.5 ? 0.0 : k < 0.5 ? 0.10 : k < 1.5 ? 0.20 : k < 2.5 ? 0.35 : k < 3.5 ? 0.425 : 0.50;
}
float3 pastel(float i) {
    i = mod(i, 6.0);
    if (i < 0.5) return hsl(3.0, 0.95, 0.85);
    if (i < 1.5) return hsl(207.0, 1.0, 0.84);
    if (i < 2.5) return hsl(29.0, 1.0, 0.85);
    if (i < 3.5) return hsl(160.0, 1.0, 0.86);
    if (i < 4.5) return hsl(309.0, 0.94, 0.87);
    return hsl(188.0, 0.95, 0.85);
}
float3 foil(float3 c, float2 at) {
    float2 g = 1.5 * (drift() - 0.5) + 0.5;
    float2 slow = whole() * (0.25 + 0.5 * light);
    float r = distance(at, slow) / length(max(slow, whole() - slow));
    float facet = min(ridge(along(at, 45.0, float2(2.1), g)), ridge(along(at, -45.0, float2(2.1), g)));
    float3 lamp = mix(float3(0.95), hsl(281.0, 0.62, 0.58), ramp(0.20, 1.30, r));
    float t = 6.0 * along(at, 55.0, float2(4.0, 1.0), -2.5 * (drift() - 0.5) + 0.5);
    float3 soft = mix(pastel(floor(t)), pastel(floor(t) + 1.0), fract(t));
    float3 shine = facet + lamp - 2.0 * facet * lamp;
    shine = grade(shine * mix(float3(1.0), soft, 0.35), 0.5, 2.0, 1.75);
    c = dodge(c, shine);
    float3 glare = grade(mix(float3(0.62), float3(0.25), ramp(0.0, 1.1, away(at, float2(1.0), float2(0.0)))), 1.0, 1.5, 1.0);
    return mix(c, hardLight(c, glare), 0.75);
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
