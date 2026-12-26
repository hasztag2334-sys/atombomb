#version 150

// dust sprite rendered in Blender: RGB = baked lighting, A = opacity
uniform sampler2D Sampler0;

in vec2 texCoord;
in vec4 vertexColor;
out vec4 fragColor;

void main() {
    vec4 t = texture(Sampler0, texCoord);
    float a = t.a * vertexColor.a;
    if (a < 0.004) discard;
    fragColor = vec4(vertexColor.rgb * (0.55 + 0.75 * t.r), a);
}
