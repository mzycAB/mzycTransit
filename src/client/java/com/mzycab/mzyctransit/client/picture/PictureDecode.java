package com.mzycab.mzyctransit.client.picture;

import com.mojang.blaze3d.platform.NativeImage;
import org.jcodec.api.awt.AWTFrameGrab;
import org.jcodec.common.io.FileChannelWrapper;
import org.jcodec.common.io.NIOUtils;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 图片 / 视频解码：图片走 JDK 自带 ImageIO（PNG/JPG/BMP/GIF，GIF 多帧按动图播放），
 * 视频走随模组打包的纯 Java 解码器 JCodec（MP4 / MOV，H.264）。
 *
 * <p>只在客户端加载线程里调用；解码结果统一转成 ARGB BufferedImage 并限制最大边长，
 * 视频按最多 10 fps 抽样、最多 90 帧，避免内存吃太多。</p>
 */
final class PictureDecode {
	static final int MAX_IMAGE_DIM = 768;
	static final int MAX_VIDEO_DIM = 256;
	static final int MAX_VIDEO_FRAMES = 90;
	static final int MAX_GIF_FRAMES = 120;
	static final int THUMBNAIL_DIM = 160;

	record Frame(BufferedImage image, int delayMs) {
	}

	private PictureDecode() {
	}

	static List<Frame> decode(byte[] bytes, boolean video, int maxDim, int maxFrames, boolean thumbnailOnly)
			throws Exception {
		if (bytes == null || bytes.length == 0) {
			throw new IOException("missing media bytes");
		}
		if (video) {
			return decodeVideo(bytes, maxDim, maxFrames, thumbnailOnly);
		}
		return decodeImage(bytes, maxDim, maxFrames, thumbnailOnly);
	}

	private static List<Frame> decodeImage(byte[] bytes, int maxDim, int maxFrames, boolean thumbnailOnly)
			throws Exception {
		List<Frame> frames = new ArrayList<>();
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
			if (input == null) {
				throw new IOException("no image reader");
			}
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new IOException("unsupported image format");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(input, false, false);
				String formatName = "";
				try {
					formatName = reader.getFormatName();
				} catch (Exception ignored) {
				}
				boolean gif = "gif".equalsIgnoreCase(formatName);
				int count = 1;
				if (!thumbnailOnly && gif) {
					try {
						count = reader.getNumImages(true);
					} catch (Exception ignored) {
					}
				}
				int frameCount = (!thumbnailOnly && gif && count > 1) ? Math.min(count, maxFrames) : 1;
				for (int i = 0; i < frameCount; i++) {
					BufferedImage image = reader.read(i);
					if (image == null) {
						continue;
					}
					int delay = 100;
					if (frameCount > 1) {
						try {
							delay = gifDelayMs(reader.getImageMetadata(i));
						} catch (Exception ignored) {
						}
					}
					frames.add(new Frame(scale(image, maxDim), delay));
				}
			} finally {
				reader.dispose();
			}
		}
		if (frames.isEmpty()) {
			throw new IOException("image decoded to zero frames");
		}
		return frames;
	}

	private static int gifDelayMs(IIOMetadata metadata) {
		try {
			Node root = metadata.getAsTree("javax_imageio_gif_image_1.0");
			Node child = root.getFirstChild();
			while (child != null) {
				if ("GraphicControlExtension".equals(child.getNodeName())) {
					NamedNodeMap attributes = child.getAttributes();
					if (attributes != null) {
						Node delay = attributes.getNamedItem("delayTime");
						if (delay != null) {
							int centiseconds = Integer.parseInt(delay.getNodeValue());
							return centiseconds > 0 ? centiseconds * 10 : 100;
						}
					}
				}
				child = child.getNextSibling();
			}
		} catch (Exception ignored) {
		}
		return 100;
	}

	private static List<Frame> decodeVideo(byte[] bytes, int maxDim, int maxFrames, boolean thumbnailOnly)
			throws Exception {
		File temp = File.createTempFile("mzyctransit-video-", ".mp4");
		try {
			Files.write(temp.toPath(), bytes);
			FileChannelWrapper channel = null;
			try {
				channel = NIOUtils.readableChannel(temp);
				AWTFrameGrab grab = AWTFrameGrab.createAWTFrameGrab(channel);
				if (grab == null) {
					throw new IOException("not a supported video");
				}
				if (thumbnailOnly) {
					BufferedImage image = grab.getFrame();
					if (image == null) {
						throw new IOException("video has no frame");
					}
					return List.of(new Frame(scale(image, maxDim), 0));
				}
				org.jcodec.common.DemuxerTrackMeta meta = grab.getVideoTrack() != null
						? grab.getVideoTrack().getMeta() : null;
				int totalFrames = meta != null ? meta.getTotalFrames() : 0;
				double duration = meta != null ? meta.getTotalDuration() : 0.0D;
				double fps = totalFrames > 0 && duration > 0.001D ? totalFrames / duration : 24.0D;
				if (fps < 1.0D || fps > 120.0D) {
					fps = 24.0D;
				}
				double targetFps = Math.min(10.0D, Math.max(1.0D, fps));
				int step = Math.max(1, (int) Math.round(fps / targetFps));
				int limit = Math.max(1, maxFrames);
				int maxSourceFrames = totalFrames > 0 ? Math.min(totalFrames, step * limit) : step * limit;
				int delayMs = Math.max(20, (int) Math.round(1000.0D * step / fps));
				List<Frame> frames = new ArrayList<>();
				for (int i = 0; i < maxSourceFrames && frames.size() < limit; i++) {
					BufferedImage image;
					try {
						image = grab.getFrame();
					} catch (Exception e) {
						break;
					}
					if (image == null) {
						break;
					}
					if (i % step == 0) {
						frames.add(new Frame(scale(image, maxDim), delayMs));
					}
				}
				if (frames.isEmpty()) {
					throw new IOException("video decoded to zero frames");
				}
				return frames;
			} finally {
				if (channel != null) {
					NIOUtils.closeQuietly(channel);
				}
			}
		} finally {
			try {
				Files.deleteIfExists(temp.toPath());
			} catch (Exception ignored) {
			}
		}
	}

	/** 缩放到最大边不超过 maxDim，并统一转成 TYPE_INT_ARGB（保留透明通道）。 */
	private static BufferedImage scale(BufferedImage source, int maxDim) {
		int width = source.getWidth();
		int height = source.getHeight();
		double factor = Math.min(1.0D, (double) maxDim / (double) Math.max(1, Math.max(width, height)));
		int targetWidth = Math.max(1, (int) Math.round(width * factor));
		int targetHeight = Math.max(1, (int) Math.round(height * factor));
		BufferedImage result = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = result.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
		graphics.dispose();
		return result;
	}

	/** BufferedImage(ARGB) → Minecraft NativeImage(RGBA 字节序，即小端 ABGR 整数)。 */
	static NativeImage toNativeImage(BufferedImage image) {
		int width = image.getWidth();
		int height = image.getHeight();
		NativeImage nativeImage = new NativeImage(width, height, true);
		// 一次批量取出 ARGB，避免逐像素 getRGB 的边界检查与颜色转换开销
		int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
		int index = 0;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int argb = pixels[index++];
				int abgr = (argb & 0xFF00FF00)
						| ((argb & 0x00FF0000) >>> 16)
						| ((argb & 0x000000FF) << 16);
				nativeImage.setPixelRGBA(x, y, abgr);
			}
		}
		return nativeImage;
	}
}