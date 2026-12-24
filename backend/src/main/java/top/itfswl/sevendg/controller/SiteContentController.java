package top.itfswl.sevendg.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.itfswl.sevendg.dto.SettingDtos;
import top.itfswl.sevendg.service.SettingService;

@RestController
@RequestMapping("/api/site-content")
@RequiredArgsConstructor
public class SiteContentController {

    private final SettingService settingService;

    @GetMapping
    public SettingDtos.SiteContentResponse siteContent() {
        return settingService.siteContent();
    }
}
