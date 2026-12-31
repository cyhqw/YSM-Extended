#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:light.glsl>
#include <minecraft:fog.glsl>
#include <minecraft:dynamictransforms.glsl>
#include <minecraft:projection.glsl>
#include <minecraft:sample_lightmap.glsl>

layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 2) in vec3 Normal;
layout(location = 3) in uint Bone;

// std140 stores each mat3 column in 16 bytes. Each batch fits in a 16 KiB uniform block.
struct BoneData {
    mat4 transform;
    mat3 normal;
    uvec4 data; // packed light, packed overlay, ARGB tint, visibility and culling flags
};
layout(std140) uniform YsmBones {
    BoneData bones[128];
};

#ifndef OIT_ALPHA_ONLY
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
#endif

layout(location = 0) out float sphericalVertexDistance;
layout(location = 1) out float cylindricalVertexDistance;
layout(location = 2) out vec4 vertexPerFaceColorBack;
layout(location = 3) out vec4 vertexPerFaceColorFront;
layout(location = 4) out vec4 lightMapColor;
layout(location = 5) out vec4 overlayColor;
layout(location = 6) out vec2 texCoord0;
layout(location = 7) flat out uint cullBackFace;

void main() {
    uint index = Bone & 0xffffu;
    uvec4 data = bones[index].data;
    if ((data.w & 1u) == 0u) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    vec3 position = (bones[index].transform * vec4(Position, 1.0)).xyz;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    sphericalVertexDistance = fog_spherical_distance(position);
    cylindricalVertexDistance = fog_cylindrical_distance(position);
    texCoord0 = UV0;
    cullBackFace = (Bone & 0x10000u) != 0u ? data.w & 2u : 0u;

    // Match BufferBuilder's signed normalized byte conversion for entity lighting.
    vec3 normal = bones[index].normal * Normal;
    float lengthSquared = dot(normal, normal);
    normal = lengthSquared > 0.0 ? normal * inversesqrt(lengthSquared) : vec3(0.0);
    normal = trunc(clamp(normal, -1.0, 1.0) * 127.0) / 127.0;
    vec2 light = minecraft_compute_light(Light0_Direction, Light1_Direction, normal);
    vec4 color = vec4((uvec4(data.z) >> uvec4(16u, 8u, 0u, 24u)) & 255u) / 255.0;
    vertexPerFaceColorBack = minecraft_mix_light_separate(-light, color);
    vertexPerFaceColorFront = minecraft_mix_light_separate(light, color);
#ifndef OIT_ALPHA_ONLY
    lightMapColor = sample_lightmap(Sampler2, ivec2(data.x & 0xffffu, data.x >> 16u));
    overlayColor = texelFetch(Sampler1, ivec2(data.y & 0xffffu, data.y >> 16u), 0);
#endif
}
