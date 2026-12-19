package com.picmind.storage;

import com.picmind.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Iterator;
import java.util.UUID;
import java.util.Set;

@Service
public class FileStorage {
    public record StoredFile(String key, String contentType, int width, int height) { }
    private static final byte[] PNG = {(byte) 0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a};
    private final Path root;

    public FileStorage(@Value("${picmind.storage-path}") String storagePath) throws IOException {
        root = Path.of(storagePath).toAbsolutePath().normalize();
        Files.createDirectories(root);
    }

    public StoredFile store(MultipartFile file) throws IOException {
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024) {
            throw BusinessException.badRequest("请选择 10MB 以内的 JPEG 或 PNG 图片");
        }
        byte[] bytes = file.getBytes();
        String format = detectFormat(bytes);
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw BusinessException.badRequest("图片无法解码");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > 10_000 || height > 10_000 || (long) width * height > 25_000_000) {
                    throw BusinessException.badRequest("图片尺寸过大，最多 2500 万像素且单边不超过 10000 像素");
                }
                BufferedImage image = reader.read(0);
                String key = UUID.randomUUID() + "." + format;
                Path destination = path(key);
                try {
                    // Re-encode to strip appended scripts and untrusted metadata; never retain the supplied filename.
                    if (!ImageIO.write(image, format, destination.toFile())) {
                        throw new IOException("Image encoder unavailable");
                    }
                    if (Files.size(destination) > 10 * 1024 * 1024) {
                        Files.deleteIfExists(destination);
                        throw BusinessException.badRequest("标准化后的图片超过 10MB，请缩小图片后上传");
                    }
                } catch (IOException e) {
                    Files.deleteIfExists(destination);
                    throw e;
                }
                return new StoredFile(key, "image/" + (format.equals("jpg") ? "jpeg" : "png"), width, height);
            } finally {
                reader.dispose();
            }
        } catch (javax.imageio.IIOException e) {
            throw BusinessException.badRequest("图片文件损坏或格式无效");
        }
    }

    public static String detectFormat(byte[] bytes) {
        if (bytes.length >= 8 && Arrays.equals(PNG, Arrays.copyOf(bytes, 8))) {
            return "png";
        }
        if (bytes.length >= 3 && bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xd8 && bytes[2] == (byte) 0xff) {
            return "jpg";
        }
        throw BusinessException.badRequest("仅支持真实的 JPEG / PNG 图片，请勿只修改文件后缀");
    }

    public StoredFile storeAvatar(MultipartFile file, int x, int y, int cropSize, int outputSize) throws IOException {
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024) {
            throw BusinessException.badRequest("头像原图限 10MB 以内的 JPEG / PNG");
        }
        if (!Set.of(128, 256, 512, 1024).contains(outputSize)) {
            throw BusinessException.badRequest("头像输出尺寸仅支持 128、256、512、1024 像素");
        }
        byte[] bytes = file.getBytes();
        detectFormat(bytes);
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw BusinessException.badRequest("头像文件无法解码");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 64 || height < 64 || width > 4096 || height > 4096 || (long) width * height > 16_000_000) {
                    throw BusinessException.badRequest("头像原图每边需在 64–4096 像素之间，最多 1600 万像素");
                }
                if (x < 0 || y < 0 || cropSize < 64 || (long) x + cropSize > width || (long) y + cropSize > height) {
                    throw BusinessException.badRequest("裁剪区域超出原图范围或小于 64 像素");
                }
                BufferedImage source = reader.read(0);
                BufferedImage avatar = new BufferedImage(outputSize, outputSize, BufferedImage.TYPE_INT_RGB);
                Graphics2D graphics = avatar.createGraphics();
                try {
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(0, 0, outputSize, outputSize);
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    graphics.drawImage(source, 0, 0, outputSize, outputSize, x, y, x + cropSize, y + cropSize, null);
                } finally {
                    graphics.dispose();
                }
                String key = UUID.randomUUID() + ".jpg";
                Path output = path(key);
                try {
                    if (!ImageIO.write(avatar, "jpg", output.toFile())) {
                        throw new IOException("Avatar encoder unavailable");
                    }
                } catch (IOException error) {
                    Files.deleteIfExists(output);
                    throw error;
                }
                return new StoredFile(key, "image/jpeg", outputSize, outputSize);
            } finally {
                reader.dispose();
            }
        } catch (javax.imageio.IIOException error) {
            throw BusinessException.badRequest("头像图片损坏或格式无效");
        }
    }

    public Path path(String key) {
        if (key == null || !key.matches("[0-9a-f-]{36}\\.(jpg|png)")) {
            throw BusinessException.badRequest("无效的文件标识");
        }
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw BusinessException.badRequest("无效的文件路径");
        }
        return path;
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(path(key));
        } catch (IOException e) {
            // Failed-transaction cleanup can be retried by an operational orphan-file cleanup.
        }
    }
}
