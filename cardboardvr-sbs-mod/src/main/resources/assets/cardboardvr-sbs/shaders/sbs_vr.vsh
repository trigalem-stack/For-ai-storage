#version 330 core
// CardboardVR-SBS: fullscreen triangle generated from gl_VertexID.
// No vertex buffers needed - the post pass is a single draw call.
void main() {
	vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));
	gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
