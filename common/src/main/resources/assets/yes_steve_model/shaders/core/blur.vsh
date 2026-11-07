#version 330

#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>
#moj_import <yes_steve_model:blur_info.glsl>

out vec2 localUV;
out vec2 localPosition;
out vec2 screenUV;

const vec2 CORNERS[6] = vec2[6](
    vec2(0, 1), vec2(1, 1), vec2(1, 0),
    vec2(0, 1), vec2(1, 0), vec2(0, 0)
);

void main() {
    localUV = CORNERS[gl_VertexID];
    localPosition = Rect.xy + localUV * Rect.zw;
    vec3 local = vec3(localPosition, 1);
    vec2 position = vec2(dot(GuiPoseX.xyz, local), dot(GuiPoseY.xyz, local));
    gl_Position = ProjMat * ModelViewMat * vec4(position, 0, 1);
    // Match vanilla screenquad's clip-space mapping on every native backend.
    screenUV = gl_Position.xy / gl_Position.w * 0.5 + 0.5;
}
