package com.nvhuong.devworkbench.plugin.xwiki;

import org.apache.batik.transcoder.TranscoderInput;
import org.apache.batik.transcoder.TranscoderOutput;
import org.apache.batik.transcoder.image.ImageTranscoder;

import java.awt.image.BufferedImage;

/** Draws SVG images with Batik, which the host application already ships. */
final class XWikiSvg {

    private XWikiSvg() {
    }

    /** The image, or null when the SVG cannot be drawn (invalid file, or Batik not available). */
    static BufferedImage read(String uri) {
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(XWikiSvg.class.getClassLoader());
        try {
            BufferedImage[] result = new BufferedImage[1];
            ImageTranscoder transcoder = new ImageTranscoder() {
                @Override
                public BufferedImage createImage(int width, int height) {
                    return new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
                }

                @Override
                public void writeImage(BufferedImage image, TranscoderOutput output) {
                    result[0] = image;
                }
            };
            transcoder.transcode(new TranscoderInput(uri), null);
            return result[0];
        } catch (Exception | LinkageError unavailable) {
            return null;
        } finally {
            Thread.currentThread().setContextClassLoader(previous);
        }
    }
}
