#version 330 core
// CardboardVR-SBS post-process: one source texture (the finished frame:
// 3D world + GUI + menus + cursor) -> two eye images for a mobile VR
// headset (Cardboard / YouTube VR style).
//
// All geometry is computed in PIXEL space (gl_FragCoord), so circles are
// really round and the image aspect ratio inside each eye is preserved
// exactly - nothing gets squished horizontally or vertically.
//
// Barrel distortion (Brown-Conrady):  r' = r * (1 + k1*r^2 + k2*r^4)
// where r is the distance from the eye centre normalized by the radius.
// Positive k1/k2 bend the straight lines outward into the "fisheye" look
// that compensates the pincushion distortion of the headset lenses.
//
// uScale shrinks the content inside the circle (uScale < 1 shows MORE of
// the screen inside the lens, so HUD corners and inventory edges fit).

uniform sampler2D uTexture;    // finished frame texture
uniform vec2 uResolution;      // presented rect size, px (copyW, copyH)
uniform vec2 uSrcSize;         // source texture size, px
uniform vec2 uDestOrigin;      // where the rect sits in the swapchain (0, destY)
uniform float uIpd;            // distance between eye centres, px
uniform float uRadius;         // eye circle radius, px
uniform float uK1;             // Brown-Conrady k1
uniform float uK2;             // Brown-Conrady k2
uniform float uScale;          // content scale inside the circle

out vec4 fragColor;

void main() {
	// Pixel position inside the presented rect, y-up (OpenGL convention).
	vec2 p = gl_FragCoord.xy - uDestOrigin;
	vec2 center = uResolution * 0.5;

	// Pick the eye by screen half, then work relative to its centre.
	float eyeSign = p.x < center.x ? -1.0 : 1.0;
	vec2 eyeCenter = center + vec2(eyeSign * uIpd * 0.5, 0.0);
	vec2 o = p - eyeCenter;

	// Round mask: smooth black falloff at the lens edge.
	float d = length(o) / max(uRadius, 1.0);
	float mask = 1.0 - smoothstep(0.965, 1.0, d);
	if (mask <= 0.0) {
		fragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}

	// Brown-Conrady barrel distortion.
	float d2 = d * d;
	float f = max(0.05, 1.0 + uK1 * d2 + uK2 * d2 * d2);

	// Back into source pixels. texelFetch reads raw texels, so colors are
	// bit-identical to the framebuffer blit this pass replaces (no sRGB
	// decode surprises).
	vec2 src = center + o * (f / uScale);
	ivec2 texel = ivec2(floor(src));
	if (texel.x < 0 || texel.y < 0 || texel.x >= int(uSrcSize.x) || texel.y >= int(uSrcSize.y)) {
		fragColor = vec4(0.0, 0.0, 0.0, 1.0);
		return;
	}

	vec4 col = texelFetch(uTexture, texel, 0);
	fragColor = vec4(col.rgb * mask, 1.0);
}
