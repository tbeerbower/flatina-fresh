package org.beerbower.flatinafresh.settings;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** App-wide settings that an app admin changes in the app. */
@Service
@RequiredArgsConstructor
public class SettingsService {
    /** Anyone may make an account from the sign-in page. Off by default: accounts come from invites. */
    public static final String OPEN_SIGNUP = "open_signup";

    private final AppSettingRepository settings;

    @Transactional(readOnly = true)
    public boolean openSignup() {
        return settings.findById(OPEN_SIGNUP).map(s -> "true".equals(s.getValue())).orElse(false);
    }

    @Transactional
    public void setOpenSignup(boolean open) {
        settings.save(new AppSetting(OPEN_SIGNUP, Boolean.toString(open)));
    }
}
