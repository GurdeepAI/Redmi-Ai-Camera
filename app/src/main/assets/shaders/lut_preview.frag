#version 300 es
precision highp float;

uniform sampler2D uCameraTexture;
uniform sampler2D uLutTexture; // 1024x32 strip containing 32 blue slices of a 32^3 LUT
uniform float uIntensity;
uniform float uExposure;
uniform float uContrast;
uniform float uSaturation;

in vec2 vTexCoord;
out vec4 fragColor;

vec3 sampleLutStrip(vec3 color) {
    vec3 c = clamp(color, 0.0, 1.0);
    float blue = c.b * 31.0;
    float sliceA = floor(blue);
    float sliceB = min(sliceA + 1.0, 31.0);
    float xA = (sliceA * 32.0 + c.r * 31.0 + 0.5) / 1024.0;
    float xB = (sliceB * 32.0 + c.r * 31.0 + 0.5) / 1024.0;
    float y = 1.0 - (c.g * 31.0 + 0.5) / 32.0;
    vec3 a = texture(uLutTexture, vec2(xA, y)).rgb;
    vec3 b = texture(uLutTexture, vec2(xB, y)).rgb;
    return mix(a, b, fract(blue));
}

void main() {
    vec3 source = texture(uCameraTexture, vTexCoord).rgb;
    vec3 adjusted = (source * exp2(uExposure) - 0.5) * uContrast + 0.5;
    float luma = dot(adjusted, vec3(0.2126, 0.7152, 0.0722));
    adjusted = mix(vec3(luma), adjusted, uSaturation);
    vec3 graded = sampleLutStrip(adjusted);
    fragColor = vec4(mix(source, graded, clamp(uIntensity, 0.0, 1.0)), 1.0);
}
