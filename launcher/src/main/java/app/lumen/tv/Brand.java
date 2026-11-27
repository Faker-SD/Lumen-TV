package app.lumen.tv;

/**
 * The app's name and where it lives on GitHub, in one place. Updates (Settings → Updates) come from
 * this repository's latest release: publish a release whose tag is the new version (v1.1) with the
 * signed APK attached, and every TV offers it. tools/rebrand.py rewrites these values.
 */
final class Brand {
    static final String NAME = "Lumen";
    /** GitHub user or organisation, and repository. */
    static final String OWNER = "Faker-SD", REPO = "lumen-tv";

    static String repoUrl() {
        return "https://github.com/" + OWNER + "/" + REPO;
    }

    static String latestApi() {
        return "https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest";
    }

    private Brand() { }
}
