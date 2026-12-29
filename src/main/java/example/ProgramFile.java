package example;

import java.nio.file.Files;
import java.nio.file.Path;

final class ProgramFile {
    private ProgramFile() {}

    /** SHA-256 of the .jar this class was loaded from. */
    static String hash() throws Exception {
        Path jar = Path.of(ProgramFile.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return Files.isRegularFile(jar) ? CCLicensesClient.sha256(Files.readAllBytes(jar)) : "";
    }
}
