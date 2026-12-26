package ru.maiaoverlay.chess;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.Inflater;

/**
 * Загрузка тестовых PNG (src/test/resources/testdata) в int[] ARGB для пиксельных ядер.
 * Декодер PNG написан вручную (Inflator + фильтры строк, битовая глубина 8, без interlace):
 * java.awt/ImageIO недоступны при компиляции Android unit-тестов, а нативные зависимости не нужны.
 */
final class TestSupport {

    static class Img {
        final int[] pixels;
        final int w;
        final int h;

        Img(int[] pixels, int w, int h) {
            this.pixels = pixels;
            this.w = w;
            this.h = h;
        }
    }

    static Img load(String resource) throws IOException {
        InputStream in = TestSupport.class.getResourceAsStream(resource);
        if (in == null) {
            throw new IOException("Нет ресурса " + resource + " (сгенерировать: tools/gen_test_images.py)");
        }
        byte[] data;
        try {
            data = readAll(in);
        } finally {
            in.close();
        }
        return decodePng(data);
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** Минимальный PNG-декодер: 8 бит, цветовые типы 0/2/4/6, без Adam7. */
    static Img decodePng(byte[] data) throws IOException {
        byte[] signature = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        if (data.length < 8) throw new IOException("PNG слишком короткий");
        for (int i = 0; i < 8; i++) {
            if (data[i] != signature[i]) throw new IOException("Не PNG");
        }
        int width = 0;
        int height = 0;
        int bitDepth = 0;
        int colorType = -1;
        int interlace = 0;
        ByteArrayOutputStream idat = new ByteArrayOutputStream();
        int pos = 8;
        while (pos + 12 <= data.length) {
            int length = ((data[pos] & 0xff) << 24) | ((data[pos + 1] & 0xff) << 16)
                    | ((data[pos + 2] & 0xff) << 8) | (data[pos + 3] & 0xff);
            String type = new String(data, pos + 4, 4, "ASCII");
            int chunkData = pos + 8;
            if ("IHDR".equals(type)) {
                width = readIntBE(data, chunkData);
                height = readIntBE(data, chunkData + 4);
                bitDepth = data[chunkData + 8] & 0xff;
                colorType = data[chunkData + 9] & 0xff;
                interlace = data[chunkData + 12] & 0xff;
            } else if ("IDAT".equals(type)) {
                idat.write(data, chunkData, length);
            } else if ("IEND".equals(type)) {
                break;
            }
            pos = chunkData + length + 4; // + CRC
        }
        if (width <= 0 || height <= 0) throw new IOException("PNG без IHDR");
        if (bitDepth != 8) throw new IOException("PNG bitDepth=" + bitDepth + " не поддерживается");
        if (interlace != 0) throw new IOException("Interlaced PNG не поддерживается");
        int channels;
        switch (colorType) {
            case 0: channels = 1; break;
            case 2: channels = 3; break;
            case 4: channels = 2; break;
            case 6: channels = 4; break;
            default: throw new IOException("PNG colorType=" + colorType + " не поддерживается");
        }

        byte[] raw = inflate(idat.toByteArray());
        int bpp = channels;
        int stride = width * bpp;
        if (raw.length < (stride + 1) * height) throw new IOException("PNG данные короче ожидаемых");
        byte[] recon = new byte[stride * height];
        for (int y = 0; y < height; y++) {
            int filter = raw[y * (stride + 1)] & 0xff;
            int srcOff = y * (stride + 1) + 1;
            int dstOff = y * stride;
            int prevOff = dstOff - stride;
            for (int x = 0; x < stride; x++) {
                int filt = raw[srcOff + x] & 0xff;
                int left = x >= bpp ? recon[dstOff + x - bpp] & 0xff : 0;
                int up = y > 0 ? recon[prevOff + x] & 0xff : 0;
                int upLeft = (y > 0 && x >= bpp) ? recon[prevOff + x - bpp] & 0xff : 0;
                int value;
                switch (filter) {
                    case 0: value = filt; break;
                    case 1: value = filt + left; break;
                    case 2: value = filt + up; break;
                    case 3: value = filt + (left + up) / 2; break;
                    case 4: value = filt + paeth(left, up, upLeft); break;
                    default: throw new IOException("Неизвестный PNG фильтр " + filter);
                }
                recon[dstOff + x] = (byte) value;
            }
        }

        int[] pixels = new int[width * height];
        for (int i = 0; i < width * height; i++) {
            int o = i * channels;
            int r;
            int g;
            int b;
            int a = 0xff;
            if (channels == 1) {
                r = g = b = recon[o] & 0xff;
            } else if (channels == 2) {
                r = g = b = recon[o] & 0xff;
                a = recon[o + 1] & 0xff;
            } else {
                r = recon[o] & 0xff;
                g = recon[o + 1] & 0xff;
                b = recon[o + 2] & 0xff;
                if (channels == 4) a = recon[o + 3] & 0xff;
            }
            pixels[i] = (a << 24) | (r << 16) | (g << 8) | b;
        }
        return new Img(pixels, width, height);
    }

    private static int paeth(int a, int b, int c) {
        int p = a + b - c;
        int pa = Math.abs(p - a);
        int pb = Math.abs(p - b);
        int pc = Math.abs(p - c);
        if (pa <= pb && pa <= pc) return a;
        if (pb <= pc) return b;
        return c;
    }

    private static byte[] inflate(byte[] compressed) throws IOException {
        Inflater inflater = new Inflater();
        inflater.setInput(compressed);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        try {
            while (!inflater.finished()) {
                int n = inflater.inflate(buf);
                if (n == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        throw new IOException("Обрыв zlib-потока PNG");
                    }
                }
                out.write(buf, 0, n);
            }
        } catch (java.util.zip.DataFormatException e) {
            throw new IOException("Битый zlib в PNG: " + e.getMessage());
        } finally {
            inflater.end();
        }
        return out.toByteArray();
    }

    private static int readIntBE(byte[] d, int off) {
        return ((d[off] & 0xff) << 24) | ((d[off + 1] & 0xff) << 16)
                | ((d[off + 2] & 0xff) << 8) | (d[off + 3] & 0xff);
    }

    /** Тайлит одну клетку 8×8 (классификатору нужна доска; все клетки одинаковые). */
    static Img tile8x8(Img cell) {
        int size = cell.w * 8;
        int[] out = new int[size * size];
        for (int ty = 0; ty < 8; ty++) {
            for (int tx = 0; tx < 8; tx++) {
                for (int y = 0; y < cell.h; y++) {
                    System.arraycopy(cell.pixels, y * cell.w, out,
                            (ty * cell.h + y) * size + tx * cell.w, cell.w);
                }
            }
        }
        return new Img(out, size, size);
    }

    static Img crop(Img src, int x, int y, int w, int h) {
        int[] out = new int[w * h];
        for (int row = 0; row < h; row++) {
            System.arraycopy(src.pixels, (y + row) * src.w + x, out, row * w, w);
        }
        return new Img(out, w, h);
    }

    private TestSupport() {
    }
}
