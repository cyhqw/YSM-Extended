#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D Sampler0;

layout(location = 0) in vec2 texCoord0;
layout(location = 1) in vec4 vertexColor;
layout(location = 0) out vec4 fragColor;

void main() {
    float visibility = smoothstep(0.0, 1.0, vertexColor.a);
    vec4 color = texture(Sampler0, texCoord0);
    if (visibility < 1.0) {
        vec2 delta = (2.0 * (1.0 - visibility)) / vec2(textureSize(Sampler0, 0));
        vec2 diagonal = vec2(delta.x, -delta.y);
        color = 0.25 * color + 0.1875 * (
            texture(Sampler0, texCoord0 + delta) + texture(Sampler0, texCoord0 - delta) +
            texture(Sampler0, texCoord0 + diagonal) + texture(Sampler0, texCoord0 - diagonal));
    }
    // The transparent layer already contains premultiplied RGB.
    fragColor = color * visibility;
}
