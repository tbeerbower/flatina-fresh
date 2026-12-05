package org.beerbower.flatinafresh.settings;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/** App admin: app-wide settings. */
@RestController
@RequestMapping("/api/admin/settings")
@RequiredArgsConstructor
public class AdminSettingsController {
    private final SettingsService settings;

    public record SettingsDto(boolean openSignup) {
    }

    @GetMapping
    public SettingsDto get() {
        return new SettingsDto(settings.openSignup());
    }

    @PutMapping
    public SettingsDto update(@RequestBody SettingsDto request) {
        settings.setOpenSignup(request.openSignup());
        return get();
    }
}
