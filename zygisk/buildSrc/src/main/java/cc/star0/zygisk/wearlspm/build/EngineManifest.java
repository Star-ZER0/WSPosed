package cc.star0.zygisk.wearlspm.build;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;

/** Writes engine.sha256 in the order and format expected by common.sh. */
public abstract class EngineManifest extends DefaultTask {
    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getPatcherJar();

    @InputFile
    @PathSensitive(PathSensitivity.NONE)
    public abstract RegularFileProperty getBootstrapDex();

    @OutputFile
    public abstract RegularFileProperty getManifest();

    private static String sha256(RegularFileProperty file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (var in = Files.newInputStream(file.get().getAsFile().toPath())) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) != -1; ) digest.update(buffer, 0, n);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    @TaskAction
    void write() throws IOException, NoSuchAlgorithmException {
        String text = sha256(getPatcherJar()) + "  patcher.jar\n"
            + sha256(getBootstrapDex()) + "  bootstrap.dex\n";
        Files.writeString(getManifest().get().getAsFile().toPath(), text, StandardCharsets.US_ASCII);
    }
}
