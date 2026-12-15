package cc.star0.zygisk.wearlspm.build;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.TaskAction;
import org.gradle.process.ExecOperations;

/**
 * Compiles class files into dex with the Android SDK's d8, the compiler Android
 * uses for its own release builds. Every dex in the build is produced here.
 */
public abstract class Dex extends DefaultTask {
    @InputFiles
    @Classpath
    public abstract ConfigurableFileCollection getClasses();

    /** android.jar of the platform the classes are compiled against. */
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getAndroidJar();

    @Input
    public abstract Property<String> getBuildTools();

    @Internal
    public abstract DirectoryProperty getSdkDirectory();

    @OutputDirectory
    public abstract DirectoryProperty getOutputDirectory();

    @Inject
    protected abstract ObjectFactory getObjectFactory();

    @Inject
    protected abstract ExecOperations getExecOperations();

    @TaskAction
    void dex() throws IOException {
        File sdk = getSdkDirectory().get().getAsFile();
        File d8 = new File(sdk, "build-tools/" + getBuildTools().get() + "/lib/d8.jar");
        File library = getAndroidJar().get().getAsFile();
        if (!d8.isFile() || !library.isFile()) {
            throw new IOException("Android SDK is missing " + d8 + " or " + library);
        }
        File output = getOutputDirectory().get().getAsFile();
        List<File> stale = new ArrayList<>();
        Files.list(output.toPath()).filter(p -> p.getFileName().toString().endsWith(".dex"))
            .forEach(p -> stale.add(p.toFile()));
        for (File file : stale) Files.delete(file.toPath());
        getExecOperations().javaexec(spec -> {
            spec.setClasspath(getObjectFactory().fileCollection().from(d8));
            spec.getMainClass().set("com.android.tools.r8.D8");
            List<String> arguments = new ArrayList<>(List.of("--release", "--min-api", "28",
                "--lib", library.getPath(), "--output", output.getPath()));
            // D8 takes class files and archives only, so class directories are walked.
            for (File file : getClasses()) {
                if (file.isDirectory()) {
                    try (var walk = Files.walk(file.toPath())) {
                        for (Path path : walk.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                            arguments.add(path.toString());
                        }
                    } catch (java.io.IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                } else {
                    arguments.add(file.getPath());
                }
            }
            spec.setArgs(arguments);
        });
    }
}
