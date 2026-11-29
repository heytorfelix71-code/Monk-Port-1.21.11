#version 330

uniform sampler2D InSampler;

in vec2 texCoord;

layout(std140) uniform SamplerInfo {
    vec2 OutSize;
    vec2 InSize;
};

layout(std140) uniform WarpConfig {
    float Amount;
};

out vec4 fragColor;

void main() {
    vec2 c = texCoord - 0.5;
    float r = length(c);
    vec2 dir = c / max(r, 0.0001);
    // the world around is pulled in towards the middle (more at the edges) and a ripple runs outwards, like the air being bent
    float pull = Amount * 0.55 * r * r;
    float ripple = sin(r * 30.0 - Amount * 16.0) * 0.014 * Amount * smoothstep(0.05, 0.5, r);
    vec2 uv = 0.5 + c * (1.0 - pull) + dir * ripple;
    // a blur that streaks towards the middle, and the colors split apart at the edges
    float streak = Amount * 0.12 * smoothstep(0.08, 0.75, r);
    float split = Amount * 0.014 * r;
    vec3 col = vec3(0.0);
    for (int i = 0; i < 8; i++) {
        float t = float(i) / 7.0;
        vec2 u = 0.5 + (uv - 0.5) * (1.0 - t * streak);
        col.r += texture(InSampler, clamp(u + dir * split, 0.001, 0.999)).r;
        col.g += texture(InSampler, clamp(u, 0.001, 0.999)).g;
        col.b += texture(InSampler, clamp(u - dir * split, 0.001, 0.999)).b;
    }
    col /= 8.0;
    // a little darkening at the corners
    col *= 1.0 - Amount * 0.35 * smoothstep(0.35, 0.85, r);
    fragColor = vec4(col, 1.0);
}
