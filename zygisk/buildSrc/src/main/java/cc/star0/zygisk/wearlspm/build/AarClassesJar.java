package cc.star0.zygisk.wearlspm.build;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Pulls classes.jar, the library's classes, out of an AAR. */
public abstract class AarClassesJar extends DefaultTask {
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getAar();

    @OutputFile
    public abstract RegularFileProperty getJar();

    @TaskAction
    void extract() throws IOException {
        File aar = getAar().get().getAsFile();
        File jar = getJar().get().getAsFile();
        try (ZipFile zip = new ZipFile(aar)) {
            ZipEntry entry = zip.getEntry("classes.jar");
            if (entry == null) throw new IOException("AAR has no classes.jar: " + aar);
            try (InputStream in = zip.getInputStream(entry)) {
                Files.copy(in, jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }
}
