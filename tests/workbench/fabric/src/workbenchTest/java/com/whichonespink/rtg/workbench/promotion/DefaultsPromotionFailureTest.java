package com.whichonespink.rtg.workbench.promotion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Set;

import com.whichonespink.rtg.generation.settings.GenerationSettings;

/**
 * Exercises interrupted multi-file installation and preservation of later external edits.
 */
public final class DefaultsPromotionFailureTest {

    public static void run(Path fixture, GenerationSettings settings, Set<String> selection) throws Exception {

        for (boolean externalEdit : new boolean[]{false, true}) {
            var review = DefaultsPromotion.review(fixture, settings);
            FailingWriter writer = new FailingWriter(externalEdit);
            boolean rejected = false;
            try {
                DefaultsPromotion.promote(review, selection, settings, writer);
            }
            catch (IOException expected) {
                rejected = true;
                check(expected.getMessage().contains("recovery files"), "Failure identifies recovery backup");
            }

            check(rejected && writer.calls == 2, "Failure occurs after installing the first file");
            for (var entry : review.originals().entrySet()) {
                Path path = fixture.resolve(entry.getKey());
                byte[] expected = entry.getValue();
                if (externalEdit && path.equals(writer.first)) {
                    expected = writer.external;
                }

                check(Arrays.equals(expected, Files.readAllBytes(path)),
                    "Rollback preserves expected content: " + path);
            }

            if (externalEdit) {
                String name = fixture.relativize(writer.first).toString().replace('\\', '/');
                Files.write(writer.first, review.originals().get(name));
            }
        }

        System.out.println("PASS interrupted writes roll back and preserve later external edits");
    }

    private static final class FailingWriter implements DefaultsPromotion.SourceWriter {

        private final boolean edit;
        private int calls;
        private Path first;
        private byte[] external;

        private FailingWriter(boolean edit) {

            this.edit = edit;
        }

        public void write(Path target, byte[] bytes) throws IOException {

            calls++;
            if (calls == 2) {
                if (edit) {
                    external = (Files.readString(first) + "\n ").getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    Files.write(first, external);
                }

                throw new IOException("Simulated second-file failure");
            }

            first = target;
            DefaultsPromotion.replace(target, bytes);
        }
    }

    private static void check(boolean condition, String message) {

        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private DefaultsPromotionFailureTest() {

    }
}
