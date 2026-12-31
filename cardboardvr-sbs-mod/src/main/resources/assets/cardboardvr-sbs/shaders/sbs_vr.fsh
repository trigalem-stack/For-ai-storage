#version 330 core
// CardboardVR-SBS lens distortion - Google Cardboard style.
//
// The distortion core below is the canonical Google Cardboard SDK
// fragment formula (see DistortionFragmentShader in the GVR/Cardboard
// SDK; same form as Dolphin emulator's lens_distortion.glsl,
// dolphin-emu/dolphin#4209):
//
//   theta  = (uv - LensCenter) * ScaleIn
//   rSq    = dot(theta, theta)
//   rvector = theta * (K[0] + K[1]*rSq + K[2]*rSq^2 + K[3]*rSq^3)
//   tc     = LensCenter + Scale * rvector
//
// Adapted to a duplicated mono frame: the finished frame (world +
// GUI + menus + cursor) is fitted into each eye rectangle preserving
// aspect (centred letterbox - no stretching, no cropping), then each
// eye pixel looks up through the lens polynomial around its lens
// centre. K[0] (uSize) is computed on the host so the bent frame
// still fits its corners inside the texture. There is no painted
// circular mask - the headset lenses provide the round viewport.

uniform sampler2D uTexture;     // finished frame texture
uniform vec2 uResolution;       // presented rect size, px
uniform vec2 uSrcSize;          // source texture size, px
uniform vec2 uDestOrigin;       // where the rect sits in the swapchain (0, destY)
uniform vec2 uContentSize;      // fitted content rect size inside one eye, px
uniform vec2 uContentMargin;    // content rect offset inside the eye (left, bottom), px
uniform float uIpd;             // lens centre offset, per-eye NDC units
uniform float uK1;              // Brown-Conrady k1 (K[1])
uniform float uK2;              // Brown-Conrady k2 (K[2])
uniform float uSize;            // K[0]: auto-fit base scale (host computed)
uniform float uScale;           // user zoom: 1.0 = whole frame fits

out vec4 fragColor;

void main() {
	vec2 p = gl_FragCoord.xy - uDestOrigin;

	// Which eye, and the pixel in content-rect space (the frame,
	// aspect-preserved and centred inside the eye; may be outside
	// [0,1] in the letterbox bars - those sample outside -> black).
	float eyeSign = p.x < uResolution.x * 0.5 ? -1.0 : 1.0;
	float eyeW = uResolution.x * 0.5;
	float eyeX0 = eyeSign < 0.0 ? 0.0 : eyeW;
	vec2 uv = vec2(p.x - eyeX0 - uContentMargin.x,
			p.y - uContentMargin.y) / uContentSize;

	// --- Google Cardboard distortion core ---
	vec2 LensCenter = vec2(0.5) + vec2(eyeSign * uIpd * 0.5, 0.0);
	vec2 ScaleIn = vec2(2.0);
	vec4 K = vec4(uSize, uK1, uK2, 0.0);
	vec2 Scale = vec2(0.5 / uScale);

	vec2 theta = (uv - LensCenter) * ScaleIn;
	float rSq = dot(theta, theta);
	vec2 rvector = theta * (K.x + K.y * rSq + K.z * rSq * rSq + K.w * rSq * rSq * rSq);
	vec2 tc = LensCenter + Scale * rvector;

	if (tc.x < 0.0 || tc.x > 1.0 || tc.y < 0.0 || tc.y > 1.0) {
		fragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}

	// texelFetch: raw texels, colors identical to the vanilla blit.
	ivec2 texel = ivec2(floor(tc * uSrcSize));
	texel = clamp(texel, ivec2(0), ivec2(uSrcSize) - 1);
	fragColor = vec4(texelFetch(uTexture, texel, 0).rgb, 1.0);
}
