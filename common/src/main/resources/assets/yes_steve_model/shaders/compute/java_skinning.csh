#version 430 core

layout(local_size_x = 64) in;

// This layout belongs only to the compute stage. Iris' vertex layout is populated
// afterwards through VertexConsumer, so entity IDs/tangents and batching stay with Iris.
struct InputVertex {
    vec4 position;
    vec4 normal;
    uvec4 metadata;
};
struct BoneData {
    mat4 transform;
    mat4 normalTransform;
};
struct OutputVertex {
    vec4 position;
    vec4 normal;
};
layout(std430, binding = 0) readonly buffer InputVertices { InputVertex inputVertices[]; };
layout(std430, binding = 1) readonly buffer BoneTransforms { BoneData bones[]; };
layout(std430, binding = 2) writeonly buffer OutputVertices { OutputVertex outputVertices[]; };

void main() {
    uint index = gl_GlobalInvocationID.x;
    if (index >= uint(inputVertices.length())) return;
    InputVertex vertex = inputVertices[index];
    BoneData bone = bones[vertex.metadata.x];
    outputVertices[index].position = bone.transform * vec4(vertex.position.xyz, 1.0);
    vec3 normal = (bone.normalTransform * vec4(vertex.normal.xyz, 0.0)).xyz;
    float magnitude = length(normal);
    outputVertices[index].normal = vec4(magnitude > 0.0 ? normal / magnitude : vec3(0.0), 0.0);
}
