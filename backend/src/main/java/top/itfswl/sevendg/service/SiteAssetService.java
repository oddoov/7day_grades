package top.itfswl.sevendg.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import top.itfswl.sevendg.entity.SiteAssetEntity;
import top.itfswl.sevendg.repository.SiteAssetRepository;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SiteAssetService {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    private final SiteAssetRepository repository;

    public Map<String, String> urls() {
        Map<String, String> result = new HashMap<>();
        repository.findVersions().forEach(asset -> result.put(asset.getKind(),
                "/api/site-content/assets/" + asset.getKind() + "?v=" + asset.getRevision()));
        return result;
    }

    @Transactional
    public void upload(String kind, MultipartFile file) {
        validateKind(kind);
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new IllegalArgumentException("请选择不超过 2MB 的 PNG 或 JPG 图片");
        }
        try {
            byte[] png = normalizeImage(file.getBytes());
            SiteAssetEntity asset = repository.findById(kind).orElseGet(SiteAssetEntity::new);
            asset.setKind(kind);
            asset.setImageData(png);
            asset.setRevision(UUID.randomUUID().toString());
            asset.setUpdatedAt(LocalDateTime.now());
            repository.save(asset);
        } catch (IOException ex) {
            throw new IllegalArgumentException("图片无法读取，请重新选择 PNG 或 JPG 图片");
        }
    }

    public Optional<SiteAssetEntity> find(String kind) {
        validateKind(kind);
        return repository.findById(kind);
    }

    @Transactional
    public void delete(String kind) {
        validateKind(kind);
        repository.deleteById(kind);
    }

    static void validateKind(String kind) {
        if (!Set.of("logo", "watermark").contains(kind)) {
            throw new IllegalArgumentException("未知图片类型");
        }
    }

    // Inspect dimensions before decoding so compressed oversized images cannot exhaust the heap.
    public static byte[] normalizeImage(byte[] bytes) throws IOException {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("图片不得超过 2MB");
        }
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("仅支持 PNG 或 JPG 图片");
            var reader = readers.next();
            try {
                String format = reader.getFormatName();
                if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg")) {
                    throw new IllegalArgumentException("仅支持 PNG 或 JPG 图片");
                }
                reader.setInput(input);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 4096 || height > 4096 || (long) width * height > 8_000_000) {
                    throw new IllegalArgumentException("图片尺寸过大，请使用边长不超过 4096 像素、总像素不超过 800 万的图片");
                }
                BufferedImage original = reader.read(0);
                double scale = Math.min(1.0, 1200.0 / Math.max(width, height));
                BufferedImage image = new BufferedImage(Math.max(1, (int) (width * scale)),
                        Math.max(1, (int) (height * scale)), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = image.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                g.drawImage(original, 0, 0, image.getWidth(), image.getHeight(), null);
                g.dispose();
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                ImageIO.write(image, "png", output);
                if (output.size() > MAX_BYTES) throw new IllegalArgumentException("图片过于复杂，请压缩后上传");
                return output.toByteArray();
            } finally {
                reader.dispose();
            }
        }
    }
}
