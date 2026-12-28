package io.github.pnocera.blood;

import org.sonar.api.Plugin;
import org.sonar.api.config.Configuration;
import org.sonar.api.config.PropertyDefinition;
import org.sonar.api.resources.AbstractLanguage;
import org.sonar.api.server.profile.BuiltInQualityProfilesDefinition;

public final class BloodPlugin implements Plugin {
    static final String KEY = "blood";
    static final String SUFFIXES = "sonar.blood.file.suffixes";
    static final String REPORTS = "sonar.blood.reports";

    @Override
    public void define(Context context) {
        context.addExtensions(Language.class, Rules.class, Profile.class, BloodSensor.class,
            PropertyDefinition.builder(SUFFIXES).category("Blood")
                .name("Blood file suffixes").defaultValue(".blood").multiValues(true).build(),
            PropertyDefinition.builder(REPORTS).category("Blood").name("Blood JSON reports")
                .description("Comma-separated paths to blood check or lint JSON reports, relative to the project root.")
                .multiValues(true).build());
    }

    public static final class Language extends AbstractLanguage {
        private final Configuration config;

        public Language(Configuration config) {
            super(KEY, "Blood");
            this.config = config;
        }

        @Override
        public String[] getFileSuffixes() {
            String[] suffixes = config.getStringArray(SUFFIXES);
            return suffixes.length == 0 ? new String[]{".blood"} : suffixes;
        }
    }

    public static final class Profile implements BuiltInQualityProfilesDefinition {
        @Override
        public void define(Context context) {
            var profile = context.createBuiltInQualityProfile("Blood Way", KEY).setDefault(true);
            Rules.ALL.keySet().forEach(id -> profile.activateRule(KEY, id));
            profile.done();
        }
    }
}
