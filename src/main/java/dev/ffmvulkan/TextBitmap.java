package dev.ffmvulkan;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;

final class TextBitmap {
    private TextBitmap() {
    }

    static Bitmap create(String text) {
        Font font = chooseFont();
        List<String> lines = Arrays.asList(text.split("\n"));

        BufferedImage measureImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D measureGraphics = measureImage.createGraphics();
        measureGraphics.setFont(font);
        FontMetrics metrics = measureGraphics.getFontMetrics();

        int width = 0;
        for (String line : lines) {
            width = Math.max(width, metrics.stringWidth(line));
        }
        int lineHeight = metrics.getHeight();
        int ascent = metrics.getAscent();
        measureGraphics.dispose();

        int paddingX = 24;
        int paddingY = 18;
        int imageWidth = width + paddingX * 2;
        int imageHeight = lineHeight * lines.size() + paddingY * 2;

        BufferedImage image = new BufferedImage(imageWidth, imageHeight, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setFont(font);
        graphics.setColor(new Color(255, 255, 255, 0));
        graphics.fillRect(0, 0, imageWidth, imageHeight);
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(new Color(255, 248, 230, 255));

        int y = paddingY + ascent;
        for (String line : lines) {
            graphics.drawString(line, paddingX, y);
            y += lineHeight;
        }
        graphics.dispose();

        byte[] rgba = new byte[imageWidth * imageHeight * 4];
        int offset = 0;
        for (int py = 0; py < imageHeight; py++) {
            for (int px = 0; px < imageWidth; px++) {
                int argb = image.getRGB(px, py);
                rgba[offset++] = (byte) ((argb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((argb >> 8) & 0xFF);
                rgba[offset++] = (byte) (argb & 0xFF);
                rgba[offset++] = (byte) ((argb >> 24) & 0xFF);
            }
        }

        return new Bitmap(imageWidth, imageHeight, rgba);
    }

    private static Font chooseFont() {
        String[] preferredFamilies = {"PingFang SC", "Hiragino Sans GB", "Songti SC", "SansSerif"};
        List<String> available = Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment()
            .getAvailableFontFamilyNames());
        for (String family : preferredFamilies) {
            if (available.contains(family)) {
                return new Font(family, Font.BOLD, 28);
            }
        }
        return new Font("SansSerif", Font.BOLD, 28);
    }

    record Bitmap(int width, int height, byte[] rgba) {
    }
}
