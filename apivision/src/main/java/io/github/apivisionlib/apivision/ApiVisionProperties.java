package io.github.apivisionlib.apivision;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings under the {@code apivision.*} prefix. */
@ConfigurationProperties("apivision")
public class ApiVisionProperties {

    /** Whether the API Vision UI is served. */
    private boolean enabled = true;

    /** Path the UI is served from. */
    private String path = "/apivision";

    /** Path of the OpenAPI document the UI reads. */
    private String specUrl = "/v3/api-docs";

    private final Login login = new Login();

    public Login getLogin() {
        return login;
    }

    public static class Login {

        /** Whether to require a log in when the application uses Spring Security. */
        private boolean enabled = true;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getPath() {
        return path;
    }

    public void setPath(String path) {
        this.path = path;
    }

    public String getSpecUrl() {
        return specUrl;
    }

    public void setSpecUrl(String specUrl) {
        this.specUrl = specUrl;
    }
}
