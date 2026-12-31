package com.trigalem.cardboardvr.render;

import com.trigalem.cardboardvr.CardboardVrSbs;
import com.trigalem.cardboardvr.VrConfig;
import com.trigalem.cardboardvr.VrMath;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Пост-проход: готовый кадр (мир + GUI + меню + курсор) одним полным
 * треугольником через {@code sbs_vr.fsh} — ни одного лишнего рендера сцены.
 *
 * <p>Вызывается из миксина на финальный презент кадра. Если что-то пошло не
 * так (нет контекста, шейдер не скомпилировался, контекст старше OpenGL 3.3),
 * метод возвращает {@code false}, и вызывающий оставляет ванильный блит —
 * игра никогда не остаётся без картинки.</p>
 *
 * <p>Весь GL-стейт сохраняется перед проходом и восстанавливается после,
 * потому что RenderPearl кэширует состояние в {@code GlStateManager} и
 * верит своему кэшу: если мы испортим программу/текстуры за его спиной,
 * следующий проход нарисует мусор. Восстановление по снятым значениям
 * держит кэш честным.</p>
 */
public final class VrPostProcessor {
	private static final String VERTEX_PATH = "/assets/cardboardvr-sbs/shaders/sbs_vr.vsh";
	private static final String FRAGMENT_PATH = "/assets/cardboardvr-sbs/shaders/sbs_vr.fsh";

	private static boolean failed;
	private static int program;
	private static int vertexArray;
	private static int uTextureLoc;
	private static int uResolutionLoc;
	private static int uSrcSizeLoc;
	private static int uDestOriginLoc;
	private static int uIpdLoc;
	private static int uSizeLoc;
	private static int uContentSizeLoc;
	private static int uContentOriginLoc;
	private static int uWindowMarginLoc;
	private static int uWindowSizeLoc;
	private static int uCornerRadiusLoc;
	private static int uK1Loc;
	private static int uK2Loc;
	private static int uScaleLoc;

	// Переиспользуемые буферы для glGet* — проход выполняется только
	// на рендер-потоке, гонок нет.
	private static final IntBuffer VIEWPORT_BUFFER = BufferUtils.createIntBuffer(4);
	private static final IntBuffer SCISSOR_BOX_BUFFER = BufferUtils.createIntBuffer(4);
	private static final ByteBuffer COLOR_MASK_BUFFER = BufferUtils.createByteBuffer(4);

	private VrPostProcessor() {
	}

	/**
	 * Рисует VR-проход в swapchain (FBO 0) вместо ванильного блита.
	 *
	 * @return {@code true} — кадр нарисован, ванильный блит нужно отменить;
	 * 		{@code false} — проход не получился, пусть работает обычный блит.
	 */
	public static boolean tryPresent(int srcTexId, int srcW, int srcH, int swapW, int swapH) {
		if (srcTexId == 0 || srcW <= 0 || srcH <= 0 || swapW <= 0 || swapH <= 0) {
			return false;
		}
		// Контекст явно не проверяем: нас зовут из presentTexture сразу после
		// ванильного makeCurrent(windowHandle), то есть контекст текущего
		// окна гарантированно активен. Если это вдруг не так, первый же
		// GL-вызов бросит исключение - оно поймается в catch ниже, и дальше
		// работает обычный блит.
		if (!ensureProgram()) {
			return false;
		}
		try {
			drawFullscreen(srcTexId, srcW, srcH, swapW, swapH);
			return true;
		} catch (Throwable t) {
			failed = true;
			CardboardVrSbs.LOGGER.error("CardboardVR-SBS: пост-проход упал, дальше — обычный экран", t);
			return false;
		}
	}

	private static void drawFullscreen(int srcTexId, int srcW, int srcH, int swapW, int swapH) {
		// --- сохранить GL-стейт ---
		int prevProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
		int prevActiveTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
		int prevTexture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
		int prevFramebuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
		int prevVao = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
		int prevArrayBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
		int prevElementArrayBuffer = GL11.glGetInteger(GL15.GL_ELEMENT_ARRAY_BUFFER_BINDING);
		boolean prevBlend = GL11.glGetBoolean(GL11.GL_BLEND);
		boolean prevDepthTest = GL11.glGetBoolean(GL11.GL_DEPTH_TEST);
		boolean prevCullFace = GL11.glGetBoolean(GL11.GL_CULL_FACE);
		boolean prevScissorTest = GL11.glGetBoolean(GL11.GL_SCISSOR_TEST);
		boolean prevStencilTest = GL11.glGetBoolean(GL11.GL_STENCIL_TEST);
		boolean prevDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
		GL11.glGetIntegerv(GL11.GL_VIEWPORT, VIEWPORT_BUFFER);
		int prevVpX = VIEWPORT_BUFFER.get(0);
		int prevVpY = VIEWPORT_BUFFER.get(1);
		int prevVpW = VIEWPORT_BUFFER.get(2);
		int prevVpH = VIEWPORT_BUFFER.get(3);
		GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, SCISSOR_BOX_BUFFER);
		int prevScX = SCISSOR_BOX_BUFFER.get(0);
		int prevScY = SCISSOR_BOX_BUFFER.get(1);
		int prevScW = SCISSOR_BOX_BUFFER.get(2);
		int prevScH = SCISSOR_BOX_BUFFER.get(3);
		COLOR_MASK_BUFFER.clear();
		GL11.glGetBooleanv(GL11.GL_COLOR_WRITEMASK, COLOR_MASK_BUFFER);
		boolean prevMaskR = COLOR_MASK_BUFFER.get(0) != 0;
		boolean prevMaskG = COLOR_MASK_BUFFER.get(1) != 0;
		boolean prevMaskB = COLOR_MASK_BUFFER.get(2) != 0;
		boolean prevMaskA = COLOR_MASK_BUFFER.get(3) != 0;

		try {
			// --- наш проход: один треугольник на весь swapchain ---
			GL11.glDisable(GL11.GL_DEPTH_TEST);
			GL11.glDisable(GL11.GL_CULL_FACE);
			GL11.glDisable(GL11.GL_SCISSOR_TEST);
			GL11.glDisable(GL11.GL_STENCIL_TEST);
			GL11.glDisable(GL11.GL_BLEND);
			GL11.glDepthMask(false);
			GL11.glColorMask(true, true, true, true);
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
			GL11.glViewport(0, 0, swapW, swapH);

			GL20.glUseProgram(program);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, srcTexId);

			// Геометрия блита повторяется один в один: destY прижимает
			// картинку к низу swapchain, copyW/H — пересечение с окном.
			int destY = Math.max(0, swapH - srcH);
			int copyW = Math.min(swapW, srcW);
			int copyH = Math.min(swapH, srcH);
			VrConfig config = VrConfig.get();
			GL20.glUniform1i(uTextureLoc, 0);
			GL20.glUniform2f(uResolutionLoc, copyW, copyH);
			GL20.glUniform2f(uSrcSizeLoc, srcW, srcH);
			GL20.glUniform2f(uDestOriginLoc, 0.0f, destY);
			GL20.glUniform1f(uIpdLoc, (float) config.ipd());
			GL20.glUniform1f(uSizeLoc, (float) VrMath.fitSize());
			double[] layout = VrMath.contentLayout(copyW, copyH, srcW, srcH);
			GL20.glUniform2f(uWindowMarginLoc, (float) layout[0], (float) layout[1]);
			GL20.glUniform2f(uWindowSizeLoc, (float) layout[2], (float) layout[3]);
			GL20.glUniform2f(uContentOriginLoc, (float) layout[4], (float) layout[5]);
			GL20.glUniform2f(uContentSizeLoc, (float) layout[6], (float) layout[7]);
			GL20.glUniform1f(uCornerRadiusLoc, (float) layout[8]);
			GL20.glUniform1f(uK1Loc, (float) config.k1());
			GL20.glUniform1f(uK2Loc, (float) config.k2());
			GL20.glUniform1f(uScaleLoc, (float) config.scale());

			GL30.glBindVertexArray(vertexArray);
			GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);
		} finally {
			// --- вернуть GL-стейт точно как был ---
			GL30.glBindVertexArray(prevVao);
			GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, prevElementArrayBuffer);
			GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, prevArrayBuffer);
			GL20.glUseProgram(prevProgram);
			GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, prevFramebuffer);
			GL11.glViewport(prevVpX, prevVpY, prevVpW, prevVpH);
			setEnabled(GL11.GL_BLEND, prevBlend);
			setEnabled(GL11.GL_DEPTH_TEST, prevDepthTest);
			setEnabled(GL11.GL_CULL_FACE, prevCullFace);
			setEnabled(GL11.GL_SCISSOR_TEST, prevScissorTest);
			setEnabled(GL11.GL_STENCIL_TEST, prevStencilTest);
			GL11.glDepthMask(prevDepthMask);
			GL11.glColorMask(prevMaskR, prevMaskG, prevMaskB, prevMaskA);
			GL11.glScissor(prevScX, prevScY, prevScW, prevScH);
			GL13.glActiveTexture(GL13.GL_TEXTURE0);
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTexture0);
			GL13.glActiveTexture(prevActiveTexture);
		}
	}

	private static void setEnabled(int cap, boolean enabled) {
		if (enabled) {
			GL11.glEnable(cap);
		} else {
			GL11.glDisable(cap);
		}
	}

	// ------------------------------------------------------------------
	// Компиляция шейдера
	// ------------------------------------------------------------------

	private static boolean ensureProgram() {
		if (failed) {
			return false;
		}
		if (program != 0) {
			return true;
		}
		try {
			String version = GL11.glGetString(GL11.GL_VERSION);
			boolean es = version != null && version.contains("OpenGL ES");
			int vertexShader = compile(GL20.GL_VERTEX_SHADER, shaderSource(VERTEX_PATH, es), VERTEX_PATH);
			int fragmentShader = vertexShader == 0 ? 0 : compile(GL20.GL_FRAGMENT_SHADER, shaderSource(FRAGMENT_PATH, es), FRAGMENT_PATH);
			if (vertexShader == 0 || fragmentShader == 0) {
				failed = true;
				return false;
			}
			int prog = GL20.glCreateProgram();
			GL20.glAttachShader(prog, vertexShader);
			GL20.glAttachShader(prog, fragmentShader);
			GL20.glLinkProgram(prog);
			GL20.glDeleteShader(vertexShader);
			GL20.glDeleteShader(fragmentShader);
			if (GL20.glGetProgrami(prog, GL20.GL_LINK_STATUS) != GL11.GL_TRUE) {
				CardboardVrSbs.LOGGER.error("CardboardVR-SBS: шейдер не слинковался: {}",
						GL20.glGetProgramInfoLog(prog));
				GL20.glDeleteProgram(prog);
				failed = true;
				return false;
			}
			program = prog;
			vertexArray = GL30.glGenVertexArrays();
			uTextureLoc = GL20.glGetUniformLocation(prog, "uTexture");
			uResolutionLoc = GL20.glGetUniformLocation(prog, "uResolution");
			uSrcSizeLoc = GL20.glGetUniformLocation(prog, "uSrcSize");
			uDestOriginLoc = GL20.glGetUniformLocation(prog, "uDestOrigin");
			uIpdLoc = GL20.glGetUniformLocation(prog, "uIpd");
			uSizeLoc = GL20.glGetUniformLocation(prog, "uSize");
			uContentSizeLoc = GL20.glGetUniformLocation(prog, "uContentSize");
			uContentOriginLoc = GL20.glGetUniformLocation(prog, "uContentOrigin");
			uWindowMarginLoc = GL20.glGetUniformLocation(prog, "uWindowMargin");
			uWindowSizeLoc = GL20.glGetUniformLocation(prog, "uWindowSize");
			uCornerRadiusLoc = GL20.glGetUniformLocation(prog, "uCornerRadius");
			uK1Loc = GL20.glGetUniformLocation(prog, "uK1");
			uK2Loc = GL20.glGetUniformLocation(prog, "uK2");
			uScaleLoc = GL20.glGetUniformLocation(prog, "uScale");
			CardboardVrSbs.LOGGER.info("CardboardVR-SBS: шейдер sbs_vr готов ({})", es ? "OpenGL ES" : "OpenGL");
			return true;
		} catch (Throwable t) {
			failed = true;
			CardboardVrSbs.LOGGER.error("CardboardVR-SBS: не удалось подготовить шейдер", t);
			return false;
		}
	}

	private static int compile(int type, String source, String path) {
		int shader = GL20.glCreateShader(type);
		GL20.glShaderSource(shader, source);
		GL20.glCompileShader(shader);
		if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) != GL11.GL_TRUE) {
			CardboardVrSbs.LOGGER.error("CardboardVR-SBS: {} не скомпилировался: {}",
					path, GL20.glGetShaderInfoLog(shader));
			GL20.glDeleteShader(shader);
			return 0;
		}
		return shader;
	}

	/**
	 * Читает шейдер из ресурсов и ставит правильную строку версии: на
	 * рабочем столе — {@code 330 core}, в OpenGL ES — {@code 300 es}.
	 * Тело шейдера при этом одно и то же: синтаксис {@code in/out},
	 * {@code texelFetch} и {@code gl_VertexID} есть в обоих вариантах.
	 */
	private static String shaderSource(String path, boolean es) {
		String text;
		try (InputStream in = VrPostProcessor.class.getResourceAsStream(path)) {
			if (in == null) {
				throw new IllegalStateException("ресурс не найден: " + path);
			}
			text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException("не удалось прочитать " + path, e);
		}
		String header = es
				? "#version 300 es\nprecision highp float;\n"
				: "#version 330 core\n";
		int newline = text.indexOf('\n');
		String firstLine = (newline >= 0 ? text.substring(0, newline) : text).trim();
		if (firstLine.startsWith("#version")) {
			return header + (newline >= 0 ? text.substring(newline + 1) : "");
		}
		return header + text;
	}
}
