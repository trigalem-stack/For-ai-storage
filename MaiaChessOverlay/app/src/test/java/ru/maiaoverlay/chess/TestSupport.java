package ru.maiaoverlay.chess;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

/** Загрузка тестовых PNG (src/test/resources/testdata) в int[] ARGB для пиксельных ядер. */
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
        BufferedImage image;
        try {
            image = ImageIO.read(in);
        } finally {
            in.close();
        }
        if (image == null) throw new IOException("Не читается PNG " + resource);
        int w = image.getWidth();
        int h = image.getHeight();
        int[] pixels = image.getRGB(0, 0, w, h, null, 0, w);
        return new Img(pixels, w, h);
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
