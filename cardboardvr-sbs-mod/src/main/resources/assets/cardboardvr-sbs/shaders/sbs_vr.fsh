#version 330 core
// CardboardVR-SBS lens distortion - Google Cardboard style.
//
// The distortion core is the canonical Google Cardboard SDK fragment
// formula (see DistortionFragmentShader in the GVR/Cardboard SDK;
// same form as Dolphin emulator's lens_distortion.glsl,
// dolphin-emu/dolphin#4209):
//
//   theta   = (uv - LensCenter) * ScaleIn
//   rSq     = dot(theta, theta)
//   rvector = theta * (K[0] + K[1]*rSq + K[2]*rSq^2 + K[3]*rSq^3)
//   tc      = LensCenter + Scale * rvector
//
// Presentation per eye (like a phone Cardboard viewer):
//   - a rounded-rectangle window fills the eye; outside it is black;
//   - the finished frame (world + GUI + menus + cursor) covers the
//     window preserving aspect - no stretching; the user zoom can
//     pull back to reveal more of the frame;
//   - then the Cardboard polynomial bends it around the lens centre
//     (shifted by IPD). K[0] (uSize) is host-computed so the bent
//     frame stays inside the texture.

uniform sampler2D uTexture;     // finished frame texture
uniform vec2 uResolution;       // presented rect size, px
uniform vec2 uSrcSize;          // source texture size, px
uniform vec2 uDestOrigin;       // where the rect sits in the swapchain (0, destY)
uniform vec2 uWindowMargin;     // window inset inside the eye (left, bottom), px
uniform vec2 uWindowSize;       // window size, px
uniform vec2 uContentOrigin;    // content rect origin inside the eye (left, bottom), px (may be negative when cropped)
uniform vec2 uContentSize;      // content rect size, px
uniform float uCornerRadius;    // window corner radius, px
uniform float uIpd;             // lens centre offset, per-eye NDC units
uniform float uK1;              // Brown-Conrady k1 (K[1])
uniform float uK2;              // Brown-Conrady k2 (K[2])
uniform float uSize;            // K[0]: auto-fit base scale (host computed)
uniform float uScale;           // user zoom: 1.0 = window exactly covered

out vec4 fragColor;

void main() {
	vec2 p = gl_FragCoord.xy - uDestOrigin;

	// Which eye, pixel in eye space (y up, GL convention).
	float eyeSign = p.x < uResolution.x * 0.5 ? -1.0 : 1.0;
	float eyeW = uResolution.x * 0.5;
	float eyeX0 = eyeSign < 0.0 ? 0.0 : eyeW;
	vec2 ep = vec2(p.x - eyeX0, p.y);

	// Rounded-rectangle window mask (standard rounded-box SDF).
	vec2 wp = ep - uWindowMargin;
	vec2 hs = uWindowSize * 0.5;
	vec2 q = abs(wp - hs) - (hs - uCornerRadius);
	float sdf = length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0) - uCornerRadius;
	float mask = 1.0 - smoothstep(-1.5, 1.5, sdf);
	if (mask <= 0.0) {
		fragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}

	// Content uv: the frame covering the window, aspect preserved.
	vec2 uv = (ep - uContentOrigin) / uContentSize;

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
	vec3 col = texelFetch(uTexture, texel, 0).rgb;
	fragColor = vec4(col * mask, 1.0);
}
