#version 330

#moj_import <minecraft:fog.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:globals.glsl>

uniform sampler2D Sampler0;

in float sphericalVertexDistance;
in float cylindricalVertexDistance;
in vec4 vertexPerFaceColorBack;
in vec4 vertexPerFaceColorFront;
in vec4 lightMapColor;
in vec4 overlayColor;
in vec2 texCoord0;
#ifdef YSM_SKINNING
flat in uint cullBackFace;
#endif
out vec4 fragColor;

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
    color.rgb = mix(overlayColor.rgb, color.rgb, overlayColor.a);
    color *= lightMapColor;
    fragColor = apply_fog(color, sphericalVertexDistance, cylindricalVertexDistance,
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
}
