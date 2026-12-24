package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.service.SettingService;
import top.itfswl.sevendg.service.SiteAssetService;

@RestController
@RequiredArgsConstructor
public class SiteAssetController {
    private final SiteAssetService assets;
    private final SettingService settings;

    @GetMapping("/api/site-content/assets/{kind}")
    public ResponseEntity<byte[]> image(@PathVariable String kind) {
        return assets.find(kind).map(asset -> ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.noCache())
                .eTag(asset.getRevision())
                .body(asset.getImageData())).orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping(value = "/api/settings/site-assets/{kind}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SettingDtos.SiteContentResponse upload(@PathVariable String kind, @RequestParam("file") MultipartFile file) {
        assets.upload(kind, file);
        return settings.siteContent();
    }

    @DeleteMapping("/api/settings/site-assets/{kind}")
    public SettingDtos.SiteContentResponse delete(@PathVariable String kind) {
        assets.delete(kind);
        return settings.siteContent();
    }
}
