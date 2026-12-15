package cc.star0.zygisk.wearlspm.build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.inject.Inject;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ValueSource;
import org.gradle.api.provider.ValueSourceParameters;
import org.gradle.process.ExecOperations;

/** Reads the external manager's manifest once, only when packaging a full module. */
public abstract class ApkVersionSource implements ValueSource<ApkVersionSource.Version, ApkVersionSource.Parameters> {
    public record Version(String name, String code) implements Serializable {}

    public interface Parameters extends ValueSourceParameters {
        RegularFileProperty getApk();
        RegularFileProperty getAapt2();
    }

    @Inject
    protected abstract ExecOperations getExecOperations();

    @Override
    public Version obtain() {
        if (!getParameters().getApk().isPresent()) {
            throw new GradleException("Provide the manager APK with -PmanagerApk=/path/to/manager.apk");
        }
        File apk = getParameters().getApk().get().getAsFile();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        getExecOperations().exec(spec -> {
            spec.commandLine(getParameters().getAapt2().get().getAsFile(), "dump", "badging", apk);
            spec.setStandardOutput(output);
        });
        String header = output.toString(StandardCharsets.UTF_8).lines()
            .filter(line -> line.startsWith("package: ")).findFirst().orElse("");
        // AAPT2 prints apostrophes in version names literally. Stop at the next field or end of line.
        Matcher name = Pattern.compile(" versionName='(.*?)'(?= \\w+='|\\s*$)").matcher(header);
        Matcher code = Pattern.compile(" versionCode='([0-9]+)'").matcher(header);
        if (!name.find() || name.group(1).isBlank() || !code.find()) {
            throw new GradleException("Cannot read versionName and versionCode from " + apk);
        }
        return new Version(name.group(1), code.group(1));
    }
}
