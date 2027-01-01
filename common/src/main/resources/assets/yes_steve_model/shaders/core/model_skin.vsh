#version 150

#moj_import <fog.glsl>
#moj_import <light.glsl>

uniform mat4 ProjMat;
uniform mat4 ModelViewMat;
uniform vec3 Light0_Direction;
uniform vec3 Light1_Direction;
uniform int FogShape;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;

in vec3 Position;
in vec2 UV0;
in vec3 Normal;
in uint Bone;

// std140 pads each mat3 column to 16 bytes. The 128 bones occupy a 16 KiB block.
struct BoneData {
    mat4 transform;
    mat3 normal;
    uvec4 data; // packed light, packed overlay, ARGB tint, visibility and culling flags
};
layout(std140) uniform YsmBones {
    BoneData bones[128];
};

out vec4 frontColor;
out vec4 backColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out float vertexDistance;
flat out uint cullBackFace;

void main() {
    uint index = Bone & 0xffffu;
    uvec4 data = bones[index].data;
    if ((data.w & 1u) == 0u) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }

    vec3 position = (bones[index].transform * vec4(Position, 1.0)).xyz;
    gl_Position = ProjMat * ModelViewMat * vec4(position, 1.0);
    vertexDistance = fog_distance(position, FogShape);
    texCoord0 = UV0;
    cullBackFace = (Bone & 0x10000u) != 0u ? data.w & 2u : 0u;

    // Match BufferBuilder's signed normalized byte conversion for entity lighting.
    vec3 normal = bones[index].normal * Normal;
    float lengthSquared = dot(normal, normal);
    normal = lengthSquared > 0.0 ? normal * inversesqrt(lengthSquared) : vec3(0.0);
    normal = trunc(clamp(normal, -1.0, 1.0) * 127.0) / 127.0;
    vec4 color = vec4((uvec4(data.z) >> uvec4(16u, 8u, 0u, 24u)) & 255u) / 255.0;
    frontColor = minecraft_mix_light(Light0_Direction, Light1_Direction, normal, color);
    backColor = minecraft_mix_light(Light0_Direction, Light1_Direction, -normal, color);
    lightMapColor = texelFetch(Sampler2, ivec2(data.x & 0xffffu, data.x >> 16u) / 16, 0);
    overlayColor = texelFetch(Sampler1, ivec2(data.y & 0xffffu, data.y >> 16u), 0);
}
