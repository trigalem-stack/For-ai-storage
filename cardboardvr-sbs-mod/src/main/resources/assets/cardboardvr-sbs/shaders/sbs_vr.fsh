#version 330 core
// CardboardVR-SBS lens distortion.
//
// Based on the Dolphin emulator "lens_distortion" post-processing shader
// (dolphin-emu/dolphin#4209 by jasonphillips), which implements the
// classic Google Cardboard / Oculus barrel-distortion approach:
// work in per-eye NDC, bend the radius with Brown-Conrady
// (r' = r * (1 + k1*r^2 + k2*r^4) style), then sample.
//
// Adapted from Dolphin's stereo layers to our duplicated mono frame:
// the source texture is the finished frame (world + GUI + menus +
// cursor), and EACH eye samples the WHOLE frame, so nothing is
// cropped - the headset lenses provide the round viewport, there is
// no painted-on circular mask. Black appears only where the
// distorted sample lands outside the frame; the uSize term (computed
// on the host to fit the frame corners) keeps the whole picture
// visible at the default zoom.

uniform sampler2D uTexture;    // finished frame texture
uniform vec2 uResolution;      // presented rect size, px
uniform vec2 uSrcSize;         // source texture size, px
uniform vec2 uDestOrigin;      // where the rect sits in the swapchain (0, destY)
uniform float uIpd;            // eye centre offset, per-eye NDC units
uniform float uK1;             // Brown-Conrady k1
uniform float uK2;             // Brown-Conrady k2
uniform float uSize;           // auto-fit base scale (host computed)
uniform float uScale;          // user zoom: 1.0 = whole frame fits

out vec4 fragColor;

void main() {
	vec2 p = gl_FragCoord.xy - uDestOrigin;

	// Which eye, and this eye's local uv in [0,1] (y up, GL convention).
	float eyeSign = p.x < uResolution.x * 0.5 ? -1.0 : 1.0;
	float eyeW = uResolution.x * 0.5;
	float eyeX0 = eyeSign < 0.0 ? 0.0 : eyeW;
	vec2 uv = vec2((p.x - eyeX0) / eyeW, p.y / uResolution.y);

	// Per-eye NDC with the IPD centre offset (Dolphin: stereoOffset).
	float off = eyeSign * uIpd;
	vec2 e = vec2(uv.x * 2.0 - 1.0, uv.y * 2.0 - 1.0) - vec2(off, 0.0);

	// Brown-Conrady radial bend: r' = r * (uSize + k1*r^2 + k2*r^4).
	float d2 = dot(e, e);
	float f = max(0.05, uSize + uK1 * d2 + uK2 * d2 * d2);
	vec2 radial = e * (f / uScale);

	vec2 srcUv = radial * 0.5 + 0.5 + vec2(off * 0.5, 0.0);
	if (srcUv.x < 0.0 || srcUv.x > 1.0 || srcUv.y < 0.0 || srcUv.y > 1.0) {
		fragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}

	// texelFetch: raw texels, colors identical to the vanilla blit.
	ivec2 texel = ivec2(floor(srcUv * uSrcSize));
	texel = clamp(texel, ivec2(0), ivec2(uSrcSize) - 1);
	fragColor = vec4(texelFetch(uTexture, texel, 0).rgb, 1.0);
}
