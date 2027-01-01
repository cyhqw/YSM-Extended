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
in vec3 Normal;
in vec4 Color;
in vec2 UV0;
in ivec2 UV1;
in ivec2 UV2;

out vec4 frontColor;
out vec4 backColor;
out vec4 lightMapColor;
out vec4 overlayColor;
out vec2 texCoord0;
out float vertexDistance;
flat out uint cullBackFace;

void main() {
    vec4 viewPosition = ModelViewMat * vec4(Position, 1.0);
    gl_Position = ProjMat * viewPosition;
    cullBackFace = 0u;
    texCoord0 = UV0;
    overlayColor = texelFetch(Sampler1, UV1, 0);
    lightMapColor = texelFetch(Sampler2, UV2 / 16, 0);
    vertexDistance = fog_distance(Position, FogShape);
    frontColor = minecraft_mix_light(Light0_Direction, Light1_Direction, Normal, Color);
    backColor = minecraft_mix_light(Light0_Direction, Light1_Direction, -Normal, Color);
}
