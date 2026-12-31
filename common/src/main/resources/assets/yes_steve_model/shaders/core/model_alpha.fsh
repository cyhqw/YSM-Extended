#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:oit.glsl>

uniform sampler2D Sampler0;

layout(location = 0) in float sphericalVertexDistance;
layout(location = 1) in float cylindricalVertexDistance;
layout(location = 2) in vec4 vertexPerFaceColorBack;
layout(location = 3) in vec4 vertexPerFaceColorFront;
layout(location = 4) in vec4 lightMapColor;
layout(location = 5) in vec4 overlayColor;
layout(location = 6) in vec2 texCoord0;
#ifdef YSM_SKINNING
layout(location = 7) flat in uint cullBackFace;
#endif
#ifndef OIT_ALPHA_ONLY
layout(location = 0) out vec4 fragColor;
#endif

void main() {
#ifdef YSM_SKINNING
    if (cullBackFace != 0u && !gl_FrontFacing) discard;
#endif
    vec4 color = texture(Sampler0, texCoord0);
    // Classify sampled alpha before entity tint/opacity, as in the original GPU path.
    if (color.a < 0.1) {
        discard;
    }
#if YSM_ALPHA_PASS == 1
    if (color.a < 0.99) discard;
#elif YSM_ALPHA_PASS == 2
    if (color.a >= 0.99) discard;
#endif
    vec4 faceVertexColor = gl_FrontFacing ? vertexPerFaceColorFront : vertexPerFaceColorBack;
    color *= faceVertexColor * ColorModulator;
#ifdef OIT_ALPHA_ONLY
    executeAlphaOnlyPhase(gl_FragCoord.z, color.a);
#else
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#ifdef OIT_ACCUMULATE
    fragColor = sampleColorForAccumulation(fragColor);
#endif
#endif
}
