#version 330

#moj_import <yes_steve_model:blur_info.glsl>

uniform sampler2D ScreenSampler;

in vec2 localUV;
in vec2 localPosition;
in vec2 screenUV;

out vec4 fragColor;

const float TAU = 6.28318530718;

vec4 sampleBlur() {
    float radius = log2(max(Shape.z, 1.0));
    vec4 color = vec4(0);
    float norm = 0.0;
    for (float level = 0.0; level < 10.0; level += 0.5) {
        float distance = radius - level;
        float weight = exp(-Shape.w * distance * distance);
        color += weight * textureLod(ScreenSampler, clamp(screenUV, 0.0, 1.0), level);
        norm += weight;
    }
    return color * pow(norm, -0.95);
}

float roundedRectangleMask() {
    vec2 halfSize = Rect.zw * 0.5;
    vec2 local = localUV * Rect.zw - halfSize;
    vec2 bound = halfSize - Shape.y - 1.0;
    float distance = length(max(abs(local) - bound, 0.0)) - Shape.y;
    return 1.0 - smoothstep(0.0, 1.0, distance);
}

float pieMask() {
    vec2 delta = localPosition - Pie.xy;
    float radius = length(delta);
    float feather = max(Angles.z, 1.0);
    float outer = 1.0 - smoothstep(Pie.w - feather, Pie.w, radius);
    float inner = Pie.z <= 0.0 ? 1.0 : smoothstep(Pie.z - feather, Pie.z, radius);
    float span = Angles.y - Angles.x;
    float angular = 1.0;
    if (span < TAU - 0.0001) {
        float angle = atan(delta.y, delta.x) - Angles.x;
        angle -= floor(angle / TAU) * TAU;
        float angleFeather = feather / max(radius, 1.0);
        angular = smoothstep(0.0, angleFeather, angle)
                * (1.0 - smoothstep(span - angleFeather, span, angle));
    }
    return outer * inner * angular;
}

void main() {
    float alpha = Shape.x > 0.5 ? pieMask() : roundedRectangleMask();
    if (alpha < 0.001) discard;
    fragColor = vec4(sampleBlur().rgb * Tint.rgb, alpha * Tint.a);
}
