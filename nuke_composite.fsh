#version 150

// upsamples the low resolution volume buffer (premultiplied alpha) with a small gaussian against dithering noise
uniform sampler2D Sampler0;

in vec2 uv;
out vec4 fragColor;

void main() {
    vec2 px = 0.85 / vec2(textureSize(Sampler0, 0));
    vec4 c = texture(Sampler0, uv) * 0.25;
    c += (texture(Sampler0, uv + vec2(px.x, 0.0)) + texture(Sampler0, uv - vec2(px.x, 0.0))
        + texture(Sampler0, uv + vec2(0.0, px.y)) + texture(Sampler0, uv - vec2(0.0, px.y))) * 0.125;
    c += (texture(Sampler0, uv + px) + texture(Sampler0, uv - px)
        + texture(Sampler0, uv + vec2(px.x, -px.y)) + texture(Sampler0, uv + vec2(-px.x, px.y))) * 0.0625;
    fragColor = c;
}
